package app.nookdm.chat.data

import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.TIMERS
import app.nookdm.chat.engine.World
import app.nookdm.chat.engine.cleanUsername
import app.nookdm.chat.engine.diceOf
import app.nookdm.chat.engine.effectOf
import app.nookdm.chat.engine.pick
import app.nookdm.chat.engine.presentOf
import app.nookdm.chat.engine.rollLife
import app.nookdm.chat.engine.sides
import app.nookdm.chat.engine.zoneOf
import app.nookdm.chat.net.at
import app.nookdm.chat.net.bool
import app.nookdm.chat.net.double
import app.nookdm.chat.net.int
import app.nookdm.chat.net.items
import app.nookdm.chat.net.long
import app.nookdm.chat.net.okFilm
import app.nookdm.chat.net.okImage
import app.nookdm.chat.net.str
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

val THEME_IDS = listOf("discord", "signal", "telegram")

/** Everything one account has. */
@Serializable
data class AccountData(
    val account: String = GUEST,
    val people: List<Person> = emptyList(),
    val groups: List<Group> = emptyList(),
    val links: List<Link> = emptyList(),
    val messages: List<Message> = emptyList(),
    val memories: List<Memory> = emptyList(),
    val plans: List<Plan> = emptyList(),
    val lore: List<Lore> = emptyList(),
    val owned: List<String> = emptyList(),
    val stories: List<Story> = emptyList(),
    val prefs: Prefs = Prefs(),
    /** Only when accounts don't share keys. */
    val keys: ApiKeys? = null,
) {
    val worthKeeping get() = people.isNotEmpty() || messages.isNotEmpty()

    /** The same world with new ids, for when another account on this phone already uses them. */
    fun renamed(): AccountData {
        val names = HashMap<String, String>()
        fun n(id: String) = if (id == ME || id == SYS || id.isEmpty()) id else if (id.startsWith(Story.REF)) Story.REF + names.getOrPut(id.removePrefix(Story.REF)) { newId() } else names.getOrPut(id) { newId() }
        return copy(
            people = people.map { p -> p.copy(id = n(p.id), intro = if (people.any { it.id == p.intro }) n(p.intro) else p.intro, knows = p.knows.map(::n)) }, groups = groups.map { g -> g.copy(id = n(g.id), members = g.members.map(::n), by = n(g.by)) },
            links = links.map { l -> val a = n(l.a); val b = n(l.b); if (a < b) Link(a, b) else Link(b, a) },
            messages = messages.map { m -> m.copy(id = n(m.id), chatId = n(m.chatId), sender = n(m.sender), reply = m.reply?.let { it.copy(id = n(it.id), sender = n(it.sender)) }, reactions = m.reactions.map { r -> r.copy(by = r.by.map(::n)) }, media = m.media?.let { x -> x.copy(poll = x.poll?.let { v -> v.copy(options = v.options.map { o -> o.copy(by = o.by.map(::n)) }) }) }) },
            stories = stories.map { s -> s.copy(id = n(s.id), author = n(s.author), views = s.views.map(::n), likes = s.likes.map { r -> r.copy(by = r.by.map(::n)) }) },
            memories = memories.map { it.copy(personId = n(it.personId)) }, plans = plans.map { it.copy(personId = n(it.personId)) }, lore = lore.map { it.copy(a = n(it.a), b = n(it.b)) },
        )
    }
}

/** One complete copy of the app. Accounts are in it with a salted hash, never with a password. */
@Serializable
data class Backup(
    val app: String = "nook",
    val format: Int = 5,
    val version: String = "",
    val exportedAt: Long = 0,
    val accounts: List<Account> = emptyList(),
    val worlds: List<AccountData> = emptyList(),
    val sharedKeys: Boolean = true,
    val keys: ApiKeys? = null,
    /** The photos you picked, as base64, by file name. */
    val photos: Map<String, String> = emptyMap(),
) {
    val friends get() = worlds.sumOf { w -> w.people.count { it.relation == Relation.FRIEND } }
    val messages get() = worlds.sumOf { it.messages.size }
    val worthKeeping get() = accounts.isNotEmpty() || worlds.any { it.worthKeeping }

    /** Every stored photo the copy points at. */
    fun photoUrls(): Set<String> = (worlds.flatMap { w -> w.people.flatMap { listOf(it.avatar, it.bannerUrl) } + listOf(w.prefs.me.avatar, w.prefs.me.bannerUrl) + w.messages.mapNotNull { it.media?.url } + w.stories.map { it.url } } + accounts.map { it.avatar }).filterTo(HashSet()) { it.startsWith(MediaFiles.SCHEME) }

    companion object {
        private class Damaged : IllegalArgumentException("That backup is damaged.")

        /** Reads a backup from any version of Nook. Throws a readable message when it can't. */
        fun parse(text: String, files: MediaFiles): Backup {
            val o = runCatching { NookJson.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: throw IllegalArgumentException("That file isn't a Nook backup.")
            if (o.at("app").str() != "nook") throw IllegalArgumentException("That file isn't a Nook backup.")
            val format = o.at("format").int() ?: 1
            val b = when {
                format > 5 -> throw IllegalArgumentException("That backup comes from a newer version of Nook. Update the app first.")
                format == 5 -> runCatching { NookJson.decodeFromJsonElement<Backup>(o) }.getOrElse { throw Damaged() }
                // Version 3.0 knew one world and had it at the top of the file.
                format == 4 -> runCatching { NookJson.decodeFromJsonElement<Backup>(JsonObject(o - "format")).copy(worlds = listOf(NookJson.decodeFromJsonElement<AccountData>(JsonObject(o - "keys")))) }.getOrElse { throw Damaged() }
                else -> Legacy(files).read(o)
            }
            for ((name, data) in b.photos) files.restore(name, data)
            return b.copy(photos = emptyMap()).checked()
        }
    }
}

private fun Backup.checked(): Backup {
    val real = accounts.filter { it.id.isNotBlank() && it.email == cleanEmail(it.email) && emailProblem(it.email) == null && Passwords.sound(it) }.distinctBy { it.id }.distinctBy { it.email }
        .map { it.copy(name = it.name.take(40).ifBlank { "you" }, username = cleanUsername(it.username).ifEmpty { "you" }, avatar = image(it.avatar), hue = Math.floorMod(it.hue, 6)) }
    val ids = real.mapTo(HashSet()) { it.id }
    return copy(accounts = real, worlds = worlds.filter { it.account == GUEST || it.account in ids }.distinctBy { it.account }.map { it.checked() })
}

private fun image(u: String) = if (u.startsWith(MediaFiles.SCHEME) || okImage(u)) u else ""
private fun known(kind: String, id: String) = if (Catalog.find(kind, id) != null) id else ""
private fun badges(l: List<String>) = l.filter { Catalog.find(Catalog.BADGE, it) != null }.distinct()

/** A file can be edited by hand, so nothing in it is trusted to make sense. */
private fun AccountData.checked(): AccountData {
    val now = System.currentTimeMillis()
    val folks = people.filter { it.id.isNotBlank() && it.id != ME && it.id != SYS }.distinctBy { it.id }.map { p ->
        val lost = !World.knows(p.persona)
        p.copy(
            persona = if (lost) World.personas.pick().id else p.persona, name = p.name.take(40).ifBlank { "friend" }, username = cleanUsername(p.username).ifEmpty { "friend" }, bio = p.bio.take(300), custom = p.custom.take(80), pronouns = p.pronouns.take(30), nick = p.nick.take(32),
            avatar = image(p.avatar), bannerUrl = image(p.bannerUrl), hue = Math.floorMod(p.hue, 6), deco = known(Catalog.DECO, p.deco), banner = known(Catalog.BANNER, p.banner), plate = known(Catalog.PLATE, p.plate), theme = known(Catalog.THEME, p.theme), fx = known(Catalog.FX, p.fx), badges = badges(p.badges),
            country = World.country(p.country).name, tz = zoneOf(p.tz).id, bed = p.bed.coerceIn(0.0, 24.0), wake = p.wake.coerceIn(0.0, 38.0), typo = p.typo.coerceIn(0.0, .3), mood = p.mood.coerceIn(0.0, 100.0), xp = p.xp.coerceAtLeast(0), timer = p.timer.takeIf { it in TIMERS } ?: 0, workdays = p.workdays.filter { it in 0..6 }.distinct(),
            relation = if (p.relation == Relation.INCOMING || p.relation == Relation.OUTGOING) p.relation else Relation.FRIEND,
        )
    }
    val friends = folks.filter { it.relation == Relation.FRIEND }.mapTo(HashSet()) { it.id }
    val rooms = groups.filter { it.id.isNotBlank() && it.id !in friends }.distinctBy { it.id }.map { g -> g.copy(name = g.name.take(40).ifBlank { "group" }, timer = g.timer.takeIf { it in TIMERS } ?: 0, members = g.members.filter { it in friends }.distinct()) }.filter { it.members.isNotEmpty() }
    val chats = friends + rooms.map { it.id }
    val s = prefs.settings
    val me = prefs.me
    return copy(
        people = folks, groups = rooms, links = links.filter { it.a in friends && it.b in friends && it.a < it.b }.distinct(),
        messages = messages.filter { it.chatId in chats && it.id.isNotBlank() && (it.goneAt <= 0 || it.goneAt > now) }.distinctBy { it.id }.map { m ->
            val x = m.media
            val media = when {
                x == null -> null
                // Once a photo was looked at there is nothing left of it but the fact.
                x.type == Media.IMAGE && x.once == Media.OPENED -> Media(Media.IMAGE, title = x.title.take(120), once = Media.OPENED)
                x.type == Media.DICE -> if (diceOf(x.title).isEmpty()) null else Media(Media.DICE, title = diceOf(x.title), w = x.w.coerceIn(1, sides(diceOf(x.title))))
                x.type == Media.PRESENT -> if (presentOf(x.title) == null) null else Media(Media.PRESENT, title = x.title, by = x.by.take(200))
                x.type == Media.CALL -> if (x.kind !in setOf(Media.TALKED, Media.MISSED, Media.DECLINED)) null else Media(Media.CALL, by = x.by.take(200), kind = x.kind, w = x.w.coerceIn(0, 86_400), h = x.h.coerceIn(0, 100))
                x.type == Media.ROUND -> if (!okFilm(x.url) || x.title.isBlank()) null else Media(Media.ROUND, x.url, x.title.take(600), w = x.w.coerceIn(1, 900), thumb = if (okImage(x.thumb)) x.thumb else "", credit = x.credit.take(120))
                x.type in Media.PICTURES -> image(x.url).let { u -> if (u.isEmpty()) null else x.copy(url = u, w = x.w.coerceIn(0, 8000), h = x.h.coerceIn(0, 8000), once = if (x.once == Media.SEALED && x.type == Media.IMAGE) Media.SEALED else 0, credit = x.credit.take(120)) }
                x.type == Media.GIFT -> if (Catalog.find(x.kind, x.title) == null) null else x
                x.type == Media.LINK -> x.copy(url = "", title = x.title.take(120), by = x.by.take(60), w = x.w.coerceIn(0, 36000))
                x.type == Media.POLL -> x.poll?.options.orEmpty().filter { it.text.isNotBlank() }.take(12).let { l -> if (l.size < 2 || x.title.isBlank()) null else Media(Media.POLL, title = x.title.take(300), poll = Poll(l.map { it.copy(text = it.text.take(100), by = it.by.filter { w -> w == ME || w in friends }.distinct()) }, x.poll!!.many)) }
                x.type == Media.VOICE || x.type == Media.MUSIC -> x.copy(url = "", w = x.w.coerceIn(1, 900))
                else -> null
            }
            m.copy(text = m.text.take(4000), was = m.was.take(4000), arrives = m.arrives.coerceAtMost(now), ts = m.ts.coerceAtMost(now), media = media, effect = effectOf(m.effect), lasts = m.lasts.coerceIn(0, TIMERS.first()), goneAt = if (m.lasts > 0) m.goneAt.coerceIn(0, now + m.lasts.coerceAtMost(TIMERS.first())) else 0)
        },
        memories = memories.filter { it.personId in friends && (it.kind in VAULT || it.kind == SELF || it.kind == SLANG) }.map { it.copy(text = it.text.take(140)) }, plans = plans.filter { it.personId in chats }, lore = lore.filter { it.a in friends && it.b in friends }, owned = owned.filter { Catalog.byKey(it) != null }.distinct(),
        stories = stories.filter { it.id.isNotBlank() && (it.author == ME || it.author in friends) && now - it.ts in 0 until Story.LIFE }.distinctBy { it.id }
            .map { it.copy(kind = it.kind.takeIf { k -> k == Story.SONG || k == Story.PHOTO && image(it.url).isNotEmpty() } ?: Story.TEXT, text = it.text.take(300), by = it.by.take(100), credit = it.credit.take(120), url = image(it.url), hue = Math.floorMod(it.hue, 6), views = it.views.filter { v -> v in friends }.distinct()) }
            .filter { it.kind == Story.PHOTO || it.text.isNotBlank() },
        prefs = prefs.copy(
            me = me.copy(name = me.name.take(40).ifBlank { "you" }, username = cleanUsername(me.username).ifEmpty { "you" }, bio = me.bio.take(300), custom = me.custom.take(80), avatar = image(me.avatar), bannerUrl = image(me.bannerUrl), hue = Math.floorMod(me.hue, 6), deco = known(Catalog.DECO, me.deco), banner = known(Catalog.BANNER, me.banner), plate = known(Catalog.PLATE, me.plate), theme = known(Catalog.THEME, me.theme), fx = known(Catalog.FX, me.fx), badges = badges(me.badges), status = me.status.takeIf { it in listOf("online", "idle", "dnd", "offline") } ?: "online"),
            settings = s.copy(theme = s.theme.takeIf { it in THEME_IDS } ?: "discord", scale = s.scale.coerceIn(80, 140), pingMin = s.pingMin.coerceIn(5, 1440), pingMax = s.pingMax.coerceIn(s.pingMin.coerceIn(5, 1440), 2880)),
        ),
    )
}

/** Versions 1 and 2 of Nook were a web app and stored things differently. */
class Legacy(private val files: MediaFiles) {
    private val now = System.currentTimeMillis()

    fun read(o: JsonObject): Backup {
        val s = o.at("state") as? JsonObject ?: throw IllegalArgumentException("That backup is damaged.")
        val version = s.at("v").int() ?: 1
        val memories = ArrayList<Memory>()
        val plans = ArrayList<Plan>()
        val pairs = LinkedHashSet<Link>()
        val messages = ArrayList<Message>()
        val used = HashSet<String>()

        fun person(x: JsonElement?, relation: String): Person {
            val id = x.at("id").str().ifEmpty { newId() }
            for (k in VAULT) for (m in x.at("vault").at(k).items()) m.at("t").str().let { if (it.isNotEmpty()) memories += Memory(personId = id, kind = k, text = it, ts = m.at("ts").long() ?: now) }
            for (m in x.at("memories").items()) m.str().let { if (it.isNotEmpty()) memories += Memory(personId = id, kind = "facts", text = it, ts = now) }
            for (m in x.at("self").items()) m.str().let { if (it.isNotEmpty()) memories += Memory(personId = id, kind = SELF, text = it, ts = now) }
            for (m in x.at("plans").items()) plans += Plan(personId = id, text = m.at("t").str(), at = m.at("at").long() ?: continue)
            val persona = x.at("persona").str().takeIf { World.knows(it) } ?: World.personas.pick().id
            val roll = rollLife(World.persona(persona), x.at("country").str().ifEmpty { null })
            val lived = World.data.countries.any { it.name == x.at("country").str() }
            val mut = x.at("mut").items().map { it.str() }.filter { it.isNotEmpty() && it != id }
            if (relation == Relation.FRIEND) for (m in mut) pairs += if (id < m) Link(id, m) else Link(m, id)
            val created = x.at("created").long() ?: now
            return Person(
                id = id, persona = persona, relation = relation, name = x.at("name").str(), username = x.at("username").str(), pronouns = x.at("pronouns").str(), bio = x.at("bio").str(), custom = x.at("custom").str(),
                avatar = picture(x.at("avatar").str()), credit = x.at("credit").str(), hue = x.at("hue").int() ?: 0, deco = x.at("deco").str(), banner = x.at("banner").str(), bannerUrl = picture(x.at("bannerUrl").str()), plate = x.at("plate").str(), theme = x.at("theme").str(), fx = x.at("fx").str(), badges = x.at("badges").items().map { it.str() },
                country = if (lived) x.at("country").str() else roll.country, tz = if (lived) x.at("tz").str().ifEmpty { roll.tz } else roll.tz, bed = (if (lived) x.at("bed").double() else null) ?: roll.bed, wake = (if (lived) x.at("wake").double() else null) ?: roll.wake,
                cond = if (lived) x.at("cond").str() else roll.cond, memory = x.at("memory").str().takeIf { it in World.data.retention } ?: roll.memory, attach = x.at("attach").str().takeIf { it in listOf("clingy", "normal", "chill") } ?: roll.attach, typo = x.at("typo").double() ?: roll.typo,
                workdays = (x.at("workdays") as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it.int() } ?: roll.workdays, gym = x.at("gym").int() ?: roll.gym, created = created, since = x.at("since").long() ?: created,
                nick = x.at("nick").str(), muted = x.at("muted").bool() == true, blocked = x.at("blocked").bool() == true, xp = x.at("xp").int() ?: 0, unread = x.at("unread").int() ?: 0, pings = x.at("pings").int() ?: 0, nextPingAt = x.at("nextPingAt").long() ?: (now + HOUR), awaiting = x.at("awaiting").bool() == true, seenTs = x.at("seenTs").long() ?: 0, holdUntil = x.at("holdUntil").long() ?: 0,
                greeted = x.at("greeted").bool() ?: (relation == Relation.FRIEND), asked = x.at("asked").bool() == true, intro = x.at("intro").str(), mood = x.at("mood").double() ?: 60.0, moodTs = x.at("moodTs").long() ?: now, gnUntil = x.at("gnUntil").long() ?: 0,
                eventId = x.at("event").at("id").str(), eventUntil = x.at("event").at("until").long() ?: 0, lookAt = x.at("lookAt").long() ?: now, customAt = x.at("customAt").long() ?: now, wantsPic = x.at("wantsPic").bool() != false, knows = if (relation == Relation.FRIEND) emptyList() else mut,
            )
        }

        fun log(chatId: String, group: Boolean) {
            fun who(v: String) = when (v) { ME, SYS -> v; "bot", "" -> if (group) SYS else chatId; else -> v }
            var last = 0L
            for (m in o.at("messages").at(chatId).items()) {
                val ts = maxOf(m.at("ts").long() ?: now, last + 1)
                last = ts
                val md = m.at("media")
                val media = if (md !is JsonObject) null else Media(type = md.at("type").str().ifEmpty { Media.IMAGE }, url = picture(md.at("url").str()), title = md.at("title").str().take(1200), by = md.at("by").str().take(60), kind = md.at("kind").str(), w = md.at("w").int() ?: 0, h = md.at("h").int() ?: 0)
                val r = m.at("reply")
                messages += Message(
                    id = m.at("id").str().takeIf { it.isNotEmpty() && used.add(it) } ?: newId(), chatId = chatId, sender = who(m.at("from").str()), text = m.at("t").str(), ts = ts, media = media, reply = if (r is JsonObject) Reply(r.at("id").str(), who(r.at("from").str()), r.at("t").str().take(160)) else null,
                    reactions = m.at("rx").items().map { x -> Reaction(x.at("e").str(), x.at("by").items().map { who(it.str()) }) }.filter { it.emoji.isNotEmpty() && it.by.isNotEmpty() }, edited = m.at("ed").bool() == true, pinned = m.at("pin").bool() == true, deleted = m.at("del").bool() == true,
                )
            }
        }

        var friends = s.at("friends").items().map { person(it, Relation.FRIEND) }
        for (f in friends) log(f.id, false)
        // People from version 1 already know you, so they don't restart as strangers.
        if (version < 2) friends = friends.map { f -> f.copy(xp = minOf(120, messages.count { it.chatId == f.id && it.mine }), since = f.created, greeted = true) }
        val incoming = s.at("requests").items().map { r -> person(r.at("f"), Relation.INCOMING).copy(requestAt = r.at("at").long() ?: now, requestSeen = r.at("seen").bool() == true, verdict = "told") }
        val outgoing = s.at("outgoing").items().map { r -> person(r.at("f"), Relation.OUTGOING).copy(requestAt = r.at("at").long() ?: now, requestDue = r.at("due").long() ?: now, verdict = r.at("verdict").str().ifEmpty { "accept" }) }
        val groups = s.at("groups").items().map { g ->
            val id = g.at("id").str().ifEmpty { newId() }
            log(id, true)
            Group(id = id, name = g.at("name").str(), members = g.at("members").items().map { it.str() }, by = g.at("by").str(), created = g.at("created").long() ?: now, muted = g.at("muted").bool() == true, unread = g.at("unread").int() ?: 0, nextPingAt = g.at("nextPingAt").long() ?: (now + HOUR), awaiting = g.at("awaiting").bool() == true, holdUntil = g.at("holdUntil").long() ?: 0, seenTs = g.at("seenTs").long() ?: 0)
        }
        val me = s.at("me")
        val set = s.at("set")
        val d = Settings()
        val roll = s.at("lastRoll").str().split("-").mapNotNull { it.toIntOrNull() }
        val world = AccountData(
            people = friends + incoming + outgoing, groups = groups, links = pairs.toList(), messages = messages, memories = memories, plans = plans,
            lore = s.at("lore").items().map { Lore(ts = it.at("ts").long() ?: now, a = it.at("a").str(), b = it.at("b").str(), text = it.at("t").str().take(200), tell = it.at("tell").bool() == true) }, owned = s.at("owned").items().map { it.str() },
            prefs = Prefs(
                me = Profile(name = me.at("name").str(), username = me.at("username").str(), pronouns = me.at("pronouns").str(), bio = me.at("bio").str(), custom = me.at("custom").str(), avatar = picture(me.at("avatar").str()), hue = me.at("hue").int() ?: 0, deco = me.at("deco").str(), banner = me.at("banner").str(), bannerUrl = picture(me.at("bannerUrl").str()), plate = me.at("plate").str(), theme = me.at("theme").str(), fx = me.at("fx").str(), badges = me.at("badges").items().map { it.str() }, status = me.at("status").str(), statusSince = me.at("statusSince").long() ?: now, created = me.at("created").long() ?: now),
                settings = Settings(
                    model = set.at("model").str().ifEmpty { d.model }, customModel = set.at("customModel").str(), fallback = set.at("fallback").bool() ?: true, theme = set.at("theme").str(), wallpaper = set.at("wallpaper").bool() ?: true, motion = set.at("motion").bool() ?: true, compact = set.at("density").str() == "compact", scale = set.at("scale").int() ?: 100, sounds = set.at("sfx").bool() ?: true, vibration = set.at("vibes").bool() ?: true, notifications = set.at("notif").bool() ?: true,
                    dndQuiet = set.at("dndQuiet").bool() ?: true, dndPings = set.at("dndPings").bool() ?: false, pings = set.at("pings").bool() ?: true, pingMin = set.at("pingMin").int() ?: d.pingMin, pingMax = set.at("pingMax").int() ?: d.pingMax, typing = set.at("typing").bool() ?: true, showSearch = set.at("showSearch").bool() ?: true, showPins = set.at("showPins").bool() ?: true,
                ),
                lastRoll = if (roll.size == 3) "%04d-%02d-%02d".format(roll[0], roll[1], roll[2]) else "", lastLore = s.at("lastLore").long() ?: 0, recentEmoji = s.at("recent").items().map { it.str() }.take(32),
            ),
        )
        return Backup(
            version = o.at("version").str(), exportedAt = runCatching { Instant.parse(o.at("exportedAt").str()).toEpochMilli() }.getOrDefault(now), worlds = listOf(world),
            keys = o.at("keys")?.let { k -> ApiKeys(k.at("gemini").str(), k.at("klipy").str(), k.at("pexels").str(), k.at("unsplash").str()) },
        )
    }

    private fun picture(u: String) = if (u.startsWith("data:")) files.fromDataUrl(u) else u
}
