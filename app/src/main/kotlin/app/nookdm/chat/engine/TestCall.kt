package app.nookdm.chat.engine

import app.nookdm.chat.audio.CallAudio
import app.nookdm.chat.data.Person
import app.nookdm.chat.net.Hosts
import app.nookdm.chat.net.LiveEvent
import app.nookdm.chat.net.LiveSocket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import kotlin.math.absoluteValue

enum class CallPhase { CONNECTING, LIVE, ENDED }

/** One line of what was said, for checking that both directions work. */
data class Said(val mine: Boolean, val text: String)

data class CallState(val phase: CallPhase = CallPhase.CONNECTING, val model: String = "", val voice: String = "", val note: String = "", val lines: List<Said> = emptyList(), val received: Long = 0, val sent: Long = 0)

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
You picked up and you're talking out loud. Everything above about who you are and how you act still holds, but the rules about typing don't.
Talk like a tired or busy or bored real person on the phone: short turns, pauses, "uh", "wait what", trailing off. Never read out punctuation, tags, emoji or "|||". Don't offer help and don't keep the call going for its own sake."""

/**
 * Developer Mode's way of finding out whether talking works with this key, before real calls are built on it.
 * Nothing about it is saved.
 */
class TestCall(
    private val client: OkHttpClient, private val hosts: Hosts, private val key: String, private val audio: CallAudio,
    private val voice: String, private val system: String,
) {
    private val _state = MutableStateFlow(CallState(voice = voice))
    val state: StateFlow<CallState> = _state.asStateFlow()
    private var socket: LiveSocket? = null
    private var trying = 0
    private var audioOn = false

    @Synchronized
    fun start() {
        if (key.isBlank()) return end("Add your Gemini API key first.")
        dial()
    }

    private fun dial() {
        val model = LiveSocket.MODELS[trying]
        _state.update { it.copy(model = model) }
        val mine = trying
        socket = LiveSocket(client, hosts, key, model, voice, system) { e -> hear(mine, e) }
    }

    @Synchronized
    private fun hear(from: Int, e: LiveEvent) {
        if (from != trying || _state.value.phase == CallPhase.ENDED) return
        when (e) {
            LiveEvent.Ready -> {
                if (!audio.start { pcm -> socket?.send(pcm); _state.update { it.copy(sent = it.sent + pcm.size) } }) return end("Nook couldn't open the microphone.")
                audioOn = true
                _state.update { it.copy(phase = CallPhase.LIVE) }
                socket?.prompt("(you just picked up the call, say hi the way you would)")
            }
            is LiveEvent.Sound -> { audio.play(e.pcm); _state.update { it.copy(received = it.received + e.pcm.size) } }
            LiveEvent.Interrupted -> audio.flush()
            is LiveEvent.Heard -> line(true, e.text)
            is LiveEvent.Said -> line(false, e.text)
            is LiveEvent.Ended -> {
                // A key that can't use the first model may still be able to use the next one.
                if (_state.value.phase == CallPhase.CONNECTING && trying < LiveSocket.MODELS.lastIndex) { trying++; dial() }
                else end(why(e))
            }
        }
    }

    private fun why(e: LiveEvent.Ended) = when {
        e.code == 0 -> "The connection dropped. Check your internet and try again."
        e.code == 429 || listOf("quota", "exhausted").any { it in e.reason.lowercase() } -> "You've hit a free limit. Try again later."
        e.code == 401 || e.code == 403 || "api key" in e.reason.lowercase() -> "Google refused the API key for calls."
        _state.value.phase == CallPhase.LIVE && e.code == 1000 -> "The call ended."
        else -> "The call ended (${e.code}). ${e.reason.replace(key, "")}".trim()
    }

    /** Words arrive in pieces, so they join the line of whoever is talking. */
    private fun line(mine: Boolean, text: String) = _state.update { s ->
        val last = s.lines.lastOrNull()
        val lines = if (last != null && last.mine == mine) s.lines.dropLast(1) + last.copy(text = last.text + text) else s.lines + Said(mine, text)
        s.copy(lines = lines.takeLast(12))
    }

    private fun end(note: String) {
        _state.update { it.copy(phase = CallPhase.ENDED, note = note) }
        socket?.close(); socket = null
        if (audioOn) { audioOn = false; audio.stop() }
    }

    @Synchronized
    fun hangUp() { if (_state.value.phase != CallPhase.ENDED) end("You hung up.") }
}
