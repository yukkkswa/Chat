package app.nookdm.chat.data

import app.nookdm.chat.engine.RECAP_MIN
import app.nookdm.chat.engine.Recap
import app.nookdm.chat.engine.recapOf
import app.nookdm.chat.engine.yearSpan
import androidx.room.withTransaction
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

/**
 * The single source of truth for whoever is logged in: [session] is their account, and everything read or written here
 * belongs to it. People, groups and links are small, so they are mirrored in memory and every
 * change is written to Room before it is shown. Messages and memories are always read from Room.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Repo(val db: NookDatabase, private val store: PrefsStore, scope: CoroutineScope) {
    private val lock = Mutex()
    private val ready = CompletableDeferred<Unit>()

    private val _device = MutableStateFlow(Device())
    val device: StateFlow<Device> = _device.asStateFlow()
    private val _session = MutableStateFlow<String?>(null)
    /** The account everything here belongs to, [GUEST] for chats nobody has claimed, or null when nobody is logged in. */
    val session: StateFlow<String?> = _session.asStateFlow()
    private val account: String get() = _session.value ?: GUEST

    private val _people = MutableStateFlow<Map<String, Person>>(emptyMap())
    val people: StateFlow<Map<String, Person>> = _people.asStateFlow()
    private val _groups = MutableStateFlow<Map<String, Group>>(emptyMap())
    val groups: StateFlow<Map<String, Group>> = _groups.asStateFlow()
    private val _links = MutableStateFlow<Set<Link>>(emptySet())
    val links: StateFlow<Set<Link>> = _links.asStateFlow()
    private val _prefs = MutableStateFlow(Prefs())
    val prefs: StateFlow<Prefs> = _prefs.asStateFlow()
    private val _keys = MutableStateFlow(ApiKeys())
    val keys: StateFlow<ApiKeys> = _keys.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** Fires after anything that belongs in a backup has changed. */
    val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)

    val lasts: StateFlow<Map<String, Message>> = _session.flatMapLatest { a -> if (a == null) flowOf(emptyList()) else db.messages().lasts(a) }.combine(_loaded) { l, _ -> l.associateBy { it.chatId } }.stateIn(scope, SharingStarted.Eagerly, emptyMap())
    val owned: StateFlow<Set<String>> = _session.flatMapLatest { a -> if (a == null) flowOf(emptyList()) else db.store().watch(a) }.combine(_loaded) { l, _ -> l.mapTo(HashSet()) { it.item } }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** Oldest first. */
    val stories: StateFlow<List<Story>> = _session.flatMapLatest { a -> if (a == null) flowOf(emptyList()) else db.stories().watch(a) }.combine(_loaded) { l, _ -> l }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    init { scope.launch { start() } }

    private suspend fun start() {
        lock.withLock {
            var d = store.readDevice()
            if (d.installId.isEmpty()) d = d.copy(installId = newId())
            if (d.theme !in THEME_IDS) d = d.copy(theme = THEME_IDS[0])
            val s = d.session
            if (s != null && s != GUEST && db.accounts().get(s) == null) d = d.copy(session = null)
            store.writeDevice(d)
            _device.value = d
            load(d.session)
        }
        ready.complete(Unit)
    }

    /** Puts one account's world in memory. The [lock] has to be held. */
    private suspend fun load(session: String?) {
        _loaded.value = false
        _people.value = if (session == null) emptyMap() else db.people().all(session).associateBy { it.id }
        _groups.value = if (session == null) emptyMap() else db.groups().all(session).associateBy { it.id }
        _links.value = if (session == null) emptySet() else db.people().links(session).toSet()
        var p = session?.let { store.readPrefs(it) } ?: Prefs(me = Profile(created = System.currentTimeMillis()), settings = Settings(theme = _device.value.theme))
        // Four themes went away in 3.1. Whoever used one starts with Discord.
        if (p.settings.theme !in THEME_IDS) p = p.copy(settings = p.settings.copy(theme = THEME_IDS[0]))
        if (session != null) store.writePrefs(session, p)
        _prefs.value = p
        _keys.value = store.readKeys(keysOf(session)) ?: ApiKeys()
        _session.value = session
        _loaded.value = true
    }
    private fun keysOf(session: String?) = if (_device.value.sharedKeys || session == null) GUEST else session

    suspend fun awaitReady() = ready.await()

    // ---------- reading ----------
    val friends: List<Person> get() = _people.value.values.filter { it.relation == Relation.FRIEND }
    val incoming: List<Person> get() = _people.value.values.filter { it.relation == Relation.INCOMING }
    val outgoing: List<Person> get() = _people.value.values.filter { it.relation == Relation.OUTGOING }
    val settings: Settings get() = _prefs.value.settings
    val me: Profile get() = _prefs.value.me
    fun person(id: String): Person? = _people.value[id]
    fun friend(id: String): Person? = _people.value[id]?.takeIf { it.relation == Relation.FRIEND }
    fun group(id: String): Group? = _groups.value[id]
    fun chat(id: String): Chat? = friend(id) ?: group(id)
    fun chats(): List<Chat> = friends + _groups.value.values
    fun members(g: Group): List<Person> = g.members.mapNotNull { friend(it) }

    fun mutuals(p: Person): List<Person> =
        if (p.relation != Relation.FRIEND) p.knows.mapNotNull { friend(it) }
        else _links.value.mapNotNull { l -> if (l.a == p.id) friend(l.b) else if (l.b == p.id) friend(l.a) else null }

    suspend fun lore(): List<Lore> = db.vault().lore(account)
    /** The stories that are still up. */
    suspend fun liveStories(now: Long): List<Story> = db.stories().all(account).filter { now - it.ts < Story.LIFE }
    suspend fun polls(since: Long): List<Message> = db.messages().polls(account, since)
    fun calls() = db.messages().calls(account)
    /** Whether there is enough of a year to look back on. */
    suspend fun hasYear(year: Int): Boolean = yearSpan(year).let { db.messages().mineIn(account, it.first, it.last + 1) } >= RECAP_MIN
    suspend fun recap(year: Int): Recap = yearSpan(year).let { recapOf(year, db.messages().span(account, it.first, it.last + 1), people.value.values) }
    suspend fun findAll(q: String): List<Message> = db.messages().findAll(account, q)

    // ---------- accounts ----------
    /** Whether there are chats from before accounts that nobody has claimed. */
    suspend fun unclaimed(): Boolean = db.accounts().size(GUEST) > 0
    suspend fun guestProfile(): Profile? = store.readPrefs(GUEST)?.me

    /** Shows the world of [session] instead. Whatever was running for the old one has to be stopped first. */
    suspend fun use(session: String?, remembered: List<String> = _device.value.remembered) = lock.withLock {
        val d = _device.value.copy(session = session, remembered = remembered)
        store.writeDevice(d); _device.value = d
        load(session)
        if (session != null) lead(_prefs.value.settings.theme)
    }

    /** Moves the chats from before accounts into [id]. With [settings] on, your look and settings from then come too. */
    suspend fun claim(id: String, settings: Boolean) {
        lock.withLock {
            db.accounts().move(GUEST, id)
            val old = store.readPrefs(GUEST)
            if (settings && old != null) {
                val new = store.readPrefs(id)?.me ?: Profile()
                store.writePrefs(id, old.copy(me = old.me.copy(name = new.name, username = new.username, avatar = new.avatar.ifEmpty { old.me.avatar }, hue = new.hue)))
            }
            store.forget(GUEST)
            if (_session.value == id) load(id)
        }
        changed()
    }

    suspend fun newAccount(a: Account, me: Profile) = lock.withLock { db.accounts().put(a); store.writePrefs(a.id, Prefs(me = me, settings = Settings(theme = _device.value.theme))); if (!_device.value.sharedKeys) store.writeKeys(a.id, store.readKeys(GUEST) ?: ApiKeys()); changed() }
    suspend fun editAccount(a: Account) { db.accounts().put(a); changed() }
    suspend fun removeAccount(id: String) = lock.withLock { db.withTransaction { db.accounts().clear(id); db.accounts().delete(id) }; store.forget(id); changed() }

    /** One set of API keys for everyone on this phone, or a set for each account. Nobody loses a key by switching this. */
    suspend fun shareKeys(on: Boolean) = lock.withLock {
        if (on == _device.value.sharedKeys) return@withLock
        if (on) store.writeKeys(GUEST, _keys.value)
        else { val k = store.readKeys(GUEST) ?: ApiKeys(); for (a in db.accounts().all()) if (store.readKeys(a.id) == null || a.id == _session.value) store.writeKeys(a.id, k) }
        val d = _device.value.copy(sharedKeys = on); store.writeDevice(d); _device.value = d
        changed()
    }

    suspend fun editDevice(change: (Device) -> Device) = lock.withLock { val d = change(_device.value); if (d != _device.value) { store.writeDevice(d); _device.value = d } }
    private suspend fun lead(theme: String) { if (_device.value.theme != theme) { val d = _device.value.copy(theme = theme); store.writeDevice(d); _device.value = d } }

    // ---------- writing ----------
    private fun changed() { changes.tryEmit(Unit) }

    suspend fun editPerson(id: String, change: suspend (Person) -> Person): Person? = lock.withLock {
        val old = _people.value[id] ?: return null
        val new = change(old)
        if (new != old) { db.people().put(new); _people.value = _people.value + (id to new); changed() }
        new
    }

    suspend fun addPerson(person: Person) = lock.withLock { val p = person.copy(accountId = account); db.people().put(p); _people.value = _people.value + (p.id to p); changed() }

    suspend fun editGroup(id: String, change: suspend (Group) -> Group): Group? = lock.withLock {
        val old = _groups.value[id] ?: return null
        val new = change(old)
        if (new != old) { db.groups().put(new); _groups.value = _groups.value + (id to new); changed() }
        new
    }

    suspend fun addGroup(group: Group) = lock.withLock { val g = group.copy(accountId = account); db.groups().put(g); _groups.value = _groups.value + (g.id to g); changed() }

    /** Changes the fields that people and groups share. */
    suspend fun editChat(id: String, awaiting: Boolean? = null, holdUntil: Long? = null, seenTs: Long? = null, nextPingAt: Long? = null, pings: Int? = null, unread: Int? = null, muted: Boolean? = null) {
        if (group(id) != null) editGroup(id) { it.copy(awaiting = awaiting ?: it.awaiting, holdUntil = holdUntil ?: it.holdUntil, seenTs = seenTs ?: it.seenTs, nextPingAt = nextPingAt ?: it.nextPingAt, pings = pings ?: it.pings, unread = unread ?: it.unread, muted = muted ?: it.muted) }
        else editPerson(id) { it.copy(awaiting = awaiting ?: it.awaiting, holdUntil = holdUntil ?: it.holdUntil, seenTs = seenTs ?: it.seenTs, nextPingAt = nextPingAt ?: it.nextPingAt, pings = pings ?: it.pings, unread = unread ?: it.unread, muted = muted ?: it.muted) }
    }

    suspend fun link(ids: List<String>) = lock.withLock {
        val new = ids.flatMapIndexed { i, a -> ids.drop(i + 1).filter { it != a }.map { b -> if (a < b) Link(a, b, account) else Link(b, a, account) } }.filter { it !in _links.value }
        if (new.isNotEmpty()) { db.people().link(new); _links.value = _links.value + new; changed() }
    }

    /** Appends a message. Timestamps inside one chat are always unique and rising. */
    suspend fun addMessage(m: Message): Message = lock.withLock {
        val last = db.messages().recent(m.chatId, 1).firstOrNull()
        val out = m.copy(ts = if (last != null && m.ts <= last.ts) last.ts + 1 else m.ts, accountId = account)
        db.messages().put(out); changed(); out
    }

    suspend fun editMessage(id: String, change: (Message) -> Message) = lock.withLock {
        val old = db.messages().get(id) ?: return@withLock
        val new = change(old)
        if (new != old) { db.messages().put(new); changed() }
    }

    // ---------- messages that disappear ----------
    /** Takes away everything whose time is up and says what it was. */
    suspend fun dropExpired(now: Long): List<Message> {
        val due = db.messages().expired(account, now)
        for (m in due) db.messages().delete(m.id)
        if (db.messages().dropGone(account, now) + due.size > 0) changed()
        return due
    }
    suspend fun nextGone(): Long? = db.messages().nextGone(account)
    suspend fun startTimers(chat: String, now: Long): Boolean = (db.messages().startTimers(chat, now) > 0).also { if (it) changed() }
    /** Whether anything still shows the stored photo [url]. */
    suspend fun uses(url: String): Boolean = db.messages().withFile(url) > 0 || db.accounts().all().any { it.avatar == url } || me.avatar == url || me.bannerUrl == url || db.stories().withFile(url) > 0 || db.people().withFile(url) > 0

    suspend fun deleteMessage(id: String) { db.messages().delete(id); changed() }

    suspend fun addStory(s: Story) = lock.withLock { db.stories().put(s.copy(accountId = account)); changed() }
    suspend fun editStory(id: String, change: (Story) -> Story) = lock.withLock {
        val old = db.stories().get(id) ?: return@withLock
        val new = change(old)
        if (new != old) { db.stories().put(new); changed() }
    }
    suspend fun deleteStory(id: String) { db.stories().delete(id); changed() }
    suspend fun dropStories(before: Long) { if (db.stories().dropOld(account, before) > 0) changed() }

    suspend fun remember(items: List<Memory>, keep: Int) {
        if (items.isEmpty()) return
        db.withTransaction { db.vault().add(items.map { it.copy(accountId = account) }); for ((p, k) in items.map { it.personId to it.kind }.distinct()) db.vault().trim(p, k, keep) }
        changed()
    }

    suspend fun addPlan(p: Plan) { db.vault().addPlans(listOf(p.copy(accountId = account))); changed() }
    suspend fun dropPlan(p: Plan) { db.vault().dropPlan(p.id); changed() }
    suspend fun addLore(l: Lore) { db.vault().addLore(listOf(l.copy(accountId = account))); changed() }
    suspend fun dropOld(now: Long) { db.vault().dropOldPlans(account, now - 3 * DAY); db.vault().dropOldLore(account, now - 30 * DAY) }
    suspend fun own(item: String) { db.store().add(listOf(Owned(item, System.currentTimeMillis(), account))); changed() }

    suspend fun editPrefs(quiet: Boolean = false, change: (Prefs) -> Prefs) = lock.withLock {
        val session = _session.value ?: return@withLock
        val old = _prefs.value
        val new = change(old)
        if (new == old) return@withLock
        _prefs.value = new; store.writePrefs(session, new); lead(new.settings.theme)
        // The account list shows who is who, so it follows the profile.
        if (new.me != old.me && session != GUEST) db.accounts().get(session)?.let { a -> a.copy(name = new.me.name, username = new.me.username, avatar = new.me.avatar, hue = new.me.hue).let { if (it != a) db.accounts().put(it) } }
        if (!quiet) changed()
    }

    suspend fun editSettings(change: (Settings) -> Settings) = editPrefs { it.copy(settings = change(it.settings)) }
    suspend fun editMe(change: (Profile) -> Profile) = editPrefs { it.copy(me = change(it.me)) }
    suspend fun editKeys(change: (ApiKeys) -> ApiKeys) = lock.withLock { val k = change(_keys.value); if (k != _keys.value) { _keys.value = k; store.writeKeys(keysOf(_session.value), k); changed() } }

    suspend fun removePerson(id: String) {
        lock.withLock {
            db.withTransaction { db.people().delete(id); db.people().unlink(id); db.messages().clear(id); db.vault().clear(id); db.vault().clearPlans(id); db.vault().clearLore(id); db.stories().clear(id) }
            _people.value = _people.value - id
            _links.value = _links.value.filterTo(HashSet()) { it.a != id && it.b != id }
        }
        changed()
    }

    suspend fun removeGroup(id: String) = lock.withLock { db.withTransaction { db.groups().delete(id); db.messages().clear(id); db.vault().clearPlans(id) }; _groups.value = _groups.value - id; changed() }

    // ---------- everything at once ----------
    /** Every account on this phone. */
    suspend fun snapshot(withKeys: Boolean): Backup = lock.withLock {
        val accounts = db.accounts().all()
        val shared = _device.value.sharedKeys
        Backup(
            version = app.nookdm.chat.BuildConfig.VERSION_NAME, exportedAt = System.currentTimeMillis(), accounts = accounts, sharedKeys = shared, keys = if (withKeys) store.readKeys(GUEST) else null,
            worlds = (listOf(GUEST) + accounts.map { it.id }).mapNotNull { id ->
                val p = store.readPrefs(id)
                if (id == GUEST && p == null && db.accounts().size(GUEST) == 0) return@mapNotNull null
                AccountData(
                    account = id, people = db.people().all(id), groups = db.groups().all(id), links = db.people().links(id), messages = db.messages().all(id), memories = db.vault().all(id), plans = db.vault().allPlans(id), lore = db.vault().lore(id), owned = db.store().all(id).map { it.item }, stories = db.stories().all(id),
                    prefs = p ?: Prefs(), keys = if (withKeys && !shared && id != GUEST) store.readKeys(id) else null,
                )
            },
        )
    }

    /**
     * Puts a backup back. A file with accounts brings each of them back and leaves the others alone. A file from before
     * accounts replaces the world of whoever is logged in, or waits to be claimed when nobody is.
     */
    suspend fun restore(b: Backup) {
        lock.withLock {
            val here = db.accounts().all()
            val target = HashMap<String, String>()
            for (a in b.accounts) {
                val same = here.find { it.email == a.email }
                // The password this phone knows stays the right one.
                val id = same?.id ?: if (here.any { it.id == a.id }) newId() else a.id
                target[a.id] = id
                if (same == null) db.accounts().put(a.copy(id = id))
            }
            target[GUEST] = if (b.accounts.isEmpty()) account else GUEST
            for (raw in b.worlds) {
                val id = target[raw.account] ?: continue
                val taken = db.accounts().idsOutside(id).toHashSet()
                val w = if (raw.people.any { it.id in taken } || raw.groups.any { it.id in taken } || raw.messages.any { it.id in taken } || raw.stories.any { it.id in taken }) raw.renamed() else raw
                db.withTransaction {
                    db.accounts().clear(id)
                    db.people().putAll(w.people.map { it.copy(accountId = id) }); db.groups().putAll(w.groups.map { it.copy(accountId = id) }); db.people().link(w.links.map { it.copy(accountId = id) })
                    w.messages.chunked(500).forEach { l -> db.messages().putAll(l.map { it.copy(accountId = id) }) }
                    db.vault().add(w.memories.map { it.copy(id = 0, accountId = id) }); db.vault().addPlans(w.plans.map { it.copy(id = 0, accountId = id) }); db.vault().addLore(w.lore.map { it.copy(id = 0, accountId = id) })
                    val now = System.currentTimeMillis(); db.store().add(w.owned.map { Owned(it, now, id) }); db.stories().putAll(w.stories.map { it.copy(accountId = id) })
                }
                store.writePrefs(id, w.prefs)
                db.accounts().get(id)?.let { a -> db.accounts().put(a.copy(name = w.prefs.me.name, username = w.prefs.me.username, avatar = w.prefs.me.avatar, hue = w.prefs.me.hue)) }
                w.keys?.let { store.writeKeys(id, it.or(store.readKeys(id))) }
                if (b.accounts.isEmpty() && b.keys != null && keysOf(id) != GUEST) store.writeKeys(id, b.keys.or(store.readKeys(id)))
            }
            b.keys?.let { store.writeKeys(GUEST, it.or(store.readKeys(GUEST))) }
            val d = _device.value.copy(restoreChecked = true, sharedKeys = if (here.isEmpty() && b.accounts.isNotEmpty()) b.sharedKeys else _device.value.sharedKeys, theme = if (_session.value == null) b.worlds.firstOrNull()?.prefs?.settings?.theme ?: _device.value.theme else _device.value.theme)
            store.writeDevice(d); _device.value = d
            load(_session.value)
        }
        changed()
    }

    /** Empties the app, accounts and keys included. */
    suspend fun eraseAll() = lock.withLock {
        db.withTransaction { for (a in db.accounts().all().map { it.id } + GUEST) { db.accounts().clear(a); db.accounts().delete(a) } }
        val d = Device(installId = newId(), restoreChecked = true, lastSeenVersion = _device.value.lastSeenVersion, theme = _device.value.theme, autosave = false)
        store.clear(); store.writeDevice(d); _device.value = d
        load(null)
    }
}

/** Keeps the keys that are here where the file has none. */
private fun ApiKeys.or(old: ApiKeys?) = if (old == null) this else ApiKeys(gemini.ifBlank { old.gemini }, klipy.ifBlank { old.klipy }, pexels.ifBlank { old.pexels }, unsplash.ifBlank { old.unsplash })
