package app.nookdm.chat.engine

import app.nookdm.chat.net.ApiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One request to Gemini, as Developer Mode shows it. API keys travel in a header and are never part of this. */
data class Call(val at: Long, val model: String, val status: Int, val ms: Long, val promptTokens: Int, val thoughtTokens: Int, val replyTokens: Int, val prompt: String, val reply: String)

data class DevState(
    val on: Boolean = false,
    /** Replies come this many times faster. 0 is at once. */
    val speed: Int = 1,
    val noTyping: Boolean = false,
    val noLeftOnRead: Boolean = false,
    val awake: Boolean = false,
    /** Friends text first this many times as often. */
    val boost: Int = 1,
    val mood: Map<String, Double> = emptyMap(),
    val energy: Map<String, Int> = emptyMap(),
    val scenes: Map<String, Set<Scene>> = emptyMap(),
    val calls: List<Call> = emptyList(),
)

/**
 * Developer Mode. It lives in memory only and is never written anywhere, so closing the app ends it. Everything asks
 * here instead of being told, which means that turning it off puts all rules back at once.
 */
object Dev {
    private val _state = MutableStateFlow(DevState())
    val state: StateFlow<DevState> = _state.asStateFlow()
    private val now get() = _state.value

    fun edit(change: (DevState) -> DevState) = _state.update { if (it.on) change(it) else it }
    fun unlock() { _state.value = DevState(on = true) }
    fun reset() { _state.value = DevState() }

    val on get() = now.on
    /** What every wait is multiplied by. */
    val pace: Double get() = now.speed.let { if (it <= 0) 0.0 else 1.0 / it }
    val noTyping get() = now.noTyping || now.speed == 0
    val noLeftOnRead get() = now.noLeftOnRead
    val awake get() = now.awake
    val boost: Int get() = now.boost.coerceAtLeast(1)
    fun mood(id: String): Double? = now.mood[id]
    fun energy(id: String): Int? = now.energy[id]
    fun scene(id: String, s: Scene) = now.scenes[id]?.contains(s) == true
    fun toggle(id: String, s: Scene) = edit { d -> val l = d.scenes[id].orEmpty(); d.copy(scenes = d.scenes + (id to if (s in l) l - s else l + s)) }

    /** Requests are only kept while Developer Mode is on. */
    fun log(call: () -> Call) { if (now.on) { val c = call(); _state.update { it.copy(calls = (listOf(c) + it.calls).take(12)) } } }
}

/** What Developer Mode can make a friend do right now. */
enum class Force(val label: String, /** The only theme that has it, or nothing. */ val theme: String = "") { TEXT("Text me first"), CALL("Call me"), WRONG_CHAT("Wrong chat"), BATTERY("2% battery"), VOICE("Voice note"), SONG("Now playing card"), LINK("Link card"), EDIT("Typo and edit"), GOSSIP("Gossip about a mutual friend"), POLL("Make a poll"), NVM("Type, then nvm"), CALLBACK("Bring up something old"), WRONG_MEMORY("Remember it wrong"), HABIT("Tease a habit of mine"), SIDE("Side DM about a group"), STORY("Post a story"), LOOK("New picture and bio"), BURST("Super reaction", "discord"), ONCE("View-once photo", "signal"), EFFECT("Message with an effect", "telegram"), DICE("Throw a die or dart", "telegram"), PRESENT("Send me a gift", "telegram"), ROUND("Video message", "telegram") }
