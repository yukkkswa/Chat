package app.nookdm.chat.engine

import androidx.compose.runtime.Immutable
import app.nookdm.chat.audio.CallAudio
import app.nookdm.chat.data.DAY
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Repo
import app.nookdm.chat.data.newId
import app.nookdm.chat.net.ApiError
import app.nookdm.chat.net.Cinema
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Stage { RINGING, CONNECTING, LIVE, ENDED }

/** The one call there can be at a time. */
@Immutable
data class Ongoing(
    val id: String, val friend: String, val incoming: Boolean, val stage: Stage = Stage.RINGING, /** When it was picked up. */ val since: Long = 0,
    val muted: Boolean = false, val loud: Boolean = false, /** Only a strip at the top, so you can use the rest of the app. */ val small: Boolean = false,
    val mine: Boolean = false, val theirs: Boolean = false, val weak: Boolean = false, val note: String = "", /** What you two are watching. */ val film: Film? = null, /** [note] is something you can do something about. */ val broken: Boolean = false,
) { val on get() = stage != Stage.ENDED }

enum class Pick { TAKE, REFUSE, MISS }

/** What a friend does when you call. [after] is how long it rings first. */
class Verdict(val pick: Pick, val after: Long, val why: String = "")

/**
 * Whether somebody picks up, from their day and how well they know you. [tries] is how often you called in the last ten
 * minutes, and [roll] is luck, from 0 to 1.
 */
fun answers(p: Person, now: Long, tries: Int, urgent: Boolean, roll: Double): Verdict {
    val soon = between(3500, 9000)
    if (urgent || Dev.noLeftOnRead) return Verdict(Pick.TAKE, if (urgent) between(2000, 4500) else soon)
    if (now < p.afkUntil && !Dev.awake) return Verdict(Pick.MISS, 0)
    // It takes more than one call to wake somebody, and they won't sound happy.
    if (Life.sleep(p, now) == Sleep.ASLEEP) return if (tries >= 2 && roll < .4) Verdict(Pick.TAKE, between(12_000, 22_000), WOKEN) else Verdict(Pick.MISS, 0)
    val busy = Life.busy(p, now); val here = now < p.onlineUntil
    val c = odds(p, now, tries)
    if (roll < c) return Verdict(Pick.TAKE, if (here) soon else between(6000, 17_000), if (busy.isNotEmpty()) "You're $busy and stepped out for a moment, so you can't stay long." else "")
    // Whoever has the phone in their hand taps it away. The others never hear it.
    if (here && roll < c + (1 - c) * .7) return Verdict(Pick.REFUSE, between(3500, 11_000), when {
        busy.isNotEmpty() -> "you're $busy and can't talk"
        p.tier < 1 -> "you barely know them and don't talk on the phone with people you barely know"
        Life.energy(p, now) < 35 -> "you're too tired to talk out loud"
        else -> listOf("there are people around you", "you hate talking on the phone without warning", "you're eating", "you're in the middle of something", "you look and sound like a mess right now").pick()
    })
    return Verdict(Pick.MISS, 0)
}

/** How likely they are to pick up when they are awake, from 0 to 1. */
fun odds(p: Person, now: Long, tries: Int): Double {
    var c = listOf(.15, .45, .7, .85)[p.tier]
    if (Life.busy(p, now).isNotEmpty()) c -= .35
    if (now < p.onlineUntil) c += .15
    if (Life.energy(p, now) < 35) c -= .15
    if (Life.mood(p, now) < 40) c -= .15
    if (p.attach == "clingy") c += .12
    if (tries > 0) c += .15
    return (c - p.role.closed * .2).coerceIn(.02, .98)
}

const val WOKEN = "The phone just woke you up in the middle of your night. You're confused, hoarse and not happy about it. You want to go back to sleep."

/** Whether a friend would rather call than text right now. Only somebody close, at a decent hour, and seldom. */
fun wantsToCall(p: Person, now: Long, hour: Int, lastCall: Long, roll: Double): Boolean =
    p.tier >= 2 && p.greeted && !p.muted && !p.blocked && hour in 10..21 && now - lastCall > 2 * DAY && Life.sleep(p, now) == Sleep.AWAKE && Life.busy(p, now).isEmpty() && now > p.afkUntil && p.role.closed < .6 && roll < .12 * Dev.boost

/** What calls need from the phone. */
interface Line {
    val foreground: Boolean
    /** Whether a friend's call could reach you at all right now. */
    val reachable: Boolean
    fun audio(): CallAudio
    /** Starts a call. [first] is what they are told when the line opens. */
    fun talk(p: Person, audio: CallAudio, system: String, first: String, leash: Leash, loud: Boolean): Talk
    /** "ring" and "ringback" go on until the next one or null. Anything else plays once. */
    fun tone(kind: String?)
    /** Keeps the app and its microphone running when you leave it. */
    fun hold(on: Boolean)
    /** Rings with the app closed, or stops that. */
    suspend fun knock(p: Person?)
}

/**
 * Calls with friends. [scope] is the same single thread the chats run on, so the two never trip over each other.
 * Nothing that was said is written down. What stays is an entry in the chat and what the friend remembers.
 */
class Calls(private val repo: Repo, private val engine: ChatEngine, private val line: Line, private val scope: CoroutineScope, private val cinema: Cinema) : Phone {
    private val _state = MutableStateFlow<Ongoing?>(null)
    val state: StateFlow<Ongoing?> = _state.asStateFlow()
    private var talk: Talk? = null
    private var audio: CallAudio? = null
    private var ringing: Job? = null
    private var watching: Job? = null
    private var after: Job? = null
    private var why = ""
    private val tried = ArrayList<Pair<String, Long>>()

    /** Tests set this to 0. */
    var pace = 1.0
    private fun now() = System.currentTimeMillis()
    private suspend fun pause(ms: Long) = delay((ms * pace).toLong())
    private fun set(change: (Ongoing) -> Ongoing) = _state.update { it?.let(change) }
    private val active get() = _state.value?.takeIf { it.on }

    override fun on(id: String) = active?.friend == id
    val busy get() = active != null

    // ---------- you call them ----------
    fun call(id: String): Job = scope.launch {
        if (active != null) { set { it.copy(small = false) }; return@launch }
        val p = repo.friend(id)?.takeIf { !it.blocked } ?: return@launch
        val now = now()
        tried.removeAll { now - it.second > 10 * MINUTE }
        val v = answers(p, now, tried.count { it.first == id }, engine.urgent(id), Random.nextDouble())
        tried += id to now
        begin(p, incoming = false)
        line.hold(true); line.tone("ringback")
        ringing = scope.launch {
            pause(when (v.pick) { Pick.MISS -> between(27_000, 33_000); else -> v.after })
            when (v.pick) {
                Pick.MISS -> finish(Media.MISSED, "No answer")
                Pick.REFUSE -> { why = v.why; finish(Media.DECLINED, "Declined", after = 900) }
                Pick.TAKE -> {
                    val woken = v.why == WOKEN
                    if (woken) repo.editPerson(id) { it.copy(wokenUntil = now() + 20 * MINUTE, gnUntil = 0) }
                    connect(p, "They called you and you just picked up. ${v.why}", PICKED_UP, if (woken) Leash(between(90_000, 180_000), "You want to go back to sleep.") else leash(p))
                }
            }
        }
    }

    // ---------- they call you ----------
    /** Called when a friend is about to text first. True when they call instead. */
    override suspend fun rings(p: Person): Boolean {
        val d = repo.device.value
        if (!d.talked || !repo.settings.calls || repo.me.status == "dnd" || !line.reachable || busy || !wantsToCall(p, now(), LocalTime.now().hour, d.lastCall, Random.nextDouble())) return false
        ring(p.id).join()
        // With the app closed everything has to be over before Android ends the work.
        if (!line.foreground) { state.first { it == null || it.stage != Stage.RINGING }; after?.join() }
        return true
    }

    fun ring(id: String): Job = scope.launch {
        if (active != null) return@launch
        val p = repo.friend(id)?.takeIf { !it.blocked } ?: return@launch
        why = engine.prompts.callReason(p, now())
        begin(p, incoming = true)
        bell(p)
        ringing = scope.launch { pause(between(20_000, 34_000)); finish(Media.MISSED, "") }
    }
    private suspend fun bell(p: Person) { if (line.foreground) { line.knock(null); line.tone("ring") } else { line.tone(null); line.knock(p) } }

    /** [id] is the call a notification was about, which may be long over. */
    fun answer(id: String = ""): Job = scope.launch {
        val c = active?.takeIf { it.incoming && it.stage == Stage.RINGING && (id.isEmpty() || it.id == id) } ?: return@launch
        val p = repo.friend(c.friend) ?: return@launch
        ringing?.cancel(); line.tone(null); line.knock(null)
        set { it.copy(stage = Stage.CONNECTING) }
        line.hold(true)
        connect(p, "You called them and they just picked up. Why you're calling: $why Get to it in your own time, not in the first second.", "(they just picked up your call. Say hey, the way you would)", leash(p))
    }

    // ---------- while it lasts ----------
    private fun begin(p: Person, incoming: Boolean) {
        ringing?.cancel(); watching?.cancel(); dark(); seen.clear()
        _state.value = Ongoing(newId(), p.id, incoming, loud = false)
    }

    private fun leash(p: Person): Leash {
        val now = now(); val b = Life.busy(p, now)
        val free = between(6.0, 14.0) + p.tier * 6 + Life.energy(p, now) / 10.0
        return when {
            b.isNotEmpty() -> Leash(between(2 * MINUTE, 4 * MINUTE), "You're $b and have to get back to it.")
            Life.sleep(p, now) == Sleep.SLEEPY -> Leash(between(4 * MINUTE, 9 * MINUTE), "You can barely keep your eyes open.")
            else -> Leash((free * MINUTE).toLong(), listOf("Someone is at the door.", "Your phone is at three percent.", "Food is ready.", "Someone in your place needs you.", "You have to get going.", "You've run out of things to say and want to do something else.").pick())
        }
    }

    private suspend fun connect(p: Person, how: String, first: String, leash: Leash) {
        val system = engine.prompts.system(p, now(), call = engine.prompts.onCall(p, now(), how))
        // They may have hung up in the meantime.
        if (active?.friend != p.id) return
        val a = line.audio(); audio = a
        // Discord starts on the speaker. The other two are held to the ear, like a phone.
        val loud = repo.settings.theme == "discord" && !a.headset
        set { it.copy(loud = loud) }
        val t = line.talk(p, a, system, first, leash, loud)
        val muted = _state.value?.muted == true
        t.muted = muted; talk = t
        t.start()
        watching = scope.launch {
            t.state.collect { s ->
                when (s.phase) {
                    CallPhase.CONNECTING -> {}
                    CallPhase.LIVE -> {
                        if (_state.value?.stage != Stage.LIVE) {
                            line.tone(null); line.tone("join")
                            set { it.copy(stage = Stage.LIVE, since = now()) }
                            // Asks again, so the notification counts the time from here.
                            line.hold(true)
                            engine.hush(p.id)
                            repo.editDevice { it.copy(talked = true, lastCall = now()) }
                        }
                        set { it.copy(mine = s.mine, theirs = s.theirs, weak = s.weak) }
                    }
                    CallPhase.ENDED -> if (_state.value?.stage == Stage.LIVE) { if (s.by == By.LINE) finish(Media.TALKED, s.note, broken = true) else finish(Media.TALKED, "") } else if (active != null) finish("", s.note, broken = true)
                }
            }
        }
    }

    // ---------- Discord: watching something together ----------
    private var reel = Reel()
    private val seen = ArrayList<String>()
    private val asked = HashSet<Int>()
    private var eyes: Job? = null

    /** Puts a video on for both of you. Returns what went wrong, or nothing. */
    suspend fun watch(id: String): String = withContext(scope.coroutineContext.minusKey(Job)) {
        val c = active?.takeIf { it.stage == Stage.LIVE && watchIn(repo.settings.theme) } ?: return@withContext "You can start a video once they've picked up."
        val clip = try { cinema.look(id) } catch (e: ApiError) { return@withContext e.message ?: "YouTube didn't answer. Try again." }
        clip ?: return@withContext "This video is private or can only be played on YouTube. Pick another one."
        if (active?.id != c.id) return@withContext ""
        dark()
        val f = Film(id, clip.title, clip.by)
        set { it.copy(film = f) }
        seen += clip.title
        talk?.let { if (!it.serious()) it.tell(startsFilm(f)) }
        look(id, 0)
        ""
    }

    /** Lets them see ahead a little. Whatever Gemini can't look at, they only know by its title. */
    private fun look(id: String, piece: Int) {
        if (!asked.add(piece)) return
        val before = eyes
        eyes = scope.launch {
            before?.join()
            val from = piece * PIECE
            suspend fun notes(plain: Boolean) = try { cinema.notes(id, from, from + PIECE, plain) } catch (_: ApiError) { null }
            val got = notes(false) ?: _state.value?.film?.takeIf { piece == 0 && it.length in 1..2 * PIECE }?.let { notes(true) }
            val f = _state.value?.film?.takeIf { it.id == id } ?: return@launch
            if (!got.isNullOrEmpty()) { reel.add(got); set { it.copy(film = it.film?.copy(eyes = Eyes.READY)) } }
            else if (f.eyes == Eyes.LOADING) { set { it.copy(film = it.film?.copy(eyes = Eyes.BLIND)) }; if (talk?.serious() == false) talk?.tell("(the video doesn't load for you, you only see its title and a black screen. Mention it once, casually, and never pretend to have seen anything in it)") }
        }
    }

    /** The player says how far it is, about twice a second. */
    fun seen(id: String, at: Int, length: Int, playing: Boolean, over: Boolean = false): Job = scope.launch {
        val f = active?.film?.takeIf { it.id == id } ?: return@launch
        if (f.at != at || f.length != length || f.playing != playing || f.over != over) set { it.copy(film = f.copy(at = at, length = length, playing = playing, over = over)) }
        val t = talk ?: return@launch
        t.calm = playing
        if (over && !f.over) { if (!t.serious()) t.tell("(the video is over. Say what you thought of it in a few words, if anything)"); return@launch }
        if (!playing) return@launch
        for (p in pieces(at, length)) look(id, p)
        val s = _state.value ?: return@launch; val free = !s.mine && !s.theirs && !s.weak && !t.serious()
        if (!free) reel.hush(now())
        reel.next(at, now(), free)?.let { t.tell(it) }
    }

    fun unwatch(): Job = scope.launch { if (_state.value?.film != null) { dark(); if (talk?.serious() == false) talk?.tell("(they turned the video off. You're just talking again)") } }
    private fun dark() { eyes?.cancel(); eyes = null; asked.clear(); reel = Reel(); talk?.calm = false; set { it.copy(film = null) } }

    /** What the person writes to somebody they are on the phone with is noticed there. */
    override fun tell(id: String, text: String) { if (on(id)) talk?.tell("(they just sent you this in the chat while you're talking: $text)") }

    fun mute() { val to = _state.value?.muted != true; set { it.copy(muted = to) }; talk?.muted = to }
    fun loud() { val to = _state.value?.loud != true; set { it.copy(loud = to) }; audio?.loud(to) }
    /** A call that rings for you stays in front, because it needs an answer. */
    fun small(on: Boolean) = set { it.copy(small = on && !(it.incoming && it.stage == Stage.RINGING)) }
    /** The app was opened or left. A call that runs doesn't care, one that rings changes how. */
    fun moved(): Job = scope.launch { active?.takeIf { it.incoming && it.stage == Stage.RINGING }?.let { c -> repo.friend(c.friend)?.let { bell(it) } } }

    /** Ends the call, says no to it, or puts the end of one away. */
    fun hangUp(id: String = ""): Job = scope.launch {
        val c = _state.value ?: return@launch
        if (id.isNotEmpty() && c.id != id) return@launch
        when {
            !c.on -> { watching?.cancel(); _state.value = null }
            c.stage == Stage.LIVE -> finish(Media.TALKED, "")
            c.stage == Stage.RINGING && c.incoming -> finish(Media.DECLINED, "", after = 0)
            c.incoming -> finish("", "", after = 0)
            else -> finish(Media.MISSED, "", after = 300)
        }
    }

    /** Puts the phone down before another account moves in. */
    suspend fun drop() = withContext(scope.coroutineContext.minusKey(Job)) {
        val jobs = listOfNotNull(ringing, watching, after)
        jobs.forEach { it.cancel() }; jobs.joinAll()
        dark(); talk?.hangUp(); talk = null; audio = null
        if (_state.value != null) { _state.value = null; line.tone(null); line.knock(null); line.hold(false) }
    }

    // ---------- when it is over ----------
    /** [kind] is what the chat says about it, or nothing when no call came about. */
    private fun finish(kind: String, note: String, broken: Boolean = false, after: Long = 1300) {
        val c = active ?: return
        dark(); val films = seen.toList(); seen.clear()
        val now = now(); val t = talk; talk = null; audio = null
        _state.value = c.copy(stage = Stage.ENDED, note = note, broken = broken, mine = false, theirs = false, weak = false, film = null, small = c.small && !broken)
        t?.hangUp()
        val said = t?.state?.value?.lines.orEmpty(); val seconds = if (c.since > 0) ((now - c.since) / 1000).toInt() else 0
        val reason = why
        // This may be running inside either of them, so they are stopped last.
        val old = listOfNotNull(ringing, watching)
        this.after = scope.launch {
            line.knock(null); line.tone(null); line.hold(false)
            if (c.stage != Stage.RINGING || !c.incoming) line.tone("hangup")
            val m = if (kind.isEmpty()) null else engine.logCall(c.friend, !c.incoming, kind, seconds, films.size)
            if (kind == Media.MISSED && c.incoming) repo.editDevice { it.copy(lastCall = now) }
            scope.launch { if (broken) delay(6000) else pause(after); if (_state.value?.id == c.id) _state.value = null }
            val p = repo.friend(c.friend) ?: return@launch
            when {
                m == null -> {}
                kind == Media.TALKED -> engine.talked(p.id, m.id, seconds, said, films)
                !c.incoming && kind == Media.MISSED -> engine.missed(p.id)
                !c.incoming -> { pause(between(3000, 25_000)); engine.about(p.id, "(app information: they just called you and you declined, because $reason. Send one very short text about it, in your own way.)") }
                kind == Media.DECLINED -> if (chance(if (p.attach == "chill") .3 else .65)) { pause(between(4000, 30_000)); engine.about(p.id, "(app information: you just called them and they declined. What you wanted: $reason One very short text, or just say it here.)") }
                chance(.6) -> { pause(between(5000, 40_000)); engine.about(p.id, "(app information: you just called them and nobody picked up. What you wanted: $reason One very short text about it.)") }
            }
        }
        old.forEach { it.cancel() }
    }
}
