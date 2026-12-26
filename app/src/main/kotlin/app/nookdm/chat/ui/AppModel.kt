package app.nookdm.chat.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import app.nookdm.chat.Graph
import app.nookdm.chat.data.ApiKeys
import app.nookdm.chat.data.AccountInfo
import app.nookdm.chat.data.AuthState
import app.nookdm.chat.data.Device
import app.nookdm.chat.engine.Dev
import kotlinx.coroutines.flow.distinctUntilChanged
import app.nookdm.chat.data.Chat
import app.nookdm.chat.data.Group
import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.Link
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Prefs
import app.nookdm.chat.data.Relation
import app.nookdm.chat.data.Reply
import app.nookdm.chat.data.SYS
import app.nookdm.chat.data.Settings
import app.nookdm.chat.data.Story
import app.nookdm.chat.data.Wearer
import app.nookdm.chat.data.newId
import app.nookdm.chat.engine.Case
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.Item
import app.nookdm.chat.engine.Life
import app.nookdm.chat.engine.onceIn
import app.nookdm.chat.engine.Live
import app.nookdm.chat.engine.Presence
import app.nookdm.chat.engine.STATUS_NAME
import app.nookdm.chat.engine.STORY_THEMES
import app.nookdm.chat.engine.previewOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// ---------- places you can go ----------
@Serializable data object MainRoute
@Serializable data class ChatRoute(val id: String, val message: String = "")
@Serializable data class ProfileRoute(val id: String)
@Serializable data class DossierRoute(val id: String)
@Serializable data class PageRoute(val page: String)
@Serializable data object AddFriendRoute

/** Everything the screens need to know, taken at one moment. */
@Immutable
data class Snap(
    val people: Map<String, Person> = emptyMap(), val groups: Map<String, Group> = emptyMap(), val links: Set<Link> = emptySet(), val lasts: Map<String, Message> = emptyMap(),
    val live: Map<String, Live> = emptyMap(), val prefs: Prefs = Prefs(), val keys: ApiKeys = ApiKeys(), val owned: Set<String> = emptySet(), val loaded: Boolean = false, val now: Long = System.currentTimeMillis(),
    val device: Device = Device(), val auth: AuthState = AuthState.Loading, val accounts: List<AccountInfo> = emptyList(), val dev: Boolean = false, val stories: List<Story> = emptyList(),
) {
    val me get() = prefs.me
    val settings: Settings get() = prefs.settings
    val friends: List<Person> by lazy { people.values.filter { it.relation == Relation.FRIEND } }
    val requests: List<Person> by lazy { people.values.filter { it.relation == Relation.INCOMING && it.requestAt <= now }.sortedByDescending { it.requestAt } }
    val outgoing: List<Person> by lazy { people.values.filter { it.relation == Relation.OUTGOING }.sortedByDescending { it.requestAt } }
    /** Newest first, like every chat app. */
    val chats: List<Chat> by lazy { (friends + groups.values).sortedByDescending { lasts[it.id]?.ts ?: it.since } }
    val unread: Int by lazy { chats.count { it.unread > 0 && !it.muted } }
    /** What is up right now, by who posted it, oldest first. Empty in a theme without stories. */
    private val up: Map<String, List<Story>> by lazy { if (settings.theme !in STORY_THEMES) emptyMap() else stories.filter { now - it.ts < Story.LIFE }.groupBy { it.author } }
    fun storiesOf(id: String): List<Story> = up[id].orEmpty()
    /** 0 when somebody has no story, 1 when there is something new in it, 2 when you have seen it all. */
    fun ring(id: String): Int = storiesOf(id).let { l -> if (l.isEmpty()) 0 else if (l.any { !it.seen }) 1 else 2 }
    /** Friends with a story, whoever has something new first. */
    val storytellers: List<Person> by lazy { friends.filter { !it.blocked && ring(it.id) > 0 }.sortedWith(compareBy({ ring(it.id) }, { -storiesOf(it.id).last().ts })) }
    fun friend(id: String) = people[id]?.takeIf { it.relation == Relation.FRIEND }
    fun chat(id: String): Chat? = friend(id) ?: groups[id]
    fun members(g: Group) = g.members.mapNotNull { friend(it) }
    fun mutuals(p: Person): List<Person> = if (p.relation != Relation.FRIEND) p.knows.mapNotNull { friend(it) } else links.mapNotNull { l -> if (l.a == p.id) friend(l.b) else if (l.b == p.id) friend(l.a) else null }
    fun presence(p: Person): Presence = Life.presence(p, now)
    fun wearer(id: String): Wearer? = if (id == ME) me else people[id]
    fun name(id: String): String = if (id == ME) me.name else people[id]?.shown ?: "Former friend"
    /** Everyone whose dots are showing, in the order they started. */
    fun typers(id: String): List<String> = if (settings.typing) live[id]?.typing.orEmpty() else emptyList()
    fun typingLine(c: Chat): String { val t = typers(c.id); return when { t.isEmpty() -> ""; c is Person -> "typing..."; t.size == 1 -> "${name(t[0])} is typing..."; t.size == 2 -> "${name(t[0])} and ${name(t[1])} are typing..."; else -> "Several people are typing..." } }
    fun line(p: Person): String = presence(p).let { it.line(now).ifEmpty { STATUS_NAME[it.status] ?: "" } }
    fun geminiState(): String = if (keys.gemini.isBlank()) "Not set" else if (prefs.models.isEmpty()) "Saved" else "Working"
}

class AppModel(val graph: Graph) : ViewModel() {
    private val clock: Flow<Long> = flow { while (true) { emit(System.currentTimeMillis()); delay(10_000) } }
    val snap: StateFlow<Snap> = graph.repo.run {
        combine(listOf(people, groups, links, lasts, graph.engine.live, prefs, keys, owned, loaded, clock, device, graph.auth.state, graph.auth.accounts, Dev.state.map { it.on }.distinctUntilChanged(), stories)) { a ->
            @Suppress("UNCHECKED_CAST")
            Snap(a[0] as Map<String, Person>, a[1] as Map<String, Group>, a[2] as Set<Link>, a[3] as Map<String, Message>, a[4] as Map<String, Live>, a[5] as Prefs, a[6] as ApiKeys, a[7] as Set<String>, a[8] as Boolean, a[9] as Long, a[10] as Device, a[11] as AuthState, a[12] as List<AccountInfo>, a[13] as Boolean, a[14] as List<Story>)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Snap(people.value, groups.value, links.value, lasts.value, graph.engine.live.value, prefs.value, keys.value, owned.value, loaded.value, device = device.value, auth = graph.auth.state.value, accounts = graph.auth.accounts.value, stories = stories.value))
    }
    fun run(block: suspend CoroutineScope.() -> Unit) { graph.scope.launch(block = block) }
}

/** Sheets, dialogs and menus. They stack, and Back closes the top one. */
sealed interface Sheet {
    data class MessageMenu(val message: Message, val onReply: () -> Unit) : Sheet
    data class MoreEmoji(val message: String, val burst: Boolean = false) : Sheet
    data class Timer(val chat: String) : Sheet
    data class Presents(val friend: String) : Sheet
    data class Once(val message: Message) : Sheet
    data class Pins(val chat: String) : Sheet
    data class GroupEdit(val id: String) : Sheet
    data class GroupInfo(val id: String) : Sheet
    data object EditMe : Sheet
    data class Nick(val id: String) : Sheet
    data class Profile(val id: String) : Sheet
    data class Inspect(val item: Item) : Sheet
    data class Spin(val case: Case) : Sheet
    data class Gift(val item: Item) : Sheet
    data class Link(val title: String, val onDone: (String) -> Unit) : Sheet
    data class Picture(val url: String) : Sheet
    data class Ask(val title: String, val text: String, val yes: String, val danger: Boolean = false, val onYes: () -> Unit) : Sheet
    data class Menu(val title: String, val options: List<Option>) : Sheet
    data class Recap(val year: Int) : Sheet
    data object WhatsNew : Sheet
    data object Accounts : Sheet
    data object NewPassword : Sheet
    data object DeleteAccount : Sheet
    data class DevCall(val call: app.nookdm.chat.engine.Call) : Sheet
    data class TestCall(val id: String) : Sheet
    data class NewPoll(val onDone: (Media) -> Unit) : Sheet
    data class Votes(val message: String) : Sheet
    data object NewStory : Sheet
    /** Everything [who] has up, or just the story [only]. */
    data class StoryView(val who: String, val only: String = "") : Sheet
}

class Option(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val count: Int = 0, val danger: Boolean = false, val go: () -> Unit)

/** Where the app is and how to get somewhere else. Screens call this and never touch the controller. */
@Stable
class Ui(val model: AppModel, private val nav: NavHostController, val scope: CoroutineScope, private val fullProfile: () -> Boolean) {
    val graph get() = model.graph
    var tab by mutableStateOf(HOME)
    var filter by mutableStateOf("all")
    var requestTab by mutableStateOf("in")
    var storeTab by mutableStateOf(Catalog.DECO)
    var query by mutableStateOf("")
    /** The friend a gift is for, when you came to the store from their profile. */
    var giftFor by mutableStateOf("")
    /** The list under the title bar is scrolled, which tints the bar in some themes. */
    var lifted by mutableStateOf(false)
    var searching by mutableStateOf(false)
    /** Runs something once the microphone is allowed. Set by [MicGate]. */
    var withMic: (() -> Unit) -> Unit = {}
    val sheets = mutableStateListOf<Sheet>()
    /** Emoji that are in the air right now. */
    val flights = mutableStateListOf<Flight>()
    private val played = HashSet<String>()
    /** True the first time something asks, so nothing plays twice while the app is open. */
    fun first(what: String) = played.add(what)
    fun fly(emoji: String, at: androidx.compose.ui.geometry.Offset? = null) { if (graph.repo.settings.motion && emoji.isNotEmpty() && flights.size < 3) flights += Flight(emoji, at) }
    /** Scrolls the open chat to a message. */
    var jumpTo: ((String) -> Unit)? = null
    var toast by mutableStateOf("")
        private set
    private var toastJob: Job? = null

    fun say(text: String) { toastJob?.cancel(); toast = text; toastJob = scope.launch { delay(2800); toast = "" } }
    fun show(s: Sheet) { sheets += s }
    fun close(s: Sheet) { sheets -= s }
    fun closeAll() = sheets.clear()
    fun back() { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    fun home() { closeAll(); nav.popBackStack(MainRoute, false) }
    fun go(where: String) { home(); tab = where; if (where == FRIENDS) requestTab = "in" }
    fun open(chat: String, message: String = "") { closeAll(); nav.navigate(ChatRoute(chat, message)) { popUpTo(MainRoute) } }
    fun page(id: String) { closeAll(); nav.navigate(PageRoute(id)) { launchSingleTop = true } }
    fun addFriend() { closeAll(); nav.navigate(AddFriendRoute) { launchSingleTop = true } }
    fun dossier(id: String) { closeAll(); nav.navigate(DossierRoute(id)) }
    fun profile(id: String) {
        if (id != ME && graph.repo.person(id) == null) return
        if (fullProfile()) { closeAll(); nav.navigate(ProfileRoute(id)) { launchSingleTop = true } } else { sheets.removeAll { it is Sheet.Profile }; show(Sheet.Profile(id)) }
    }
    fun story(who: String) = show(Sheet.StoryView(who))
    /** Opens the story an answer is about, if it is still up. */
    fun storyRef(ref: String) {
        val s = graph.repo.stories.value.find { it.id == ref.removePrefix(Story.REF) && System.currentTimeMillis() - it.ts < Story.LIFE }
        if (s == null || graph.repo.settings.theme !in STORY_THEMES) say("That story isn't up any more") else show(Sheet.StoryView(s.author, s.id))
    }
    fun sound(kind: String) = graph.sound(kind)
    /** The smallest vibration there is, for crossing a line or sending. */
    fun tick() = buzz(6)
    fun buzz(ms: Long = 10) { if (graph.repo.settings.vibration) graph.sounds.buzz(ms) }

    fun groupMenu() = if (graph.repo.friends.size < 2) say("Groups need at least two friends") else show(Sheet.GroupEdit(""))
    fun newMenu() = show(Sheet.Menu("", listOf(Option(Ic.useradd, "Add friend") { addFriend() }, Option(Ic.users, "New group") { closeAll(); groupMenu() })))
    fun readAll() { for (c in graph.repo.chats()) if (c.unread > 0) graph.engine.read(c.id) }

    companion object { const val HOME = "home"; const val FRIENDS = "req"; const val STORE = "store"; const val YOU = "you"; const val STORIES = "stories"; const val CALLS = "calls" }
}

val LocalUi = staticCompositionLocalOf<Ui> { error("No Ui") }
val LocalSnap = compositionLocalOf { Snap() }
val ui: Ui @Composable get() = LocalUi.current
val snap: Snap @Composable get() = LocalSnap.current

/** One open conversation: what is loaded, what you're typing, and what you searched for. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatModel(private val graph: Graph, val id: String) : ViewModel() {
    private val repo = graph.repo
    private val limit = MutableStateFlow(80)
    val total: StateFlow<Int> = repo.db.messages().count(id).stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    /** Newest first. Null until the first read is done. */
    val messages: StateFlow<List<Message>?> = limit.flatMapLatest { repo.db.messages().page(id, it) }.map { it as List<Message>? }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val pinned: StateFlow<List<Message>> = repo.db.messages().pinned(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The first message that came in while you were away. */
    var newest by mutableStateOf(""); private set
    /** How many there were, and when the first one came. */
    var missed by mutableStateOf(0); private set
    var missedAt by mutableStateOf(0L); private set
    var draft by mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(""))
    var reply by mutableStateOf<Reply?>(null)
    var attached by mutableStateOf<Media?>(null)
    /** The photo that is attached can be looked at one time only. */
    var once by mutableStateOf(false)
    /** The effect the next message comes with. */
    var effect by mutableStateOf("")
    var picker by mutableStateOf("")
    var finding by mutableStateOf(false); private set
    var hits by mutableStateOf<List<Message>>(emptyList()); private set
    var hit by mutableStateOf(0); private set
    /** A message to scroll to. The screen clears it once it is there. */
    var target by mutableStateOf("")
    private var search: Job? = null

    init {
        val unread = repo.chat(id)?.unread ?: 0
        if (unread > 0) viewModelScope.launch { mark(repo.db.messages().recent(id, unread)) }
    }

    private fun mark(list: List<Message>) { val new = list.filter { !it.mine && it.sender != SYS }; val first = new.lastOrNull() ?: return; newest = first.id; missed = new.size; missedAt = first.ts }
    /** Nook was in the background with this chat open. Whatever came in since [ts] is new. */
    fun cameBack(ts: Long) = viewModelScope.launch { mark(repo.db.messages().recent(id, 60).filter { it.ts > ts }) }
    fun caughtUp() { newest = ""; missed = 0 }

    fun older() { if ((messages.value?.size ?: 0) >= limit.value) limit.value += 80 }

    fun jump(message: String) = viewModelScope.launch {
        val m = repo.db.messages().get(message) ?: return@launch
        val need = repo.db.messages().countFrom(id, m.ts) + 20
        if (need > limit.value) limit.value = need
        target = message
    }

    fun send(media: Media? = null, text: String? = null) {
        val t = (text ?: if (media == null) draft.text else "").trim()
        val with = media ?: if (text == null) attached?.let { if (once && onceIn(repo.settings.theme) && it.type == Media.IMAGE) it.copy(once = Media.SEALED) else it } else null
        if (t.isEmpty() && with == null) return
        graph.engine.send(id, t, with, reply, if (media == null && text == null) effect else "")
        reply = null
        caughtUp()
        if (media == null && text == null) { draft = androidx.compose.ui.text.input.TextFieldValue(""); attached = null; once = false; effect = "" }
    }

    fun insert(emoji: String) {
        val s = draft.selection
        draft = draft.copy(draft.text.replaceRange(s.min, s.max, emoji), androidx.compose.ui.text.TextRange(s.min + emoji.length))
    }

    fun answer(m: Message) { reply = Reply(m.id, m.sender, previewOf(m).take(160)) }

    fun attach(uri: Uri, fail: (String) -> Unit) = viewModelScope.launch {
        try { val s = graph.files.import(uri, 1024, false); attached = Media(Media.IMAGE, s.url, w = s.w, h = s.h) } catch (e: Exception) { fail("This phone can't open that picture") }
    }

    fun find(on: Boolean) { finding = on; hits = emptyList(); hit = 0; search?.cancel() }
    fun find(q: String) {
        search?.cancel()
        search = viewModelScope.launch {
            delay(180)
            hits = if (q.isBlank()) emptyList() else repo.db.messages().find(id, like(q.trim()))
            hit = 0
            hits.firstOrNull()?.let { jump(it.id) }
        }
    }
    /** Hits are newest first, so going up the chat means a higher number. */
    fun step(by: Int) { if (hits.isEmpty()) return; hit = Math.floorMod(hit + by, hits.size); jump(hits[hit].id) }
}

/** Escapes the characters LIKE treats as wildcards. */
fun like(q: String) = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

// ---------- things several screens do ----------
fun Ui.react(message: String, emoji: String, burst: Boolean = false) = model.run {
    graph.engine.react(message, emoji, ME, burst)
    graph.sound("react")
    graph.repo.editPrefs(quiet = true) { it.copy(recentEmoji = (listOf(emoji) + it.recentEmoji).distinct().take(32)) }
}

fun Ui.used(emoji: String) = model.run { graph.repo.editPrefs(quiet = true) { it.copy(recentEmoji = (listOf(emoji) + it.recentEmoji).distinct().take(32)) } }

fun Ui.pin(m: Message) = model.run {
    graph.repo.editMessage(m.id) { it.copy(pinned = !m.pinned) }
    if (!m.pinned) graph.repo.addMessage(Message(newId(), m.chatId, SYS, "You pinned a message.", System.currentTimeMillis()))
    if (!m.pinned && !m.mine) graph.engine.pinned(m)
}

fun Ui.delete(m: Message) = model.run {
    graph.repo.deleteMessage(m.id)
    if (m.mine && graph.repo.db.messages().recent(m.chatId, 40).none { it.mine }) { graph.engine.stop(m.chatId); graph.repo.editChat(m.chatId, awaiting = false) }
}

fun Ui.toggleMute(c: Chat) { model.run { graph.repo.editChat(c.id, muted = !c.muted) }; say(if (c.muted) "${c.title} is unmuted" else "${c.title} is muted") }

fun Ui.toggleBlock(p: Person) {
    if (p.blocked) { model.run { graph.social.block(p.id, false) }; say("${p.shown} is unblocked") }
    else show(Sheet.Ask("Block ${p.shown}?", "They can't text you or write in your groups until you unblock them. Your chat stays.", "Block", true) { model.run { graph.social.block(p.id, true) }; say("${p.shown} is blocked") })
}

fun Ui.unfriend(p: Person) = show(Sheet.Ask("Remove ${p.shown}?", "This deletes your whole chat history with them, and they leave your groups. You can't undo it.", "Remove friend", true) { home(); model.run { graph.social.unfriend(p.id) }; say("Friend removed") })
fun Ui.leave(g: Group) = show(Sheet.Ask("Leave ${g.name}?", "This deletes the group and its messages from your phone.", "Leave group", true) { home(); model.run { graph.social.leave(g.id) } })
fun Ui.accept(p: Person) { closeAll(); model.run { graph.social.accept(p.id) }; say("You and ${p.name} are friends now") }
fun Ui.drop(p: Person) { closeAll(); model.run { graph.social.drop(p.id) }; say(if (p.relation == Relation.OUTGOING) "Request canceled" else "Request ignored") }
