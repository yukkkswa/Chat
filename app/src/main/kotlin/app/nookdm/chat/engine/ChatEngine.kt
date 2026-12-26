package app.nookdm.chat.engine

import app.nookdm.chat.data.Chat
import app.nookdm.chat.data.DAY
import app.nookdm.chat.data.Group
import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Lore
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.MediaFiles
import app.nookdm.chat.data.Memory
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Plan
import app.nookdm.chat.data.Reaction
import app.nookdm.chat.data.Reply
import app.nookdm.chat.data.Repo
import app.nookdm.chat.data.SELF
import app.nookdm.chat.data.SLANG
import app.nookdm.chat.data.SYS
import app.nookdm.chat.data.Story
import app.nookdm.chat.data.VAULT
import app.nookdm.chat.data.newId
import app.nookdm.chat.net.ApiError
import app.nookdm.chat.net.Gemini
import app.nookdm.chat.net.Photos
import app.nookdm.chat.net.at
import app.nookdm.chat.net.int
import app.nookdm.chat.net.items
import app.nookdm.chat.net.looseJson
import app.nookdm.chat.net.str
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

const val MAX_MEMORIES = 14
private const val VOICE_NOTE = "Send this reply as a voice note. Write only [VOICE: what you say], one to three casual spoken sentences with natural filler words."
private const val POLL_LINE = "You're making a poll in this chat. Write it once as [POLL: the question | first answer | second answer | maybe a third], short and in your own way of typing, about something small and specific from your day or this chat. The app shows it as a poll. Write nothing else, or one very short line after it."
private const val SHOWS = "two to four plain English words for a stock photo search of what it shows. Only things, food, animals, streets, rooms or the sky, never a person"
private const val ONCE_LINE = "This time you do send a photo: a view-once photo, which the app shows them a single time. Write [PHOTO: the words], where the words are $SHOWS. It's something ordinary near you. After it at most one very short line."
private const val ROUND_LINE = "This time you send a round video message. Write only [VIDEO: what you say | what it shows]. What you say is one to three casual spoken sentences with natural filler words, about what you're looking at. What it shows is $SHOWS. You point the camera at it and never at yourself."
private const val SONG_LINE = "You're sending them the song you have on. Write at most one very short line to go with it."

/** What a chat is doing right now. [typing] is everyone whose dots are showing, in the order they started. */
data class Live(val typing: List<String> = emptyList(), val error: ApiError? = null)

/** What the engine needs to know about calls. */
interface Phone {
    /** Whether you are on the phone with [id], or it is ringing. */
    fun on(id: String): Boolean
    /** Passes on what you write to somebody while you talk to them. */
    fun tell(id: String, text: String)
    /** Asked when [p] is about to text first. True when they called instead. */
    suspend fun rings(p: Person): Boolean
}

/** What the engine needs from the app around it. */
interface Signals {
    /** The chat on screen, or null when none is or the app is closed. */
    val openChat: String?
    val foreground: Boolean
    fun sound(kind: String)
    /** Something arrived that isn't on screen: a banner while the app is open, a notification when it isn't. */
    fun alert(chatId: String, person: Person?, title: String, text: String, quiet: Boolean)
}

fun previewOf(m: Message): String = when {
    m.deleted -> "Message deleted"
    m.text.isNotEmpty() -> m.text
    else -> when (m.media?.type) { Media.GIF -> "GIF"; Media.STICKER -> "Sticker"; Media.IMAGE -> if (m.media.once > 0) "View-once photo" else "Photo"; Media.VOICE -> "Voice message"; Media.GIFT -> "Sent a gift"; Media.MUSIC -> "Shared a song"; Media.LINK -> m.media.title; Media.POLL -> "Poll: ${m.media.title}"; Media.DICE -> m.media.title; Media.PRESENT -> "Gift"; Media.ROUND -> "Video message"; Media.CALL -> callName(m); else -> "" }
}

/** What a call was, in a few words. */
fun callName(m: Message) = when (m.media?.kind) { Media.TALKED -> if (m.mine) "Outgoing call" else "Incoming call"; Media.DECLINED -> "Declined call"; else -> if (m.mine) "Unanswered call" else "Missed call" }

/**
 * Runs every conversation. [scope] must be single threaded, so the bookkeeping here needs no locks.
 * All of it works without a screen: WorkManager calls [sweep] when the app is closed.
 */
/** Stands in for a message when the person hides message text. */
const val HIDDEN = "New message"

class ChatEngine(private val repo: Repo, private val gemini: Gemini, private val files: MediaFiles, private val signals: Signals, private val scope: CoroutineScope) {
    val prompts = Prompts(repo)
    private class Slot { var job: Job? = null; var delivering = false; var again = false; var errorAt = 0L }
    private val slots = HashMap<String, Slot>()
    private fun slot(id: String) = slots.getOrPut(id) { Slot() }
    private val _live = MutableStateFlow<Map<String, Live>>(emptyMap())
    val live: StateFlow<Map<String, Live>> = _live.asStateFlow()
    private var learning: Job? = null
    private var pinging = false
    /** Where photos and clips come from that friends send. */
    var camera: Photos? = null
    var phone: Phone? = null
    /** What disappeared lately, by chat. A friend has still read it, so this keeps an answer from losing its thread. In memory only. */
    private val echo = java.util.concurrent.ConcurrentHashMap<String, List<Message>>()
    private var fading: Job? = null
    private val expiring = Mutex()

    /** Tests set this to 0. */
    var pace = 1.0

    private fun now() = System.currentTimeMillis()
    private fun setLive(id: String, l: Live) = _live.update { if (l == Live()) it - id else it + (id to l) }
    private fun typing(id: String, who: String) = _live.update { m -> val l = m[id] ?: Live(); if (who in l.typing) m else m + (id to Live(l.typing + who)) }
    private fun stopped(id: String, who: String) { _live.value[id]?.let { l -> if (who in l.typing) setLive(id, l.copy(typing = l.typing - who)) } }
    private fun quiet(id: String) = setLive(id, Live())

    /** With the app closed nobody watches the dots, so nothing waits for them. */
    private suspend fun pause(ms: Double) = delay(((if (signals.foreground) ms else min(ms, 250.0)) * pace * Dev.pace).toLong())
    private suspend fun recent(id: String, n: Int = 40) = repo.db.messages().recent(id, n).asReversed().let { l -> echo[id]?.let { e -> (e + l).sortedBy { it.ts }.takeLast(n) } ?: l }

    /** Your messages since anyone last answered. */
    private fun lastMine(log: List<Message>): List<Message> = log.takeLastWhile { it.mine || it.sender == SYS }.filter { it.mine }
    private fun heavy(log: List<Message>) = lastMine(log).any { HEAVY.containsMatchIn(it.text) }
    private fun serious(log: List<Message>) = lastMine(log).any { HEAVY.containsMatchIn(it.text) || SERIOUS.containsMatchIn(it.text) }

    // ---------- sending ----------
    fun send(chatId: String, words: String = "", given: Media? = null, reply: Reply? = null, effect: String = ""): Job = scope.launch {
        val chat = repo.chat(chatId) ?: return@launch
        val now = now(); val theme = repo.settings.theme
        val game = if (given == null && playIn(theme)) diceOf(words) else ""
        val media = if (game.isEmpty()) given else toss(game); val text = if (game.isEmpty()) words else ""
        val last = if (timersIn(theme)) chat.timer else 0
        val sent = repo.addMessage(Message(newId(), chatId, ME, text, now, media, reply, arrives = arrival(chat, now), effect = if (effectsIn(theme, chat is Group) && media == null) effectOf(effect) else "", lasts = last, goneAt = if (last > 0) now + last else 0))
        if (last > 0) fade()
        signals.sound("send")
        setLive(chatId, _live.value[chatId]?.copy(error = null) ?: Live())
        slot(chatId).errorAt = 0
        // Whoever you're on the phone with says something about it instead of writing back.
        if (phone?.on(chatId) == true) { phone?.tell(chatId, prompts.plain(sent)); repo.editPerson(chatId) { it.copy(seenTs = now()) }; return@launch }
        if (chat is Group) repo.editGroup(chatId) { it.copy(awaiting = true, pings = 0, nextPingAt = rollPing(it, now)) }
        else {
            val urgent = HEAVY.containsMatchIn(text)
            repo.editPerson(chatId) { p ->
                val wish = Own.birthdayIn(p, now) == 0 && WISHES.containsMatchIn(text)
                addXp(if (wish || media?.type == Media.PRESENT) shiftMood(p, 10.0, now) else p, if (wish || media?.type == Media.PRESENT) 4 else 1).copy(awaiting = !p.blocked, pings = 0, sinceMem = p.sinceMem + 1, greeted = true).let { q ->
                    if (urgent) q.copy(holdUntil = 0, gnUntil = 0, afkUntil = 0, readHold = false, wokenUntil = if (Life.sleep(q, now) == Sleep.ASLEEP) now + HOUR else q.wokenUntil) else q
                }
            }
            planFrom(text, now)?.let { (t, at) -> addPlan(chatId, t, at) }
            repo.editPerson(chatId) { it.copy(nextPingAt = rollPing(it, now)) }
            if ((repo.friend(chatId) ?: return@launch).blocked) return@launch
            if (!urgent) { wakeCheck(chatId); repo.editPerson(chatId) { if (it.readHold && it.holdUntil > now && chance(.3)) it.copy(holdUntil = min(it.holdUntil, now + between(MINUTE, 6 * MINUTE))) else it } }
        }
        schedule(chatId)
    }

    /** When a message gets to their phone. A phone that is off, in a dead spot or on airplane mode at night gets it later. */
    fun arrival(c: Chat, now: Long): Long {
        if (pace == 0.0 || Dev.pace == 0.0) return now
        val p = c as? Person ?: return now + between(400, 1800)
        return when {
            now < p.afkUntil && (p.afkWhy == "battery" || p.afkWhy == "wifi") -> p.afkUntil + between(2000, 9000)
            Life.sleep(p, now) == Sleep.ASLEEP -> if (hash("${p.id}air${now / DAY}") < .25) Life.wakeTime(p, now) + between(10_000, 90_000) else now + between(1500, 9000)
            now < p.onlineUntil -> now + between(350, 1500)
            Life.busy(p, now).isNotEmpty() && chance(.2) -> now + between(30_000, 4 * MINUTE)
            Life.presence(p, now).status == "offline" && chance(.3) -> now + between(15_000, 2 * MINUTE)
            else -> now + between(600, 3500)
        }
    }

    /** Enough messages in a row can wake someone up, and they won't love it. */
    private suspend fun wakeCheck(id: String) {
        val now = now()
        val p = repo.friend(id) ?: return
        if (Life.sleep(p, now) != Sleep.ASLEEP) return
        val burst = recent(id, 20).count { it.mine && now - it.ts < 10 * MINUTE }
        if (burst >= 5 && chance(.3)) repo.editPerson(id) { shiftMood(it, -14.0, now).copy(wokenUntil = now + 20 * MINUTE, holdUntil = 0, gnUntil = 0) }
    }

    private fun shiftMood(p: Person, d: Double, now: Long): Person {
        val base = 60 + (p.mood - 60) * Math.exp(-(now - p.moodTs).coerceAtLeast(0) / ((if (p.mood < 60) Life.SOUR else Life.SWEET) * HOUR))
        return p.copy(mood = (base + d).coerceIn(0.0, 100.0), moodTs = now)
    }

    private fun addXp(p: Person, n: Int): Person {
        val day = LocalDate.now().toString()
        val today = if (p.xpDay == day) p.xpToday else 0
        val add = if (n > 0) min(n, max(0, 40 - today)) else n
        return p.copy(xpDay = day, xpToday = today + max(0, add), xp = max(0, p.xp + add))
    }

    /** When somebody next feels like texting first. More friends means each one writes less often. */
    suspend fun rollPing(c: Chat, from: Long): Long {
        val s = repo.settings
        val crowd = max(1.0, repo.friends.size / 10.0)
        val slow = crowd * if (c is Person) listOf(1.6, 1.2, 1.0, .85)[c.tier] * (mapOf("clingy" to .7, "chill" to 1.5)[c.attach] ?: 1.0) else 2.5
        val a = s.pingMin * MINUTE.toDouble()
        val b = max(s.pingMax * MINUTE.toDouble(), a + MINUTE)
        var t = from
        for (i in 0 until 12) {
            t = from + (between(a, b) * slow / Dev.boost).toLong()
            if (if (c is Person) Life.sleep(c, t) != Sleep.ASLEEP else repo.members(c as Group).any { Life.sleep(it, t) == Sleep.AWAKE }) break
        }
        val dates = repo.db.vault().plans(c.id).map { it.at }.filter { it > from }.toMutableList()
        // Your birthday, at some point in the day, if they know when it is.
        if (c is Person) prompts.birthdayOf(repo.db.vault().of(c.id))?.let { (m, d) -> runCatching { LocalDate.now().let { n -> listOf(n, n.plusYears(1)).map { y -> LocalDate.of(y.year, m, d) } }.map { dayAt(it, 0, 9 + hash("${c.id}wish") * 9) }.first { it > from } }.getOrNull()?.let { dates += it } }
        return (dates + t).min()
    }

    suspend fun addPlan(id: String, text: String, at: Long) {
        val now = now()
        val p = repo.friend(id) ?: return
        if (text.isBlank() || at <= now) return
        val have = repo.db.vault().plans(id)
        if (have.size >= 6 || have.any { x -> Math.abs(x.at - at) < 14 * HOUR && x.text.split(" ").any { it.length > 3 && it in text } }) return
        if (p.memory == "scatter" && chance(.4)) return // they simply won't remember
        repo.addPlan(Plan(personId = id, text = text.take(120), at = at))
        repo.editPerson(id) { it.copy(nextPingAt = min(it.nextPingAt, max(at, now + HOUR))) }
    }

    // ---------- deciding when to answer ----------
    private suspend fun holdFor(c: Chat, log: List<Message>, now: Long): Long {
        if (heavy(log)) return 0
        if (c is Group) {
            val m = repo.members(c).filter { !it.blocked }
            return if (m.isEmpty() || m.any { Life.sleep(it, now) != Sleep.ASLEEP }) 0 else m.minOf { Life.wakeTime(it, now) } + between(3 * MINUTE, 20 * MINUTE)
        }
        val p = c as Person
        // Nobody answers what hasn't reached them.
        val here = lastMine(log).maxOfOrNull { it.arrives } ?: 0
        if (!Dev.awake && now < p.afkUntil) return max(p.afkUntil, here)
        if (Life.sleep(p, now) == Sleep.ASLEEP) {
            // They dozed off in the middle of it.
            if (p.back.isEmpty() && log.any { it.sender == p.id && now - it.ts < 90 * MINUTE }) repo.editPerson(p.id) { it.copy(back = "You fell asleep in the middle of this chat and only see it now. ${if (chance(.55)) "Say so in two or three words, like: mb fell asleep" else "Don't mention it, just answer."}") }
            return max(max(p.gnUntil, Life.wakeTime(p, now)), here) + between(2 * MINUTE, 25 * MINUTE)
        }
        if (here > now + 12_000) return here + between(3000, 40_000)
        val live = now < p.onlineUntil
        val busy = Life.busy(p, now).isNotEmpty()
        if (Dev.noLeftOnRead) return 0
        if (busy && !live && chance(.14)) return now + between(3 * MINUTE, 9 * MINUTE)
        // Seen, and then nothing for a while. Rare mid-conversation, likelier when tired, low, busy or closed off.
        if (log.count { it.sender == p.id } > 3 && !serious(log) && lastMine(log).none { it.media?.type in setOf(Media.GIFT, Media.PRESENT, Media.DICE) || it.media?.once == Media.SEALED }) {
            val e = Life.energy(p, now)
            val chance = (.04 + (if (busy) .06 else .0) + (if (e < 40) .07 else .0) + (if (Life.mood(p, now) < 42) .06 else .0) + p.role.closed * .12 - p.tier * .012) * (if (live) .4 else 1.0) * (mapOf("clingy" to .4, "chill" to 1.4)[p.attach] ?: 1.0)
            if (chance(chance)) {
                val m = between(10.0, 60.0) * if (chance(.3)) 3 else 1
                repo.editPerson(p.id) {
                    it.copy(seenTs = now, readHold = true, onlineUntil = 0, back = "You saw their message about ${if (m < 60) "${m.roundToInt()} minutes" else "a couple of hours"} ago and didn't answer. ${if (chance(.45)) "Mention it in a few words, in your own way, like: ${excuse(p, now)}" else "Answer as if nothing happened. No apology."}")
                }
                return now + (m * MINUTE).toLong()
            }
        }
        return 0
    }

    /** Why somebody opened a message and didn't answer, going by what they were doing. */
    private fun excuse(p: Person, now: Long): String {
        val b = Life.busy(p, now)
        return when {
            b.isNotEmpty() && p.role.job == "class" -> listOf("srry i opened this in class", "was in class mb").pick()
            b.isNotEmpty() -> listOf("srry opened this at work", "couldnt type back then", "was $b").pick()
            Life.energy(p, now) < 40 -> listOf("mb fell asleep", "passed out sorry", "closed my eyes for one sec").pick()
            else -> listOf("thought i answered this", "forgot to hit send lol", "mb got distracted", "replied in my head").pick()
        }
    }

    private enum class Haste { NORMAL, QUICK, HELD }

    /** Starts a reply, or starts over when you write again before it was sent. */
    private fun schedule(id: String, haste: Haste = Haste.NORMAL): Job? {
        val s = slot(id)
        if (s.delivering) { s.again = true; return s.job }
        s.job?.cancel()
        quiet(id)
        s.job = scope.launch {
            var chat = repo.chat(id) ?: return@launch
            if (chat is Person && chat.blocked) { repo.editChat(id, awaiting = false); return@launch }
            if (phone?.on(id) == true) return@launch
            val log = recent(id)
            // Everything they could answer disappeared while the app was closed.
            if (chat.timer > 0 && lastMine(log).isEmpty()) { repo.editChat(id, awaiting = false); return@launch }
            val now = now()
            val hold = if (chat.holdUntil > now) chat.holdUntil else if (haste == Haste.HELD) 0 else holdFor(chat, log, now)
            repo.editChat(id, holdUntil = hold)
            if (hold > now) return@launch
            repo.editPerson(id) { it.copy(readHold = false) }
            chat = repo.chat(id) ?: return@launch
            val status = (chat as? Person)?.let { Life.presence(it, now).status } ?: "online"
            val slow = if (heavy(log)) .5 else if (chat is Person) (if (Life.sleep(chat, now) == Sleep.SLEEPY) 1.8 else 1.45 - Life.energy(chat, now) / 200.0) else 1.0
            val (a, b) = if (haste != Haste.NORMAL) 300.0 to 900.0 else when (status) { "online" -> 1200.0 to 5200.0; "dnd" -> 2500.0 to 7000.0; "idle" -> 3500.0 to 9000.0; else -> 5000.0 to 11000.0 }
            val late = if (pace == 0.0 || Dev.pace == 0.0) 0 else (lastMine(recent(id)).maxOfOrNull { it.arrives } ?: 0) - now()
            pause(max((between(a, b) * slow).coerceIn(300.0, 16000.0), late.coerceIn(0, 15_000) + 600.0))
            repo.editChat(id, seenTs = now())
            repo.editPerson(id) { it.copy(onlineUntil = now() + 9 * MINUTE) }
            val fresh = repo.chat(id) ?: return@launch
            if (fresh is Person) {
                if (letDie(fresh, recent(id))) { repo.editChat(id, awaiting = false); return@launch }
                run(fresh.id, "", null)
            } else runGroup(id, false)
        }
        return s.job
    }

    fun retry(id: String) = scope.launch { slot(id).errorAt = 0; schedule(id, Haste.QUICK) }

    /** Stops whatever was on its way, for example when you block someone. */
    fun stop(id: String) { scope.launch { slots.remove(id)?.job?.cancel(); quiet(id) } }

    /** Ends everything before another account moves in, and waits until it has ended. */
    suspend fun stopAll() = withContext(scope.coroutineContext.minusKey(Job)) {
        val jobs = slots.values.mapNotNull { it.job } + listOfNotNull(learning, fading)
        jobs.forEach { it.cancel() }; jobs.joinAll()
        slots.clear(); echo.clear(); _live.value = emptyMap()
    }

    /** "lol", "yeah true", "alr bet": they read it and the chat just ends there. */
    private fun letDie(p: Person, log: List<Message>): Boolean {
        if (Dev.noLeftOnRead || p.back.isNotEmpty()) return false
        val mine = lastMine(log)
        val last = mine.singleOrNull() ?: return false
        return last.media == null && log.count { it.sender != SYS && now() - it.ts < 2 * HOUR } >= 6 && CLOSER.matches(last.text.trim()) && chance(mapOf("clingy" to .3, "chill" to .7)[p.attach] ?: .5)
    }

    // ---------- one small human thing per reply ----------
    private class Moment(val text: String = "", val afk: String = "", val song: Boolean = false, val link: Share? = null, /** The message of yours their first bubble answers. */ val quote: Message? = null, val slip: Boolean = false, val poll: Boolean = false, /** The story of yours they answer. */ val story: Story? = null, /** They start on something else afterwards and give up. */ val nvm: Boolean = false, /** A throw that comes before what they write. */ val toss: Media? = null, val present: String = "", val effect: String = "", /** [Media.IMAGE] or [Media.ROUND], when they film or photograph something. */ val shoot: String = "")
    private fun short(m: Message) = prompts.plain(m).take(90)

    private fun linkMoment(p: Person): Moment {
        val l = World.data.shares.getValue(p.role.cat).let { all -> all.filter { "${p.id}${it.title}" !in shared }.ifEmpty { all } }.pick()
        shared += "${p.id}${l.title}"
        return Moment("You're sending them a ${l.kind} link you just came across: \"${l.title}\" from ${l.by}. The app shows it as a card above your text. Write one very short line to go with it, about why you sent it or what it reminds you of. Don't write the address or the title.", link = l)
    }
    private val shared = HashSet<String>()

    /** The excuse for not sending a picture, from what they are really doing right now. */
    fun picExcuse(p: Person, now: Long): String {
        val busy = Life.busy(p, now)
        val phone = p.role.fp.device == "phone"
        return when {
            Life.event(p, now)?.id == "screen" -> "your phone screen is cracked and the camera is a blur, so any pic comes out awful"
            Life.sleep(p, now) == Sleep.SLEEPY -> "you're in bed in the dark, so no"
            busy.isNotEmpty() -> "you're $busy, so you cant send a pic rn. ${listOf("Maybe later.", "People would look at you weird.", "You're not supposed to have your phone out.").pick()}"
            Life.event(p, now)?.id == "sick" -> "you're sick and look like it, so absolutely not"
            Life.event(p, now)?.id == "wifi" -> "your wifi is so bad that pics just don't send"
            !phone -> "you're on your PC and your phone is charging somewhere"
            else -> listOf("the light is terrible and every pic comes out blurry", "your camera is smudged and it's a bad photo anyway", "you look like a mess right now", "your storage is full again", "you can't be bothered to get up").pick()
        }
    }

    /** People have opinions about their own songs, and they keep them. */
    fun songReply(p: Person, title: String, take: SongTake): String {
        val stance = hash(p.id + "song" + title)
        val kind = if (stance < .32) "love" else if (stance < .54) "guilty" else if (stance < .76) "own" else "meh"
        val how = when (take) {
            SongTake.LOVES -> when (kind) { "love" -> "You love it too and for once you're a bit excited about it. Two short messages are fine."; "guilty" -> "You thought it was embarrassing to like it. Be suspicious that they're just being nice."; "own" -> "You found that song first and you're a little possessive about it. Act like it's yours."; else -> "You were already getting bored of it. Say it's ok and that another song by them is better." }
            SongTake.HATES -> when (kind) { "love" -> "You love this song and you're actually a bit offended. Defend it badly in a few words, or question their taste."; "guilty" -> "Get defensive, then half admit it's bad."; "own" -> "Decide that they just don't get it. Don't explain it."; else -> "You don't care much. Agree that it's kind of mid, or shrug it off." }
            SongTake.KNOWS -> when (kind) { "love" -> "You're pleasantly surprised that they know it. Ask or say one specific thing about it, briefly."; "guilty" -> "Tell them not to tell anyone that you listen to it."; "own" -> "You're slightly annoyed that someone else knows it. Doubt that they really knew it before."; else -> "Oh, ok. It just came on. You don't have much to say about it." }
        }
        return "They're reacting to the song you sent, \"$title\". $how"
    }

    private suspend fun rollMoment(p: Person, log: List<Message>, nudge: Boolean): Moment {
        val now = now()
        if (heavy(log) && !nudge) return Moment("Something serious is going on with them. Forget being busy, tired or dry. Be warm, plain and direct, stay with them, and tell them to reach someone they trust or local emergency help now.")
        if (p.back.isNotEmpty()) { repo.editPerson(p.id) { it.copy(back = "") }; return Moment(p.back, quote = lastMine(log).lastOrNull()?.takeIf { it.text.isNotEmpty() && now - it.ts > 10 * MINUTE && chance(.35) }) }
        if (nudge) return Moment()
        if (serious(log)) return Moment("They said something that matters. Don't joke it away and don't give a speech. Short and sincere, in your own way.")
        log.takeLast(10).lastOrNull { it.media?.type == Media.POLL && !it.deleted && it.sender != p.id && p.id !in it.media.poll?.voters.orEmpty() }?.let { m ->
            val v = m.media?.poll ?: return@let
            return Moment("There's a poll here you haven't voted in: \"${m.media.title}\" ${v.options.mapIndexed { i, o -> "${i + 1}. ${o.text}" }.joinToString(", ")}. Pick what you would really pick and put [VOTE:number] at the start. After it, one very short comment, or nothing at all.")
        }
        lastMine(log).lastOrNull()?.media?.takeIf { it.type == Media.DICE }?.let { return tossBack(it) }
        val mine = lastMine(log)
        val said = mine.joinToString("\n") { it.text }
        val sleep = Life.sleep(p, now)
        val night = Life.night(p, now)
        val e = Life.energy(p, now)
        val busy = Life.busy(p, now)
        if (sleep == Sleep.SLEEPY && now > p.wokenUntil && night != null && night.at < night.bed + .8 && chance(.25)) return Moment("You are going to bed now. Say so in your own way and end with [GN].")
        if (DROP_ASKED.matches(said.trim()) && log.lastOrNull { !it.mine }?.text?.let(DROPPED::matches) == true) return Moment(if (chance(.6)) "You were typing something and dropped it, and they ask what it was. Wave it off in a few words. You're not telling." else "You were typing something and dropped it, and they ask what it was. Tell them after all. It's something small and a bit silly.")
        if (asksForPicture(said)) return Moment("They want a picture. You won't send one: ${picExcuse(p, now)}. Say it in a few words of your own, like: cant send a pic rn")
        log.takeLast(9).lastOrNull { it.media?.type == Media.MUSIC && it.sender == p.id }?.let { song ->
            val after = log.filter { it.mine && it.ts > song.ts }
            val take = if (after.size <= 3) songTake(said) else null
            if (take != null) {
                repo.editPerson(p.id) { shiftMood(it, when (take) { SongTake.LOVES -> 5.0; SongTake.HATES -> -5.0; SongTake.KNOWS -> 2.0 }, now) }
                return Moment(songReply(p, song.media?.title ?: "", take))
            }
        }
        log.takeLast(5).lastOrNull { it.media?.type == Media.LINK && it.sender == p.id }?.let { l ->
            if (log.count { it.mine && it.ts > l.ts } in 1..2 && chance(.7)) return Moment("They're reacting to the link you sent, \"${l.media?.title}\". You've seen it, so be specific about one part of it that you make up, or be a little let down by their reaction. Short.")
        }
        // With several messages waiting, people often answer one of them and quote it.
        if (mine.size > 1 && chance(.38)) mine.dropLast(if (mine.size > 2) 1 else 0).filter { it.text.length > 3 }.randomOrNull()?.let { return Moment("You answer only this message of theirs: \"${short(it)}\". The app shows it quoted above your reply, so don't repeat it.", quote = it) }
        if (log.size > 16 && chance(.03)) log.dropLast(10).filter { it.mine && !it.deleted && it.text.length > 14 }.randomOrNull()?.let { return Moment("You scrolled up and answer something they said a while ago: \"${short(it)}\". The app shows it quoted above your reply. Skip their last message or give it one word after a |||.", quote = it) }
        if (p.tier > 0) aside(p, now)?.let { return it }
        val x = Random.nextDouble()
        if (log.count { now - it.ts < 40 * MINUTE } > 6 && x < .035) {
            val kind = if (p.role.fp.device == "phone") listOf("battery", "battery", "brb", "brb").pick() else listOf("wifi", "brb", "brb").pick()
            return afk(kind)
        }
        if (mine.size > 2 && chance(.42)) return Moment(listOf("They sent several messages and you skimmed. Answer only the last one and ignore the rest.", "They sent several messages. You missed a question in the middle and don't answer it. Don't point it out.").pick())
        if (chance((if (e < 35) .34 else if (e < 55) .16 else .08) + (if (busy.isNotEmpty()) .08 else .0))) return Moment("You're ${if (e < 45) "tired" else "only half paying attention"}. Reply with one or two words or a single emoji. Something like lol, wdym, fr, bruh, nah, or your own version. Nothing else.")
        val known = p.tier >= 1
        return Moment(
            when {
                known && x > .965 -> VOICE_NOTE
                known && x > .94 -> return Moment(SONG_LINE, song = true)
                known && x > .925 -> return linkMoment(p)
                known && x > .917 && pollsIn(repo.settings.theme, false) -> return Moment(POLL_LINE, poll = true)
                known && x > .909 && playIn(repo.settings.theme) -> return tossFirst()
                x > .905 -> "You type something, send it and delete it straight away. Put the deleted message first as [UNSEND: the message], then |||, then what you say instead. Don't mention that you deleted something."
                x > .885 -> "Start asking them something, then drop it, like: wait nvm forget i asked. Don't say what it was."
                x > .85 -> "Be confidently wrong about one small detail of what they're talking about. Don't hint that it might be wrong."
                busy.isNotEmpty() && x > .82 -> "Something near you right now is worth a picture. Mention it in a few words and that you cant send a pic rn because you're $busy."
                x > .8 -> "Give this a short answer, then say something unrelated that's on your mind."
                x > .75 -> "Push back on what they said a little, from your own tastes. If you have no opinion, say something dismissive."
                p.cond == "adhd" && x > .6 -> "You lose your train of thought partway through, or answer only part of what they said."
                x > .5 -> "No question in this reply. It can just end."
                else -> ""
            },
        )
    }

    /** You threw something. Most people can't leave that alone. What they get is decided here, so nobody can cheat. */
    private fun tossBack(yours: Media): Moment {
        val they = "They threw ${yours.title} and ${outcome(yours.title, yours.w)}."
        if (chance(.25)) return Moment("$they You don't play along. One very short comment on their throw, or make fun of it.")
        val mine = toss(yours.title)
        val won = if (yours.title == "🎰") "" else if (mine.w > yours.w) " You did better." else if (mine.w < yours.w) " They did better." else " It's a tie."
        return Moment("$they You threw right after them and ${outcome(mine.title, mine.w)}.$won The app shows both throws, so don't write numbers or emoji. One very short comment: gloat, blame the app, or ask for another round.", toss = mine)
    }
    private fun tossFirst(): Moment { val t = toss(DICE.pick()); return Moment("You're bored and threw ${t.title} in this chat. You ${outcome(t.title, t.w)}. The app shows it. Write at most one very short line, maybe daring them to beat it.", toss = t) }
    private fun giving(present: Present, why: String) = Moment("You're giving them a small gift in the app: a ${present.name.lowercase()}. $why Write only the few words that go on it, in your own way of typing. One short message.", present = present.id)

    /** What somebody who texts first might do instead of only writing. */
    private fun extra(p: Person, nudge: String): Moment? {
        val theme = repo.settings.theme
        if (p.tier < 1 || !p.greeted) return null
        return when {
            playIn(theme) && WISH in nudge && p.tier > 1 && chance(.6) -> giving(PRESENTS.filter { it.id in setOf("cake", "bear", "box", "champagne", "flowers") }.pick(), "It's their birthday today.")
            WISH in nudge -> null
            playIn(theme) && p.tier > 2 && chance(.015) -> giving(PRESENTS.pick(), "For no reason at all.")
            playIn(theme) && camera?.films == true && chance(.06) -> Moment(ROUND_LINE, shoot = Media.ROUND)
            onceIn(theme) && camera?.ready == true && chance(.06) -> Moment(ONCE_LINE, shoot = Media.IMAGE)
            else -> null
        }
    }

    /** The photo or clip for what they said it shows. Nothing is sent when none can be found. */
    private suspend fun shoot(moment: Moment, r: Parsed): Media? {
        val c = camera
        val m = if (moment.shoot == Media.ROUND) r.video?.let { (said, shows) -> c?.film(shows.ifEmpty { "street" })?.let { Media(Media.ROUND, it.url, said, w = (said.split(Regex("\\s+")).size / 2.5).roundToInt().coerceIn(3, 60), thumb = it.thumb, credit = it.credit) } }
        else r.photo.takeIf { it.isNotEmpty() }?.let { shows -> c?.search(shows, 1, 900, 1200)?.take(12)?.randomOrNull()?.let { x -> c.used(x); Media(Media.IMAGE, x.url, shows, w = 900, h = 1200, credit = x.credit, once = Media.SEALED) } }
        return m ?: throw ApiError("empty", "There was nothing to send with that. Try again.")
    }

    /** Now and then something older comes up: an old message, a wrong memory, a habit of yours or a pin. */
    private suspend fun aside(p: Person, now: Long): Moment? {
        val x = Random.nextDouble()
        val after = "Answer them first in a few words, then |||, then this. "
        return when {
            x < .035 -> prompts.memoryLane(p, now)?.let { after + it }
            x < .06 -> prompts.wrongMemory(p, now)?.let { after + it }
            x < .085 -> habits(recent(p.id, 200)).randomOrNull()?.let { "You noticed that $it. Tease them about it in a few words, if this is at all the moment for it." }
            x < .097 -> repo.db.messages().pins(p.id).firstOrNull()?.let { "${after}You just saw the pinned message in this chat again: \"${short(it)}\". Say something about it, in a few words." }
            else -> null
        }?.let { Moment(it) }
    }

    /** Dots, nothing, dots again, and then only this. Whatever it was, they thought better of it. */
    private suspend fun giveUp(id: String, p: Person) {
        pause(between(2500.0, 7000.0))
        val s = slot(id)
        if (!Dev.noTyping) for (i in 0..Random.nextInt(2)) {
            if (s.again) return // you wrote, so that gets answered instead
            typing(id, id); pause(between(3500.0, 9000.0)); stopped(id, id); pause(between(1500.0, 5000.0))
        }
        // Sometimes the dots just stop, and that was it.
        if (!s.again && (Dev.on || chance(.6))) receive(id, p, dropped(p))
    }

    /** You pinned something a friend wrote. Some of them have something to say about that. */
    fun pinned(m: Message): Job = scope.launch {
        val p = repo.friend(m.sender) ?: return@launch
        val s = slot(m.chatId)
        val c = repo.chat(m.chatId) ?: return@launch
        if (p.blocked || c.awaiting || s.job?.isActive == true || repo.keys.value.gemini.isBlank() || Life.sleep(p, now()) == Sleep.ASLEEP || !chance(if (p.tier > 0) .4 else .15)) return@launch
        s.job = scope.launch {
            pause(between(5000.0, 20000.0))
            val what = short(m)
            if (c is Group) runGroup(c.id, true, p, "USER just pinned something ${p.name} wrote: \"$what\". ${p.name} says something about that, very short.")
            else run(p.id, "(app information: they just pinned your message \"$what\" in this chat. One very short reaction to being pinned.)", null, Moment())
        }
    }

    // ---------- one friend answering ----------
    private suspend fun run(id: String, nudge: String, plan: Plan?, forced: Moment? = null): Boolean {
        val p = repo.friend(id) ?: return false
        val log = recent(id)
        val texting = nudge.isNotEmpty()
        try {
            val moment = forced ?: if (texting && p.tier > 0 && p.greeted && plan == null && chance(.09)) linkMoment(p) else (if (texting && plan == null) extra(p, nudge) else null) ?: rollMoment(p, log, texting)
            val raw = waiting(id, listOf(id), if (texting) 0.0 else between(400.0, 1600.0)) { gemini.ask(prompts.system(repo.friend(id) ?: p, now(), moment.text), prompts.contents(id, false, log, nudge, files::base64, moment.story?.url.orEmpty())) }
            val r = parseReply(p, raw, log.lastOrNull { it.sender == id }, now(), heavy(log))
            if (r.empty) throw ApiError("empty", "No reply came through.")
            val shot = if (moment.shoot.isEmpty()) null else shoot(moment, r)
            if (plan != null) repo.dropPlan(plan)
            slot(id).errorAt = 0
            deliver(id, r, moment, texting, heavy(log), shot)
            if (!texting) spend(log)
            return true
        } catch (e: CancellationException) { quiet(id); throw e }
        catch (e: Exception) { failed(id, e, texting); return false }
    }

    /**
     * Shows dots while Gemini works, the way someone starts, stops to think and starts again. However the work ends,
     * the dots end with it, so they can never stay behind.
     */
    private suspend fun waiting(id: String, who: List<String>, first: Double, work: suspend () -> String): String = coroutineScope {
        val dots = who.mapIndexed { i, w ->
            launch {
                pause(first + i * between(700.0, 2600.0))
                while (true) { typing(id, w); delay(between(4000, 9000)); stopped(id, w); delay(between(1500, 5000)) }
            }
        }
        try { work() } finally { dots.forEach { it.cancel() }; who.forEach { stopped(id, it) } }
    }

    // ---------- Developer Mode ----------
    /** Makes one thing happen at once instead of waiting for chance. */
    fun force(id: String, what: Force, lore: Lore? = null): Job = scope.launch {
        val p = repo.friend(id) ?: return@launch
        val s = slot(id)
        s.job?.cancelAndJoin()
        s.delivering = false
        quiet(id)
        val first = "(app information: nobody has texted in a while and you're texting first. One short message. Don't repeat anything you already said.)"
        s.job = scope.launch {
            when (what) {
                Force.TEXT -> run(id, prompts.nudge(p, if (p.greeted) Nudge.REGULAR else Nudge.FIRST, now()).first, null, Moment())
                Force.WRONG_CHAT -> run(id, prompts.wrongChat(p), null, Moment())
                Force.BATTERY -> run(id, first, null, afk("battery"))
                Force.VOICE -> run(id, first, null, Moment(VOICE_NOTE))
                Force.SONG -> run(id, first, null, Moment(SONG_LINE, song = true))
                Force.LINK -> run(id, first, null, linkMoment(p))
                Force.EDIT -> run(id, first, null, Moment(slip = true))
                Force.POLL -> if (pollsIn(repo.settings.theme, false)) run(id, first, null, Moment(POLL_LINE, poll = true)) else repo.groups.value.values.firstOrNull { id in it.members }?.let { runGroup(it.id, true, p) }
                Force.NVM -> run(id, first, null, Moment(nvm = true))
                Force.CALLBACK -> run(id, first, null, Moment(prompts.memoryLane(p, now()) ?: "Bring up something from earlier in this chat."))
                Force.WRONG_MEMORY -> run(id, first, null, Moment(prompts.wrongMemory(p, now()) ?: "Bring up something they said and get one harmless detail wrong, sure of yourself."))
                Force.HABIT -> run(id, first, null, Moment("You noticed that ${habits(recent(id, 200)).randomOrNull() ?: "they always write to you at the same time of day"}. Tease them about it in a few words."))
                Force.SIDE -> repo.groups.value.values.firstOrNull { id in it.members }.let { g -> if (g == null) run(id, first, null, Moment()) else run(id, prompts.aside(g, recent(g.id, 5).filter { it.sender != SYS }, feudIn(g)), null, Moment()) }
                Force.EFFECT -> run(id, first, null, Moment("Something good or stupid just happened to you and you tell them in a few words.", effect = EFFECTS.pick()))
                Force.DICE -> run(id, first, null, tossFirst())
                Force.PRESENT -> run(id, first, null, giving(PRESENTS.pick(), "For no reason at all."))
                Force.ROUND -> run(id, first, null, Moment(ROUND_LINE, shoot = Media.ROUND))
                Force.ONCE -> run(id, first, null, Moment(ONCE_LINE, shoot = Media.IMAGE))
                Force.BURST -> recent(id).lastOrNull { it.mine }?.let { if (it.reactions.none { r -> id in r.by }) react(it.id, listOf("😭", "💀", "🔥", "❤️", "😂").pick(), id, true) }
                Force.STORY, Force.LOOK, Force.CALL -> {} // Not something they write in a chat. Stories, Social and Calls do these.
                Force.GOSSIP -> run(id, lore?.let { prompts.gossip(it) } ?: first, null, Moment())
            }
            repo.editPerson(id) { it.copy(greeted = true) }
        }
        s.job?.join()
    }

    // ---------- calls ----------
    /** Whether your last messages were about something that can't wait. */
    suspend fun urgent(id: String) = heavy(recent(id))

    /** They are on the phone now, so nothing they were about to write is sent any more. */
    suspend fun hush(id: String) { slot(id).let { it.job?.cancelAndJoin(); it.delivering = false; it.again = false }; quiet(id); repo.editPerson(id) { it.copy(awaiting = false, holdUntil = 0, readHold = false, seenTs = now(), onlineUntil = now() + HOUR) } }

    /** The entry a call leaves in the chat. */
    suspend fun logCall(id: String, mine: Boolean, kind: String, seconds: Int, films: Int = 0): Message? {
        val p = repo.friend(id) ?: return null
        val media = Media(Media.CALL, kind = kind, w = seconds, h = films)
        if (!mine && kind == Media.MISSED) return receive(id, p, "", media)
        val now = now(); val last = if (timersIn(repo.settings.theme)) p.timer else 0
        return repo.addMessage(Message(newId(), id, if (mine) ME else id, "", now, media, arrives = if (mine) now else 0, lasts = last, goneAt = if (last > 0) now + last else 0)).also { if (last > 0) fade() }
    }

    /** They see later that you called, and answer that like a message. */
    suspend fun missed(id: String) { repo.editPerson(id) { it.copy(awaiting = true, pings = 0, greeted = true, nextPingAt = rollPing(it, now())) }; schedule(id)?.join() }

    /** They write something about a call that came to nothing. */
    suspend fun about(id: String, nudge: String) {
        val s = slot(id)
        if (repo.friend(id)?.let { it.blocked || it.awaiting } != false || s.job?.isActive == true || phone?.on(id) == true || repo.keys.value.gemini.isBlank()) return
        val job = scope.launch { run(id, nudge, null, Moment()) }
        s.job = job; job.join()
    }

    /** After a talk: they feel closer to you, and remember what it was about. The words themselves are thrown away. */
    suspend fun talked(id: String, message: String, seconds: Int, said: List<Said>, films: List<String> = emptyList()) {
        val now = now()
        repo.editPerson(id) { it.copy(onlineUntil = now + 6 * MINUTE) }
        if (seconds < 8) return
        repo.editPerson(id) { addXp(shiftMood(it, if (seconds > 60) 7.0 else 2.0, now), min(14, 2 + seconds / 60 * 2)).copy(pings = 0, greeted = true, nextPingAt = rollPing(it, now)) }
        val seen = films.joinToString("") { "[they watched \"$it\" together during the call]\n" }
        val log = seen + said.joinToString("\n") { "${if (it.mine) "USER" else "FRIEND"}: ${it.text.trim()}" }.takeLast(24_000)
        if (said.count { it.mine } < 2) return
        val o = absorb(id, log, call = true) ?: return
        // In a chat where messages disappear, nothing about the call stays either.
        if ((repo.friend(id)?.timer ?: 0) > 0) return
        val gist = o.at("gist").str().trim().replace('\n', ' ').take(160)
        if (gist.isNotEmpty()) repo.editMessage(message) { m -> m.copy(media = m.media?.copy(by = gist)) }
    }

    // ---------- stories ----------
    /** A friend likes your story. Signal sends that as a message, Telegram only shows it on the story. */
    suspend fun likeStory(id: String, s: Story, emoji: String) {
        repo.editStory(s.id) { if (it.likes.any { l -> id in l.by }) it else it.like(id, emoji) }
        val p = repo.friend(id) ?: return
        if (repo.settings.theme == "signal" && !p.awaiting && slot(id).job?.isActive != true) receive(id, p, emoji, reply = Reply(Story.REF + s.id, ME, storyLine(s)))
    }

    /** A friend writes to you about your story. */
    fun answerStory(id: String, s: Story): Job = scope.launch {
        val p = repo.friend(id) ?: return@launch
        val slot = slot(id)
        if (p.awaiting || !p.greeted || slot.job?.isActive == true || repo.keys.value.gemini.isBlank()) return@launch
        val job = scope.launch { run(id, prompts.onStory(s), null, Moment(story = s)) }
        slot.job = job
        job.join()
    }

    // ---------- polls ----------
    /** You pick an answer, or take it back. When a friend made the poll they may have something to say about it. */
    fun vote(messageId: String, option: Int): Job = scope.launch {
        var m: Message? = null
        repo.editMessage(messageId) { old -> old.copy(media = old.media?.let { it.copy(poll = it.poll?.toggle(ME, option)) }).also { m = it } }
        val x = m ?: return@launch
        val p = repo.friend(x.chatId) ?: return@launch
        val s = slot(p.id)
        if (x.sender != p.id || ME !in x.media?.poll?.voters.orEmpty() || p.blocked || p.awaiting || s.job?.isActive == true || Life.sleep(p, now()) == Sleep.ASLEEP || repo.keys.value.gemini.isBlank() || !chance(.6)) return@launch
        s.job = scope.launch {
            pause(between(4000.0, 14000.0))
            val picked = repo.db.messages().get(messageId)?.media?.poll?.options?.filter { ME in it.by }?.joinToString { it.text }.orEmpty()
            if (picked.isNotEmpty()) run(p.id, "(app information: they just voted \"$picked\" in your poll \"${x.media?.title}\". React in a few words, or make fun of their pick.)", null, Moment())
        }
    }

    /** A friend votes once and leaves it at that. */
    private suspend fun cast(messageId: String, who: String, option: Int) = repo.editMessage(messageId) { m ->
        val v = m.media?.poll
        if (v == null || m.deleted || option !in v.options.indices || who in v.voters) m else m.copy(media = m.media.copy(poll = v.toggle(who, option)))
    }

    /** Whoever didn't vote while writing does it later, when they come across the poll. Some never do. */
    private suspend fun tally() {
        val now = now()
        for (m in repo.polls(now - 2 * DAY)) {
            val v = m.media?.poll ?: continue
            val c = repo.chat(m.chatId) ?: continue
            if (c is Person && c.awaiting) continue // they vote in their answer
            for (p in if (c is Group) repo.members(c) else listOf(c as Person)) {
                val h = hash(m.id + p.id)
                if (p.blocked || p.id in v.voters || h > .9) continue
                if (now < m.ts + ((15_000 + h * h * 3 * HOUR) * pace * Dev.pace).toLong() || Life.sleep(p, now) == Sleep.ASLEEP) continue
                // Popular answers get more votes, like they do in any group.
                val pool = v.options.indices.flatMap { i -> List(1 + v.options[i].by.size) { i } }
                cast(m.id, p.id, pool.pick(hash(p.id + m.id + "pick")))
                if (signals.openChat == m.chatId) signals.sound("react")
            }
        }
    }

    private fun afk(kind: String) = Moment(when (kind) { "battery" -> "Your phone is about to die. Send only a few words about it, like: hold on 2%"; "wifi" -> "Your internet is cutting out. Send only a few words about it."; else -> "You have to step away right now (${listOf("food is ready", "someone is calling", "someone is at the door", "a quick errand", "laundry").pick()}). Send only two to four words about it, like: brb eating" }, afk = kind)

    private fun failed(id: String, e: Exception, nudge: Boolean) {
        val s = slot(id)
        s.delivering = false
        s.again = false
        s.errorAt = now()
        if (e !is ApiError) android.util.Log.w("Nook", "A reply failed", e)
        setLive(id, if (nudge) Live() else Live(error = e as? ApiError ?: ApiError("bad", "Something went wrong with that reply.")))
    }

    /** Real words a minute. PC people type in bursts, phone people are slower and stop halfway more often. */
    private suspend fun typeOut(chatId: String, p: Person, text: String, heavy: Boolean, group: Boolean, already: Double = 0.0) {
        if (Dev.noTyping) return
        val now = now()
        val pc = p.role.fp.device == "pc"
        val tired = (if (Life.sleep(p, now) == Sleep.SLEEPY) 1.4 else 1.0) * (1.2 - Life.energy(p, now) / 400.0)
        val ms = ((((if (pc) 350 else 700) + text.length / (p.wpm() * 5.0) * MINUTE * between(.7, 1.15)) * tired).coerceIn(500.0, if (heavy) 5000.0 else if (pc) 11000.0 else 16000.0) - already).coerceAtLeast(400.0)
        try {
            if (!heavy && already == 0.0 && chance(if (group) .05 else if (pc) .08 else .15)) { typing(chatId, p.id); pause(between(2000.0, 5000.0)); stopped(chatId, p.id); pause(between(1500.0, 4500.0)) }
            typing(chatId, p.id)
            if (pc || ms < 5000) { pause(ms); return }
            pause(ms * .55)
            if (chance(.35)) { stopped(chatId, p.id); pause(between(600.0, 1800.0)); typing(chatId, p.id) }
            pause(ms * .45)
        } finally { stopped(chatId, p.id) }
    }

    private suspend fun sayBubble(chatId: String, p: Person, text: String, heavy: Boolean, group: Boolean, reply: Reply? = null, already: Double = 0.0, slip: Boolean = false, effect: String = ""): Boolean {
        typeOut(chatId, p, text, heavy, group, already)
        if (repo.chat(chatId) == null) return false
        val rate = p.typo * (if (Life.sleep(p, now()) == Sleep.SLEEPY) 2.0 else 1.0) * (if (p.cond == "dyslexia") 1.8 else 1.0)
        val bad = if (slip || !heavy && chance(rate)) slip(text) else null
        val m = receive(chatId, p, bad?.first ?: text, reply = reply, effect = effect) ?: return false
        if (bad == null) {
            // A thumb slips and the same message goes out twice.
            if (!group && !heavy && text.length < 60 && chance(.012)) { pause(between(200.0, 700.0)); val twin = receive(chatId, p, text) ?: return false; if (chance(.6)) { pause(between(1200.0, 3000.0)); unsend(twin.id) } }
            return true
        }
        val x = if (slip) 0.0 else Random.nextDouble()
        if (x < .42) { pause(between(1500.0, 3600.0)); repo.editMessage(m.id) { it.copy(text = text, edited = true, was = bad.first) } }
        else if (x < .78) { pause(between(700.0, 1600.0)); return receive(chatId, p, "*" + bad.second) != null }
        return repo.chat(chatId) != null
    }

    private suspend fun unsend(id: String) = repo.editMessage(id) { it.copy(deleted = true, text = "", media = null, edited = false) }

    private suspend fun deliver(id: String, r: Parsed, moment: Moment, nudge: Boolean, heavy: Boolean, shot: Media? = null) {
        val s = slot(id)
        s.delivering = true
        s.again = false
        val now = now()
        if (!nudge && r.vibe != 0) repo.editPerson(id) { addXp(shiftMood(it, r.vibe * 6.0, now), r.vibe) }
        val p = repo.friend(id) ?: return
        if (r.react.isNotEmpty() && !nudge) recent(id).lastOrNull { it.mine }?.let { m ->
            if (m.reactions.none { p.id in it.by }) { react(m.id, r.react, p.id, burst = burstsIn(repo.settings.theme) && (r.vibe == 2 || chance(.1))); signals.sound("react"); if (r.bubbles.isNotEmpty() || r.voice.isNotEmpty()) pause(between(300.0, 800.0)) }
        }
        if (r.voice.isNotEmpty()) {
            typing(id, id); pause(between(2500.0, 5000.0)); quiet(id)
            receive(id, p, "", Media(Media.VOICE, title = r.voice, w = (r.voice.split(Regex("\\s+")).size / 2.5).roundToInt().coerceIn(2, 90)))
        }
        if (r.vote > 0) recent(id, 14).lastOrNull { it.media?.type == Media.POLL && p.id !in it.media.poll?.voters.orEmpty() }?.let { m -> cast(m.id, p.id, r.vote - 1); signals.sound("react"); if (r.bubbles.isNotEmpty()) pause(between(500.0, 1500.0)) }
        if (r.poll != null && moment.poll) {
            typing(id, id); pause(between(2500.0, 6000.0)); quiet(id)
            receive(id, p, "", r.poll)
        }
        if (r.unsend.isNotEmpty() && !heavy) {
            typeOut(id, p, r.unsend, heavy, false)
            val m = receive(id, p, r.unsend); pause(between(1300.0, 3200.0)); if (m != null) unsend(m.id); pause(between(500.0, 1500.0))
        }
        if (moment.song) {
            val t = Life.presence(p, now()).rich?.track ?: World.track(p, "${now()}")
            receive(id, p, "", Media(Media.MUSIC, title = t.title, by = t.by, w = World.trackSeconds(t))); pause(700.0)
        }
        moment.link?.let { l -> receive(id, p, "", Media(Media.LINK, title = l.title, by = l.by, kind = l.kind, w = l.w)); pause(between(600.0, 1500.0)) }
        if (moment.toss != null) { pause(between(600.0, 1800.0)); receive(id, p, "", moment.toss); pause(3600.0) }
        if (shot != null) { typing(id, id); pause(between(2500.0, 6000.0)); quiet(id); receive(id, p, "", shot); if (r.bubbles.isNotEmpty()) pause(between(700.0, 2000.0)) }
        // The words of a gift are on the gift.
        val bubbles = if (moment.present.isEmpty()) r.bubbles else emptyList()
        if (moment.present.isNotEmpty()) { typing(id, id); pause(between(2000.0, 5000.0)); quiet(id); receive(id, p, "", Media(Media.PRESENT, title = moment.present, by = r.bubbles.firstOrNull().orEmpty().take(200))) }
        val effect = if (!effectsIn(repo.settings.theme, false) || heavy) "" else moment.effect.ifEmpty { r.effect.takeIf { recent(id, 40).none { m -> m.sender == id && m.effect.isNotEmpty() } }.orEmpty() }
        // What has disappeared can't be quoted.
        val quote = moment.quote?.takeIf { repo.db.messages().get(it.id) != null }?.let { Reply(it.id, it.sender, previewOf(it).take(160)) } ?: moment.story?.let { Reply(Story.REF + it.id, ME, storyLine(it)) }
        for ((i, b) in bubbles.withIndex()) {
            if (repo.friend(id)?.blocked != false) break
            if (!sayBubble(id, p, b, heavy, false, if (i == 0) quote else null, slip = moment.slip && i == 0, effect = if (i == 0) effect else "")) break
            if (i < bubbles.size - 1) pause(between(150.0, 500.0))
        }
        if (moment.nvm || !nudge && !heavy && !s.again && p.tier > 0 && r.bubbles.isNotEmpty() && !r.gn && moment.afk.isEmpty() && signals.openChat == id && chance(.03)) giveUp(id, p)
        s.delivering = false
        quiet(id)
        repo.editChat(id, awaiting = false)
        val end = now()
        repo.editPerson(id) { f ->
            var q = f.copy(onlineUntil = end + 6 * MINUTE)
            if (r.gn) q = q.copy(gnUntil = Life.wakeTime(f, end), onlineUntil = 0, wokenUntil = 0)
            if (moment.afk.isNotEmpty()) {
                val m = if (moment.afk == "battery") between(25.0, 60.0) else between(12.0, 45.0)
                val until = end + (m * MINUTE).toLong()
                val back = when { moment.afk == "battery" -> "Your phone had died. Say that you found a charger, in a few words."; moment.afk == "wifi" -> "Your internet is back. Say so in a few words."; f.memory == "scatter" || f.cond == "adhd" -> "You forgot what you were talking about and say so."; else -> "Say you're back in a word or two, or just carry on." }
                q = q.copy(afkWhy = moment.afk, afkUntil = until, onlineUntil = 0, back = "You just came back after about ${m.roundToInt()} minutes. $back", nextPingAt = if (chance(.7) && f.nextPingAt !in end..until) until else f.nextPingAt)
            }
            q
        }
        if (s.again) { s.again = false; repo.editChat(id, awaiting = true); s.job = null; schedule(id) }
        else repo.friend(id)?.let { f -> if (f.sinceMem >= f.memAt) learning = scope.launch { learn(id) } }
    }

    private suspend fun receive(chatId: String, from: Person, text: String, media: Media? = null, reply: Reply? = null, effect: String = ""): Message? {
        val chat = repo.chat(chatId) ?: return null
        val open = signals.openChat == chatId; val now = now()
        val last = if (timersIn(repo.settings.theme)) chat.timer else 0
        val m = repo.addMessage(Message(newId(), chatId, from.id, text, now, media, reply, effect = effect, lasts = last, goneAt = if (last > 0 && open) now + last else 0))
        if (m.goneAt > 0) fade()
        val me = repo.me
        val silent = chat.muted || repo.friend(from.id)?.muted == true || me.status == "dnd" && repo.settings.dndQuiet
        repo.editChat(chatId, awaiting = false, unread = if (open) 0 else chat.unread + 1)
        if (open) { if (!silent) signals.sound("receive") }
        else signals.alert(chatId, from, chat.title, if (repo.settings.hideText) HIDDEN else (if (chat is Group) "${from.shown}: " else "") + previewOf(m), silent)
        return m
    }

    // ---------- photos you can look at once ----------
    /** They have seen your view-once photos, so those are gone now. */
    private suspend fun spend(log: List<Message>) { for (m in log) if (m.mine && m.media?.once == Media.SEALED) opened(m.id) }

    /** Somebody looked at it. The photo itself is deleted, only the fact stays. */
    suspend fun opened(messageId: String) {
        val x = repo.db.messages().get(messageId)?.media?.takeIf { it.once == Media.SEALED } ?: return
        repo.editMessage(messageId) { it.copy(media = Media(Media.IMAGE, title = x.title, once = Media.OPENED)) }
        drop(x.url)
    }
    private suspend fun drop(url: String) { if (url.startsWith(MediaFiles.SCHEME) && !repo.uses(url)) files.delete(url) }

    // ---------- messages that disappear ----------
    /** How long new messages in this chat last from now on. */
    fun setTimer(id: String, ms: Long): Job = scope.launch {
        val c = repo.chat(id) ?: return@launch
        if (c.timer == ms) return@launch
        if (c is Group) repo.editGroup(id) { it.copy(timer = ms) } else repo.editPerson(id) { it.copy(timer = ms) }
        repo.addMessage(Message(newId(), id, SYS, if (ms == 0L) "You turned off disappearing messages." else "You set the disappearing message time to ${timerName(ms)}.", now()))
    }

    /** One at a time, and never stopped half way: a photo has to go together with its message. */
    private suspend fun expire() = withContext(NonCancellable) { expiring.withLock {
        for (m in repo.dropExpired(now())) {
            if (m.sender != SYS) echo[m.chatId] = (echo[m.chatId].orEmpty() + m).takeLast(30)
            m.media?.url?.let { drop(it) }
        }
    } }

    /** Takes messages away on the minute while the app runs. When it is closed the worker and the next start do. */
    private fun fade() {
        fading?.cancel()
        fading = scope.launch { while (true) { expire(); delay(((repo.nextGone() ?: break) - now()).coerceIn(20, HOUR)) } }
    }

    suspend fun react(messageId: String, emoji: String, by: String, burst: Boolean = false) = repo.editMessage(messageId) { m ->
        val r = m.reactions.find { it.emoji == emoji }
        m.copy(reactions = when {
            r == null -> m.reactions + Reaction(emoji, listOf(by), if (burst) listOf(by) else emptyList())
            // Making an ordinary one super keeps it.
            burst && by in r.by && by !in r.burst -> m.reactions.map { x -> if (x === r) x.copy(burst = x.burst + by) else x }
            by in r.by -> m.reactions.mapNotNull { x -> if (x !== r) x else x.copy(by = x.by - by, burst = x.burst - by).takeIf { it.by.isNotEmpty() } }
            else -> m.reactions.map { x -> if (x === r) x.copy(by = x.by + by, burst = if (burst) x.burst + by else x.burst) else x }
        })
    }

    // ---------- group chats: one call writes the round, delivery takes turns ----------
    private suspend fun runGroup(id: String, nudge: Boolean, host: Person? = null, note: String = ""): Boolean {
        val g = repo.group(id) ?: return false
        val log = recent(id)
        val s = slot(id)
        val now = now()
        try {
            val heavy = heavy(log)
            val up = repo.members(g).filter { !it.blocked && (Life.sleep(it, now) != Sleep.ASLEEP || heavy) && now > it.afkUntil }.shuffled()
            if (up.isEmpty()) { if (!nudge) repo.editChat(id, holdUntil = max(holdFor(g, log, now), now + 5 * MINUTE)); return false }
            val last = log.lastOrNull()?.text?.lowercase() ?: ""
            val named = up.filter { p -> p.username in last || p.shown.trim().length > 2 && Regex("(^|\\W)${Regex.escape(p.shown.trim().lowercase())}($|\\W)").containsMatchIn(last) }
            val speakers = (listOfNotNull(host) + named + up).distinct().take(max(named.size, 1 + Random.nextInt(min(4, up.size))))
            val open = log.takeLast(12).lastOrNull { it.media?.type == Media.POLL && !it.deleted }?.takeIf { m -> speakers.any { it.id !in m.media?.poll?.voters.orEmpty() } }
            val asks = host?.takeIf { note.isEmpty() } ?: speakers.first().takeIf { open == null && note.isEmpty() && !heavy && it.tier > 0 && chance(if (nudge) .12 else .02) }
            // You threw something, and one or two of them can't leave that alone.
            val yours = lastMine(log).lastOrNull()?.media?.takeIf { it.type == Media.DICE && !nudge && note.isEmpty() }
            val throws = if (yours == null) emptyList() else speakers.take(2).filter { chance(.7) }.map { it to toss(yours.title) }
            val said = if (yours == null) note else "USER threw ${yours.title} and ${outcome(yours.title, yours.w)}. " + throws.joinToString("") { (p, t) -> "${p.name} threw right after and ${outcome(t.title, t.w)}. " } + "The app shows the throws, so nobody writes numbers. They gloat, blame the app or don't care, in a few words."
            val raw = waiting(id, speakers.take(1 + Random.nextInt(3)).map { it.id }, between(800.0, 2500.0)) { gemini.ask(prompts.group(g, speakers, nudge, !nudge && serious(log), now, open, asks, said), prompts.contents(id, true, log, if (nudge) "(app information: the chat has been quiet)" else "", files::base64), json = true) }
            val j = looseJson(raw)
            val lines = ((j as? JsonArray) ?: j.at("messages").items()).mapNotNull { x ->
                val who = x.at("who").str().removePrefix("@").lowercase()
                val p = speakers.find { it.username == who || it.name.lowercase() == who } ?: return@mapNotNull null
                val t = fingerprint(p, cleanBubble(p, x.at("text").str().take(600).replace(Regex("\\[[A-Z]+:?[^\\]]*\\]"), "").replace(Regex("\\|{3,}"), " ")), now)
                val vote = if (open == null) 0 else x.at("vote").int() ?: 0
                val poll = if (asks?.id != p.id) null else x.at("poll").let { v -> pollOf(p, v.at("question").str(), v.at("options").items().map { it.str() }, now) }
                if (t.isEmpty() && vote == 0 && poll == null) return@mapNotNull null
                val re = x.at("re").str().trim().trimEnd('.', '…').take(40).lowercase()
                Line(p, t, if (re.length < 3) null else log.dropLast(1).lastOrNull { !it.deleted && it.sender != p.id && it.text.lowercase().startsWith(re) }?.let { Reply(it.id, it.sender, previewOf(it).take(160)) }, vote, poll)
            }.take(6)
            if (lines.isEmpty()) throw ApiError("empty", "No reply came through.")
            ((j as? JsonArray) ?: j.at("messages").items()).firstNotNullOfOrNull { x -> x.at("plan").let { v -> v.at("what").str().trim().take(80).takeIf { it.isNotEmpty() }?.to(v.at("day").str()) } }?.let { (what, day) -> groupPlan(id, what, day) }
            s.errorAt = 0
            s.delivering = true
            s.again = false
            for ((p, t) in throws) { pause(between(700.0, 2500.0)); receive(id, p, "", t) }
            if (throws.isNotEmpty()) pause(3200.0)
            coroutineScope {
                var early: Job? = null; var since = 0L
                for ((i, l) in lines.withIndex()) {
                    val p = l.who
                    if (repo.friend(p.id) == null) continue
                    // Whoever is next often starts before this one is done, so two or three people type at once.
                    val next = lines.getOrNull(i + 1)?.who?.takeIf { it.id != p.id && !Dev.noTyping && chance(.6) }
                    val head = if (since > 0) (now() - since).toDouble().coerceAtMost(8000.0) else 0.0
                    early?.cancel(); early = null; since = 0
                    if (next != null) early = launch { pause(between(500.0, 2500.0)); since = now(); typing(id, next.id) }
                    if (l.vote > 0 && open != null) { cast(open.id, p.id, l.vote - 1); signals.sound("react") }
                    if (l.poll != null) { typeOut(id, p, l.poll.title, heavy, true); if (receive(id, p, "", l.poll) == null) break }
                    if (l.text.isNotEmpty() && !sayBubble(id, p, l.text, heavy, true, l.reply, head)) break
                    repo.editPerson(p.id) { it.copy(onlineUntil = now() + 6 * MINUTE) }
                    if (s.again) break // you spoke, so the room reacts to that instead
                    if (i < lines.size - 1) pause(if (lines[i + 1].who.id == p.id) between(200.0, 600.0) else between(900.0, 3200.0))
                }
                early?.cancel()
            }
            s.delivering = false
            quiet(id)
            repo.editChat(id, awaiting = s.again)
            if (s.again) { s.again = false; s.job = null; schedule(id) }
            else if (!heavy && !serious(log)) sideTalk(g, up)
            if (!nudge) spend(log)
            return true
        } catch (e: CancellationException) { quiet(id); throw e }
        catch (e: Exception) { failed(id, e, nudge); return false }
    }

    private fun feudIn(g: Group): Feud? {
        val m = repo.members(g)
        return m.flatMapIndexed { i, a -> m.drop(i + 1).filter { b -> repo.mutuals(a).any { it.id == b.id } }.mapNotNull { b -> Circle.feud(a, b, now()) } }.firstOrNull { !it.over }
    }

    /** Somebody from the group writes to you alone about what was just said there. Likelier while two of them are fighting. */
    private fun sideTalk(g: Group, up: List<Person>) {
        val f = feudIn(g)
        if (!repo.settings.pings || !chance(if (f != null) .22 else .05)) return
        val p = up.filter { it.tier > 0 && it.greeted && !it.awaiting && slot(it.id).job?.isActive != true }.sortedByDescending { f?.has(it.id) == true }.firstOrNull() ?: return
        slot(p.id).job = scope.launch {
            pause(between(8000.0, 60_000.0))
            val l = recent(g.id, 6).filter { it.sender != SYS && !it.deleted }.takeLast(5)
            if (l.any { it.sender != p.id } && repo.friend(p.id)?.awaiting == false) run(p.id, prompts.aside(g, l, f), null, Moment())
        }
    }

    /** The group agreed on a day, so they come back to it then. */
    private suspend fun groupPlan(id: String, what: String, day: String) {
        val d = runCatching { LocalDate.parse(day) }.getOrNull() ?: return
        val today = LocalDate.now()
        if (d.isBefore(today) || d.isAfter(today.plusDays(21)) || repo.db.vault().plans(id).size >= 2) return
        val at = dayAt(d, 0, between(18.0, 20.5))
        if (at < now() + HOUR) return
        repo.addPlan(Plan(personId = id, text = what, at = at))
        repo.editGroup(id) { it.copy(nextPingAt = min(it.nextPingAt, at)) }
    }
    private class Line(val who: Person, val text: String, val reply: Reply?, val vote: Int, val poll: Media?)

    // ---------- the hidden memory vault ----------
    private suspend fun learn(id: String) {
        val p = repo.editPerson(id) { it.copy(sinceMem = 0, memAt = 8 + Random.nextInt(3)) } ?: return
        val log = recent(id, 28).filter { it.sender != SYS && !it.deleted }.joinToString("\n") { "${if (it.mine) "USER" else "FRIEND"}: ${prompts.plain(it)}" }
        absorb(id, log)
        // One word every few days at most, and three in all.
        val now = now(); val picked = repo.db.vault().of(id).filter { it.kind == SLANG }
        if (p.tier > 1 && picked.size < 3 && picked.none { now - it.ts < 5 * DAY }) rubsOff(p, recent(id, 200), picked.mapTo(HashSet()) { it.text })?.let { repo.remember(listOf(Memory(personId = id, kind = SLANG, text = it, ts = now)), 3) }
    }

    /** Turns something that was said into memories, plans and gossip. Returns the whole answer, or null when there was none. */
    private suspend fun absorb(id: String, log: String, call: Boolean = false): JsonElement? {
        val p = repo.friend(id) ?: return null
        val now = now()
        val have = repo.db.vault().of(id)
        val o = try { gemini.askJson(prompts.memory(p, have.filter { it.kind != SELF && it.kind != SLANG }, log, now, call), model = Gemini.LITE) }
        catch (e: ApiError) { repo.editPerson(id) { it.copy(memAt = 4) }; return null } // quiet background work, tried again a few messages later
        if (o == null || repo.friend(id) == null) return null
        val known = have.mapTo(HashSet()) { it.text.lowercase() }
        fun fresh(k: String) = o.at(k).items().map { it.str().trim().take(140) }.filter { it.isNotEmpty() && known.add(it.lowercase()) }.take(2).map { Memory(personId = id, kind = k, text = it, ts = now) }
        val new = (VAULT - "birthday").flatMap(::fresh)
        repo.remember(new + fresh(SELF), MAX_MEMORIES)
        for (x in o.at("plans").items().take(3)) {
            val d = runCatching { LocalDate.parse(x.at("day").str()) }.getOrNull() ?: continue
            if (!d.isBefore(LocalDate.now()) && d.isBefore(LocalDate.now().plusDays(90))) addPlan(id, x.at("t").str(), dayAt(d, 0, between(17.0, 21.0)))
        }
        Regex("^(\\d\\d)-(\\d\\d)$").find(o.at("birthday").str().trim())?.let { m ->
            if (prompts.birthdayOf(have) == null && runCatching { LocalDate.of(2024, m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.isSuccess) { repo.remember(listOf(Memory(personId = id, kind = "birthday", text = "Their birthday is ${m.value}", ts = now)), MAX_MEMORIES); repo.editPerson(id) { it.copy(nextPingAt = min(it.nextPingAt, rollPing(it, now))) } }
        }
        gossip(p, new.filter { it.kind != "inside_jokes" }.map { it.text }, now)
        return o
    }

    /** What one friend tells another. Anything private stays where it was said. */
    private suspend fun gossip(p: Person, items: List<String>, now: Long) {
        val mu = repo.mutuals(p)
        val ok = items.filter { !PRIVATE.containsMatchIn(it) && !HEAVY.containsMatchIn(it) }
        if (mu.isEmpty() || ok.isEmpty() || p.tier < 1 || !chance(.4)) return
        repo.addLore(Lore(ts = now, a = p.id, b = mu.pick().id, text = ok.pick(), tell = true))
    }

    // ---------- friends texting first ----------
    private suspend fun checkPings() {
        if (pinging || repo.keys.value.gemini.isBlank()) return
        pinging = true
        try {
            val s = repo.settings
            val due = repo.chats().filter { it.nextPingAt <= now() && (it !is Person || !it.blocked) }.sortedBy { it.nextPingAt }.take(3)
            for (c in due) {
                val now = now()
                val p = c as? Person
                val slot = slot(c.id)
                val first = p != null && !p.greeted
                if (slot.job?.isActive == true || c.awaiting || !s.pings && !first || phone?.on(c.id) == true) continue
                if (p != null && Life.sleep(p, now) == Sleep.ASLEEP) { repo.editChat(c.id, nextPingAt = Life.wakeTime(p, now) + between(5 * MINUTE, 60 * MINUTE)); continue }
                if (!first && repo.me.status == "dnd" && !s.dndPings && p?.attach != "clingy") { repo.editChat(c.id, nextPingAt = now + 30 * MINUTE); continue }
                val next = rollPing(c, now)
                if (c.pings >= 3 * Dev.boost) { repo.editChat(c.id, nextPingAt = next); continue } // three unanswered in a row is enough
                if (p != null && !first && prompts.duePlan(repo.db.vault().plans(p.id), now) == null && phone?.rings(p) == true) { repo.editChat(c.id, nextPingAt = next, pings = c.pings + 1); continue }
                var ok = false
                val job = scope.launch {
                    ok = if (p == null) {
                        val plan = prompts.duePlan(repo.db.vault().plans(c.id), now)
                        runGroup(c.id, true, note = plan?.let { "The group said they'd do this around now: \"${it.text}\". Somebody brings it up. One is late, one forgot, one has an excuse. It can still happen or fall apart. USER may join in by writing here." }.orEmpty()).also { if (it && plan != null) repo.dropPlan(plan) }
                    }
                    else { val (text, plan) = prompts.nudge(p, if (!first) Nudge.REGULAR else if (p.asked) Nudge.ACCEPTED else Nudge.FIRST, now); run(p.id, text, plan) }
                }
                slot.job = job
                repo.editPerson(c.id) { it.copy(onlineUntil = now + 8 * MINUTE) }
                job.join()
                if (ok) {
                    // Someone whose phone just died comes back when it's charged, not at a random time.
                    val back = repo.friend(c.id)?.let { it.afkUntil > now() && it.nextPingAt == it.afkUntil } == true
                    repo.editChat(c.id, nextPingAt = if (back) null else next, pings = c.pings + 1)
                    repo.editPerson(c.id) { it.copy(greeted = true) }
                }
                else if (!job.isCancelled) repo.editChat(c.id, nextPingAt = now() + between(10 * MINUTE, 20 * MINUTE))
                pause(between(500.0, 1500.0))
            }
        } finally { pinging = false }
    }

    /** Picks up replies that were waiting for someone to wake up, come back or finish work, then lets friends text first. */
    suspend fun sweep(wait: Boolean) {
        val now = now()
        expire()
        if (fading?.isActive != true) fade()
        if (repo.keys.value.gemini.isNotBlank()) {
            val jobs = repo.chats().filter { c ->
                val s = slot(c.id)
                val e = _live.value[c.id]?.error?.code
                c.awaiting && (c !is Person || !c.blocked) && s.job?.isActive != true && now >= c.holdUntil && (s.errorAt == 0L || e !in setOf("badkey", "nomodel", "bad") && now - s.errorAt > 3 * MINUTE)
            }.mapNotNull { schedule(it.id, if (it.holdUntil > 0) Haste.HELD else Haste.QUICK) }
            if (wait) jobs.joinAll()
        }
        checkPings()
        tally()
        if (wait) { slots.values.mapNotNull { it.job }.filter { it.isActive }.joinAll(); learning?.join() }
    }

    fun read(id: String) { scope.launch { if (repo.startTimers(id, now())) fade(); if ((repo.chat(id)?.unread ?: 0) > 0) repo.editChat(id, unread = 0) } }
}
