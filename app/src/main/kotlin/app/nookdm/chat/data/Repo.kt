package app.nookdm.chat.data

import androidx.room.withTransaction
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

/**
 * The single source of truth. People, groups and links are small, so they are mirrored in memory and every
 * change is written to Room before it is shown. Messages and memories are always read from Room.
 */
class Repo(val db: NookDatabase, private val store: PrefsStore, scope: CoroutineScope) {
    private val lock = Mutex()
    private val ready = CompletableDeferred<Unit>()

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

    val lasts: StateFlow<Map<String, Message>> = db.messages().lasts().combine(_loaded) { l, _ -> l.associateBy { it.chatId } }.stateIn(scope, SharingStarted.Eagerly, emptyMap())
    val owned: StateFlow<Set<String>> = db.store().watch().combine(_loaded) { l, _ -> l.mapTo(HashSet()) { it.item } }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    init { scope.launch { reload() } }

    private suspend fun reload() {
        lock.withLock {
            _people.value = db.people().all().associateBy { it.id }
            _groups.value = db.groups().all().associateBy { it.id }
            _links.value = db.people().links().toSet()
            var p = store.readPrefs()
            if (p.installId.isEmpty()) { p = p.copy(installId = newId(), me = p.me.copy(created = System.currentTimeMillis())); store.writePrefs(p) }
            _prefs.value = p
            _keys.value = store.readKeys()
        }
        _loaded.value = true
        ready.complete(Unit)
    }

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

    // ---------- writing ----------
    private fun changed() { changes.tryEmit(Unit) }

    suspend fun editPerson(id: String, change: suspend (Person) -> Person): Person? = lock.withLock {
        val old = _people.value[id] ?: return null
        val new = change(old)
        if (new != old) { db.people().put(new); _people.value = _people.value + (id to new); changed() }
        new
    }

    suspend fun addPerson(p: Person) = lock.withLock { db.people().put(p); _people.value = _people.value + (p.id to p); changed() }

    suspend fun editGroup(id: String, change: suspend (Group) -> Group): Group? = lock.withLock {
        val old = _groups.value[id] ?: return null
        val new = change(old)
        if (new != old) { db.groups().put(new); _groups.value = _groups.value + (id to new); changed() }
        new
    }

    suspend fun addGroup(g: Group) = lock.withLock { db.groups().put(g); _groups.value = _groups.value + (g.id to g); changed() }

    /** Changes the fields that people and groups share. */
    suspend fun editChat(id: String, awaiting: Boolean? = null, holdUntil: Long? = null, seenTs: Long? = null, nextPingAt: Long? = null, pings: Int? = null, unread: Int? = null, muted: Boolean? = null) {
        if (group(id) != null) editGroup(id) { it.copy(awaiting = awaiting ?: it.awaiting, holdUntil = holdUntil ?: it.holdUntil, seenTs = seenTs ?: it.seenTs, nextPingAt = nextPingAt ?: it.nextPingAt, pings = pings ?: it.pings, unread = unread ?: it.unread, muted = muted ?: it.muted) }
        else editPerson(id) { it.copy(awaiting = awaiting ?: it.awaiting, holdUntil = holdUntil ?: it.holdUntil, seenTs = seenTs ?: it.seenTs, nextPingAt = nextPingAt ?: it.nextPingAt, pings = pings ?: it.pings, unread = unread ?: it.unread, muted = muted ?: it.muted) }
    }

    suspend fun link(ids: List<String>) = lock.withLock {
        val new = ids.flatMapIndexed { i, a -> ids.drop(i + 1).filter { it != a }.map { b -> if (a < b) Link(a, b) else Link(b, a) } }.filter { it !in _links.value }
        if (new.isNotEmpty()) { db.people().link(new); _links.value = _links.value + new; changed() }
    }

    /** Appends a message. Timestamps inside one chat are always unique and rising. */
    suspend fun addMessage(m: Message): Message = lock.withLock {
        val last = db.messages().recent(m.chatId, 1).firstOrNull()
        val out = if (last != null && m.ts <= last.ts) m.copy(ts = last.ts + 1) else m
        db.messages().put(out); changed(); out
    }

    suspend fun editMessage(id: String, change: (Message) -> Message) = lock.withLock {
        val old = db.messages().get(id) ?: return@withLock
        val new = change(old)
        if (new != old) { db.messages().put(new); changed() }
    }

    suspend fun deleteMessage(id: String) { db.messages().delete(id); changed() }

    suspend fun remember(items: List<Memory>, keep: Int) {
        if (items.isEmpty()) return
        db.withTransaction { db.vault().add(items); for ((p, k) in items.map { it.personId to it.kind }.distinct()) db.vault().trim(p, k, keep) }
        changed()
    }

    suspend fun addPlan(p: Plan) { db.vault().addPlans(listOf(p)); changed() }
    suspend fun dropPlan(p: Plan) { db.vault().dropPlan(p.id); changed() }
    suspend fun addLore(l: Lore) { db.vault().addLore(listOf(l)); changed() }
    suspend fun own(item: String) { db.store().add(listOf(Owned(item, System.currentTimeMillis()))); changed() }

    suspend fun editPrefs(quiet: Boolean = false, change: (Prefs) -> Prefs) = lock.withLock {
        val new = change(_prefs.value)
        if (new != _prefs.value) { _prefs.value = new; store.writePrefs(new); if (!quiet) changed() }
    }

    suspend fun editSettings(change: (Settings) -> Settings) = editPrefs { it.copy(settings = change(it.settings)) }
    suspend fun editMe(change: (Profile) -> Profile) = editPrefs { it.copy(me = change(it.me)) }
    suspend fun editKeys(change: (ApiKeys) -> ApiKeys) = lock.withLock { val k = change(_keys.value); if (k != _keys.value) { _keys.value = k; store.writeKeys(k); changed() } }

    suspend fun removePerson(id: String) {
        lock.withLock {
            db.withTransaction { db.people().delete(id); db.people().unlink(id); db.messages().clear(id); db.vault().clear(id); db.vault().clearPlans(id); db.vault().clearLore(id) }
            _people.value = _people.value - id
            _links.value = _links.value.filterTo(HashSet()) { it.a != id && it.b != id }
        }
        changed()
    }

    suspend fun removeGroup(id: String) = lock.withLock { db.withTransaction { db.groups().delete(id); db.messages().clear(id) }; _groups.value = _groups.value - id; changed() }

    // ---------- everything at once ----------
    suspend fun snapshot(withKeys: Boolean): Backup = lock.withLock {
        Backup(
            version = app.nookdm.chat.BuildConfig.VERSION_NAME, exportedAt = System.currentTimeMillis(), people = _people.value.values.toList(), groups = _groups.value.values.toList(), links = _links.value.toList(),
            messages = db.messages().all(), memories = db.vault().all(), plans = db.vault().allPlans(), lore = db.vault().lore(), owned = db.store().all().map { it.item }, prefs = _prefs.value, keys = if (withKeys) _keys.value else null,
        )
    }

    /** Replaces everything. This phone's own bookkeeping stays, so the automatic backup keeps its file. */
    suspend fun replaceAll(b: Backup) {
        lock.withLock {
            val here = _prefs.value
            db.withTransaction {
                db.clearAllTables()
                db.people().putAll(b.people); db.groups().putAll(b.groups); db.people().link(b.links)
                b.messages.chunked(500).forEach { db.messages().putAll(it) }
                db.vault().add(b.memories.map { it.copy(id = 0) }); db.vault().addPlans(b.plans.map { it.copy(id = 0) }); db.vault().addLore(b.lore.map { it.copy(id = 0) })
                val now = System.currentTimeMillis(); db.store().add(b.owned.map { Owned(it, now) })
            }
            store.writePrefs(b.prefs.copy(installId = here.installId, lastSeenVersion = here.lastSeenVersion, restoreChecked = true, backupUri = here.backupUri, backupAt = here.backupAt, backupDay = here.backupDay, backupError = ""))
            b.keys?.let { k -> val old = _keys.value; store.writeKeys(ApiKeys(k.gemini.ifBlank { old.gemini }, k.klipy.ifBlank { old.klipy }, k.pexels.ifBlank { old.pexels }, k.unsplash.ifBlank { old.unsplash })) }
        }
        reload(); changed()
    }

    suspend fun eraseAll() {
        lock.withLock {
            db.withTransaction { db.clearAllTables() }
            store.writeKeys(ApiKeys())
            store.writePrefs(Prefs(installId = newId(), restoreChecked = true, lastSeenVersion = _prefs.value.lastSeenVersion, me = Profile(created = System.currentTimeMillis()), settings = Settings(autosave = false)))
        }
        reload()
    }
}
