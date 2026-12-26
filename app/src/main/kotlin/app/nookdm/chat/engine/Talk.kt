package app.nookdm.chat.engine

import app.nookdm.chat.audio.CallAudio
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Person
import app.nookdm.chat.net.Hosts
import app.nookdm.chat.net.LiveEvent
import app.nookdm.chat.net.LiveSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.math.absoluteValue
import kotlin.math.sqrt

enum class CallPhase { CONNECTING, LIVE, ENDED }

/** One line of what was said, for checking that both directions work. */
data class Said(val mine: Boolean, val text: String)

/** Who ended a call. [LINE] is a connection that broke or never came about. */
enum class By { ME, THEM, LINE }

data class CallState(
    val phase: CallPhase = CallPhase.CONNECTING, val model: String = "", val voice: String = "", val note: String = "", val by: By? = null,
    /** Everything said so far, in memory only. */
    val lines: List<Said> = emptyList(), val received: Long = 0, val sent: Long = 0,
    /** Who is talking right now. */
    val mine: Boolean = false, val theirs: Boolean = false,
    /** The connection broke and is being made again. */
    val weak: Boolean = false,
)

/** A voice always belongs to the same friend. */
fun voiceFor(p: Person): String {
    val he = listOf("Puck", "Charon", "Fenrir", "Orus"); val she = listOf("Kore", "Aoede", "Leda", "Zephyr")
    val from = if (p.pronouns.startsWith("he")) he else if (p.pronouns.startsWith("she")) she else he + she
    return from[p.id.hashCode().absoluteValue % from.size]
}

/** How a voice note should sound, for the model that reads it out. */
fun voiceStyle(p: Person, ts: Long): String {
    val m = Life.mood(p, ts); val e = Life.energy(p, ts)
    val feel = if (m < 35) "annoyed and flat" else if (m < 50) "a bit off" else if (m > 78) "in a good mood, close to laughing" else "relaxed"
    val pace = if (Life.sleep(p, ts) == Sleep.SLEEPY || e < 35) "tired, low and slow, a little mumbled" else if (e > 75) "quick and awake" else "unhurried"
    return "A real person recording a casual voice message for a friend on their phone, not an announcer. $feel, $pace. An everyday accent from ${p.country}. Natural pauses and filler words."
}

const val ON_A_CALL = """RIGHT NOW THIS IS A VOICE CALL, NOT TEXT
You're talking out loud. Everything above about who you are and how you act still holds, but the rules about typing, tags and message length don't.
Talk like a real person on the phone who is a bit tired, busy or bored: short turns, pauses, "uh", "wait what", half sentences, trailing off, laughing when something is funny. Let them talk. Never read out punctuation, tags, emoji or "|||". Text in (parentheses) is something you notice, never something they said, so don't answer it out loud.
Don't offer help, don't interview them and don't keep the call going for its own sake. When you're done or they say bye, say bye the way you would and use hang_up. Never say that you're going to use it. If they are in danger or talk about hurting themselves, stay on the line, be warm and clear, and get them to someone who can help right now."""

/** How long somebody stays on the phone, and what makes them go. */
class Leash(val ms: Long, val why: String)

const val PICKED_UP = "(you just picked up the call, say hi the way you would)"

/**
 * One voice call with a friend. What was said stays in memory. Whoever starts it decides what is kept.
 * [scope] runs the small waits, never the sound itself.
 */
class Talk(
    private val client: OkHttpClient, private val hosts: Hosts, private val key: String, private val audio: CallAudio,
    private val voice: String, private val system: String, private val scope: CoroutineScope,
    private val first: String = PICKED_UP, private val leash: Leash? = null, private val loud: Boolean = true,
) {
    private val _state = MutableStateFlow(CallState(voice = voice))
    val state: StateFlow<CallState> = _state.asStateFlow()
    private var socket: LiveSocket? = null
    /** Counts connections, so nothing an old one still says is heard. */
    private var line = 0
    private var trying = 0
    private var plain = false
    private var audioOn = false
    private var handle = ""
    private var again = 0
    private var leaving = false
    private var since = 0L
    @Volatile private var quietSince = 0L
    @Volatile private var loudAt = 0L
    private var pokes = 0
    private var reminders = 0
    @Volatile var muted = false
    /** A video is on. Nobody minds silence then, and what comes out of the speaker shouldn't count as talking. */
    @Volatile var calm = false
    @Volatile private var worn = false
    private var wornAt = 0L

    private fun now() = System.currentTimeMillis()
    private val over get() = _state.value.phase == CallPhase.ENDED

    @Synchronized
    fun start() {
        if (key.isBlank()) return end("Add your Gemini API key first.", By.LINE)
        dial()
    }

    private fun dial() {
        val model = LiveSocket.MODELS[trying]
        _state.update { it.copy(model = model) }
        val mine = ++line
        socket?.close()
        socket = LiveSocket(client, hosts, key, model, voice, system, handle, plain) { e -> hear(mine, e) }
    }

    @Synchronized
    private fun hear(from: Int, e: LiveEvent) {
        if (from != line || over) return
        when (e) {
            LiveEvent.Ready -> {
                if (audioOn) { quietSince = now(); _state.update { it.copy(weak = false) }; return }
                if (!audio.start(loud) { pcm -> mic(pcm) }) return end("Nook couldn't open the microphone.", By.LINE)
                audioOn = true; since = now(); quietSince = since
                _state.update { it.copy(phase = CallPhase.LIVE) }
                socket?.prompt(first)
                scope.launch { while (tend()) delay(150) }
            }
            is LiveEvent.Sound -> { audio.play(e.pcm); _state.update { it.copy(received = it.received + e.pcm.size) } }
            LiveEvent.Interrupted -> audio.flush()
            is LiveEvent.Heard -> { quietSince = now(); pokes = 0; add(true, e.text) }
            is LiveEvent.Said -> add(false, e.text)
            is LiveEvent.Handle -> handle = e.id
            LiveEvent.Goodbye -> leave()
            // The new connection is made in the next pause, so no word is lost.
            LiveEvent.Moving -> if (handle.isNotEmpty() && !leaving) scope.launch { var t = 0; while (t < 5000 && audio.left() > 0) { delay(100); t += 100 }; move(from) }
            is LiveEvent.Ended -> when {
                leaving -> end("", By.THEM)
                _state.value.phase == CallPhase.CONNECTING -> when {
                    // A key that can't use the first model may still be able to use the next one.
                    trying < LiveSocket.MODELS.lastIndex -> { trying++; dial() }
                    // Neither took the setup, so both get another chance with the short one.
                    e.code == 1007 && !plain -> { plain = true; trying = 0; dial() }
                    else -> end(why(e), By.LINE)
                }
                handle.isNotEmpty() && again < 4 -> { _state.update { it.copy(weak = true) }; val wait = 400L shl again; again++; scope.launch { delay(wait); move(from) } }
                else -> end(why(e), By.LINE)
            }
        }
    }

    @Synchronized private fun move(from: Int) { if (from == line && !over && !leaving) dial() }

    /** Runs on the microphone's own thread. */
    private fun mic(pcm: ByteArray) {
        val loud = if (muted) 0.0 else volume(pcm)
        if (loud > if (calm && !worn) 1500 else 700) loudAt = now()
        // Android takes most of the video out of the microphone. This keeps the rest from interrupting them.
        if (muted || calm && !worn && now() - loudAt > 700) pcm.fill(0)
        socket?.send(pcm)
        _state.update { it.copy(sent = it.sent + pcm.size) }
    }
    private fun volume(pcm: ByteArray): Double { var sum = 0.0; val n = pcm.size / 2; for (i in 0 until n) { val v = (pcm[2 * i].toInt() and 0xFF) or (pcm[2 * i + 1].toInt() shl 8); sum += v.toDouble() * v }; return if (n == 0) .0 else sqrt(sum / n) }

    /** Looks after a running call: who is talking, silence, and when they have to go. */
    @Synchronized
    private fun tend(): Boolean {
        if (over) return false
        val t = now(); val theirs = audio.left() > 0
        if (theirs || calm) quietSince = t
        if (t - wornAt > 3000) { wornAt = t; worn = audio.headset }
        _state.update { it.copy(theirs = theirs, mine = !muted && t - loudAt < 350) }
        // A real phone call always wins.
        if (audio.taken()) { end("", By.ME); return false }
        if (t - since > MINUTE) again = 0
        if (leaving || _state.value.weak) return true
        if (t - quietSince > 14_000) {
            quietSince = t
            when (pokes++) {
                0 -> socket?.prompt("(it has gone quiet on the line. If you two already said bye, hang up now. Otherwise say something small, or ask if they're still there)")
                1 -> socket?.prompt("(still nothing. Say hello once more)")
                2 -> socket?.prompt("(nobody answers. Say you're hanging up, in your own way, and hang up)")
                else -> { end("", By.THEM); return false }
            }
        } else if (leash != null && reminders < 2 && t - since > leash.ms * (if (calm) 3 else 1) + reminders * 100_000L && !serious()) {
            reminders++
            socket?.prompt(if (reminders == 1) "(${leash.why} Bring it up soon, say bye in your own way and hang up. Don't rush it)" else "(you really have to go now. Say bye and hang up)")
        }
        return true
    }
    /** Nobody hangs up on someone who is in trouble. */
    fun serious() = _state.value.lines.any { it.mine && HEAVY.containsMatchIn(it.text) }

    /** They said bye. Their last words still play before the line goes dead. */
    private fun leave() {
        if (leaving) return
        leaving = true
        scope.launch { delay(900); var t = 0; while (t < 20_000 && audio.left() > 0) { delay(100); t += 100 }; delay(500); bye() }
    }
    @Synchronized private fun bye() { if (!over) end("", By.THEM) }

    /** Something they notice without hearing it, for example a text you send during the call. */
    @Synchronized fun tell(text: String) { if (!over && !leaving) { quietSince = now(); socket?.prompt(text) } }

    private fun why(e: LiveEvent.Ended) = when {
        e.code == 0 -> "The connection dropped. Check your internet and try again."
        e.code == 429 || listOf("quota", "exhausted").any { it in e.reason.lowercase() } -> "You've hit a free limit. Try again later."
        e.code == 401 || e.code == 403 || "api key" in e.reason.lowercase() -> "Google refused the API key for calls."
        _state.value.phase == CallPhase.LIVE && e.code == 1000 -> "The call ended."
        else -> "The call ended (${e.code}). ${e.reason.replace(key, "")}".trim()
    }

    /** Words arrive in pieces, so they join the line of whoever is talking. */
    private fun add(mine: Boolean, text: String) = _state.update { s ->
        val last = s.lines.lastOrNull()
        val lines = if (last != null && last.mine == mine) s.lines.dropLast(1) + last.copy(text = last.text + text) else s.lines + Said(mine, text)
        s.copy(lines = lines.takeLast(400))
    }

    private fun end(note: String, by: By) {
        _state.update { it.copy(phase = CallPhase.ENDED, note = note, by = by, mine = false, theirs = false, weak = false) }
        socket?.close(); socket = null
        if (audioOn) { audioOn = false; audio.stop() }
    }

    @Synchronized
    fun hangUp() { if (!over) end("You hung up.", By.ME) }
}
