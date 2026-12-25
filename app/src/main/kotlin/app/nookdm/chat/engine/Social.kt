package app.nookdm.chat.engine

import app.nookdm.chat.data.DAY
import app.nookdm.chat.data.Group
import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.Lore
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Relation
import app.nookdm.chat.data.Repo
import app.nookdm.chat.data.SYS
import app.nookdm.chat.data.TIER_XP
import app.nookdm.chat.data.newId
import app.nookdm.chat.net.Gemini
import app.nookdm.chat.net.Photos
import app.nookdm.chat.net.at
import app.nookdm.chat.net.str
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.random.Random
import kotlinx.coroutines.CancellationException

/** The world moves on by itself: requests, life events, drama, new looks and the odd group chat. */
class Social(private val repo: Repo, private val gemini: Gemini, private val photos: Photos, private val engine: ChatEngine, private val signals: Signals) {
    private var rolling = false
    private fun now() = System.currentTimeMillis()

    /** Friends pick their own look. Rarer things show up less often. */
    private fun withLook(p: Person): Person = p.copy(
        deco = if (chance(.45)) Catalog.roll(Catalog.decos).id else "", banner = if (chance(.6)) Catalog.roll(Catalog.banners).id else "", plate = if (chance(.3)) Catalog.roll(Catalog.plates).id else "",
        theme = if (chance(.5)) Catalog.roll(Catalog.themes).id else "", fx = if (chance(.2)) Catalog.roll(Catalog.effects).id else "", badges = if (chance(.55)) List(1 + Random.nextInt(3)) { Catalog.roll(Catalog.badges).id }.distinct() else emptyList(),
    )

    /** Someone you haven't met yet, as long as there is anyone left. */
    private fun freshPersona(): Persona {
        val n = repo.people.value.values.groupingBy { it.persona }.eachCount()
        val low = World.personas.minOf { n[it.id] ?: 0 }
        return World.personas.filter { (n[it.id] ?: 0) == low }.pick()
    }

    private fun person(p: Persona, id: Identity, l: LifeRoll, relation: String): Person {
        val now = now()
        return withLook(
            Person(
                id = newId(), persona = p.id, relation = relation, name = id.name, username = id.username, pronouns = id.pronouns, bio = id.bio, custom = id.custom, hue = Random.nextInt(6),
                country = l.country, tz = l.tz, bed = l.bed, wake = l.wake, cond = l.cond, memory = l.memory, attach = l.attach, typo = l.typo, workdays = l.workdays, gym = l.gym,
                created = now - (between(60.0, 2600.0) * DAY).toLong(), moodTs = now, lookAt = now, customAt = now, picAt = now - (hash(id.username) * 20 * DAY).toLong(), bioAt = now - (hash(id.username + "bio") * 12 * DAY).toLong(), memAt = 8 + Random.nextInt(3), wantsPic = chance(.82),
            ),
        )
    }

    private suspend fun withPicture(p: Person): Person {
        if (p.avatar.isNotEmpty() || !p.wantsPic || !photos.ready) return p
        val x = try { photos.forPersona(p.role, repo.people.value.values.mapTo(HashSet()) { it.avatar }) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        return if (x == null) p else p.copy(avatar = x.url, credit = x.credit)
    }

    private suspend fun stranger(): Person {
        val p = freshPersona()
        val life = rollLife(p)
        val c = World.country(life.country)
        var id = localIdentity(p, c)
        if (repo.keys.value.gemini.isNotBlank()) try {
            val o = gemini.askJson(engine.prompts.identity(p, c, id.first))
            val un = cleanUsername(o.at("username").str())
            if (un.length > 2 && !tasteless(un) && repo.people.value.values.none { it.username == un }) id = Identity(if (id.name == id.username) un else id.name, un, o.at("pronouns").str().take(30), o.at("bio").str().take(190).replace(Regex("\\s*—\\s*"), ", "), o.at("custom").str().take(60), id.first)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { /* the built-in name list is fine */ }
        return withPicture(person(p, id, life, Relation.INCOMING))
    }

    /** Once a day: new requests, life events, quiet days and slow changes. */
    suspend fun dailyRoll() {
        val today = LocalDate.now().toString()
        if (rolling || repo.prefs.value.lastRoll == today) return
        rolling = true
        try {
            val since = runCatching { ChronoUnit.DAYS.between(LocalDate.parse(repo.prefs.value.lastRoll), LocalDate.now()).toInt() }.getOrDefault(1).coerceIn(1, 30)
            repo.editPrefs { it.copy(lastRoll = today) }
            val now = now()
            val alone = repo.friends.isEmpty() && repo.incoming.isEmpty()
            val x = Random.nextDouble()
            val n = if (alone) (if (x < .4) 2 else 1) else if (x < .3) 0 else if (x < .75) 1 else 2
            for (i in 0 until n) {
                val s = stranger()
                val knows = if (repo.friends.isNotEmpty() && chance(.42)) repo.friends.shuffled().take(if (chance(.35)) 2 else 1).map { it.id } else emptyList()
                repo.addPerson(s.copy(knows = knows, requestAt = now() + if (i > 0) between(HOUR, 7 * HOUR) else 0))
            }
            restyle(now)
            for (f in repo.friends) {
                val quiet = quietDays(f, now)
                val pic = if (f.avatar.isEmpty()) withPicture(f) else f
                repo.editPerson(f.id) { p ->
                    var q = p.copy(avatar = p.avatar.ifEmpty { pic.avatar }, credit = p.credit.ifEmpty { pic.credit })
                    q = q.copy(xp = drift(q, quiet, since))
                    if (Life.event(p, now) == null && chance(coldRisk(p, now))) q = q.copy(eventId = "sick", eventUntil = now + between(2 * DAY, 4 * DAY))
                    else if (Life.event(p, now) == null && chance(.13)) World.data.events.pick().let { e -> q = q.copy(eventId = e.id, eventUntil = now + (e.days * DAY * between(.6, 1.3)).toLong()) }
                    if (Life.offDay(p, now) == null && chance(.06)) q = q.copy(offWhy = World.data.offDays.pick(), offUntil = now + between(8 * HOUR, 30 * HOUR))
                    evolve(q, now)
                }
            }
            if (repo.friends.size > 2 && chance(.12)) repo.link(repo.friends.shuffled().take(2).map { it.id })
            if (chance(.05)) inviteToGroup()
            repo.dropOld(now)
        } finally { rolling = false }
    }

    /** How long you haven't written to somebody. */
    suspend fun quietDays(p: Person, now: Long): Int = ((now - maxOf(p.since, repo.db.messages().lastMine(p.id) ?: 0)) / DAY).toInt().coerceAtLeast(0)

    /** Colds go round in the cold months, and between friends in one place. */
    private fun coldRisk(p: Person, now: Long) = .006 + (if (Own.weather(p, now).temp < 9) .014 else .0) + if (repo.mutuals(p).any { it.tz == p.tz && Life.event(it, now)?.id == "sick" }) .1 else .0

    /** Custom statuses change a couple of times a day, by whatever is going on with someone. Nobody edits theirs while asleep. */
    suspend fun rotate() {
        val now = now()
        for (f in repo.friends) if (now - f.customAt > (3 + hash("${f.id}${f.customAt}") * 13) * HOUR && Life.sleep(f, now) != Sleep.ASLEEP) repo.editPerson(f.id) { it.copy(customAt = now, custom = Life.custom(it, now)) }
    }

    /** Profiles drift the way real ones do: a new look every few weeks. */
    private fun evolve(p: Person, now: Long): Person {
        var q = p.copy(name = plainName(p.name))
        if (now - p.lookAt > (12 + hash("${p.id}${p.lookAt}") * 22) * DAY) {
            val new = withLook(p)
            q = q.copy(lookAt = now)
            for (k in listOf("banner", "deco", "theme", "fx", "plate").shuffled().take(1 + Random.nextInt(2))) q = when (k) {
                "banner" -> if (new.banner.isEmpty()) q else q.copy(banner = new.banner, bannerUrl = "")
                "deco" -> if (new.deco.isEmpty()) q else q.copy(deco = new.deco)
                "theme" -> if (new.theme.isEmpty()) q else q.copy(theme = new.theme)
                "fx" -> if (new.fx.isEmpty()) q else q.copy(fx = new.fx)
                else -> if (new.plate.isEmpty()) q else q.copy(plate = new.plate)
            }
        }
        return q
    }

    /** How many days somebody keeps a picture and a bio. A few people never touch theirs. */
    fun picDays(p: Person): Int = hash(p.id + "pic").let { if (it < .15 || !p.wantsPic) 0 else (16 + it * 60).toInt() }
    fun bioDays(p: Person): Int = hash(p.id + "bio").let { if (it < .15) 0 else (7 + it * 35).toInt() }

    /** New pictures and bios, a few a day at most, so it's one friend at a time and never all of them. */
    private suspend fun restyle(now: Long) {
        // Friends from before 3.4 have no date yet. They get one in the past, so the first change isn't weeks away.
        for (f in repo.friends) if (f.picAt == 0L || f.bioAt == 0L) repo.editPerson(f.id) { it.copy(picAt = if (it.picAt > 0) it.picAt else now - (hash(it.id + "p0") * picDays(it) * DAY).toLong(), bioAt = if (it.bioAt > 0) it.bioAt else now - (hash(it.id + "b0") * bioDays(it) * DAY).toLong()) }
        val live = repo.friends.filter { !it.blocked }.shuffled()
        for (f in live.filter { picDays(it) > 0 && now - it.picAt > picDays(it) * DAY }.take(2)) newPicture(f.id)
        for (f in live.filter { bioDays(it) > 0 && now - it.bioAt > bioDays(it) * DAY }.take(3)) newBio(f.id)
    }

    /** False when no photo service is set up or nothing new was found. The old picture stays then. */
    private suspend fun newPicture(id: String): Boolean {
        val p = repo.friend(id) ?: return false
        if (!photos.ready) return false
        val x = try { photos.forPersona(p.role, repo.people.value.values.mapTo(HashSet()) { it.avatar }) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (x == null || x.url == p.avatar) return false
        repo.editPerson(id) { it.copy(avatar = x.url, credit = x.credit, picAt = now()) }
        return true
    }

    private suspend fun newBio(id: String) {
        val p = repo.friend(id) ?: return
        var bio = World.data.bios.getValue(p.role.cat).filter { it != p.bio }.pick()
        if (chance(.1)) bio = ""
        else if (repo.keys.value.gemini.isNotBlank()) try {
            val t = gemini.askJson(engine.prompts.bio(p, now()), 512, Gemini.LITE).at("bio").str().trim()
            if (t.isNotEmpty() && t.length <= 120 && !HEAVY.containsMatchIn(t)) bio = fingerprint(p, cleanBubble(p, t), now())
        } catch (e: CancellationException) { throw e } catch (e: Exception) { /* the built-in one is fine */ }
        repo.editPerson(id) { it.copy(bio = bio, bioAt = now()) }
    }

    /** Developer Mode. Returns what to tell the person. */
    suspend fun forceLook(id: String): String {
        val p = repo.friend(id) ?: return "This friend is gone"
        val pic = newPicture(id); newBio(id)
        return if (pic) "${p.shown} has a new picture and bio" else if (photos.ready) "${p.shown} has a new bio. No new picture was found" else "${p.shown} has a new bio. Pictures need a Pexels or Unsplash key"
    }

    /** Something small that happened between two friends who know each other. */
    suspend fun rollLore(force: Boolean = false): Lore? {
        val now = now()
        if (!force && now - repo.prefs.value.lastLore < 9 * HOUR) return null
        val l = repo.links.value.filter { repo.friend(it.a) != null && repo.friend(it.b) != null }.randomOrNull() ?: return null
        repo.editPrefs { it.copy(lastLore = now) }
        val (a, b) = listOf(repo.friend(l.a)!!, repo.friend(l.b)!!).shuffled()
        var t = World.data.lore.pick().replace("{a}", a.name).replace("{b}", b.name)
        if (repo.keys.value.gemini.isNotBlank() && chance(.6)) try {
            val o = gemini.askJson("Two fictional adult friends: ${a.name} (${a.role.who}) and ${b.name} (${b.role.who}). Invent one small believable thing that happened between them today: a shared game, a petty argument, a favour, a funny mix-up. Harmless, specific, under 110 characters, past tense, use both names, no em dash. Return {\"t\": \"...\"}.", 512, Gemini.LITE)
            o.at("t").str().take(180).let { if (it.isNotEmpty()) t = it }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { /* the built-in one is fine */ }
        return Lore(ts = now, a = a.id, b = b.id, text = t).also { repo.addLore(it) }
    }

    // ---------- requests ----------
    fun openRequests(now: Long) = repo.incoming.filter { it.requestAt <= now }.sortedByDescending { it.requestAt }

    suspend fun accept(id: String) { val p = repo.person(id)?.takeIf { it.relation == Relation.INCOMING } ?: return; befriend(p, false); signals.sound("claim") }

    /** Also removes a request you sent. */
    suspend fun drop(id: String) { if (repo.person(id)?.relation.let { it == Relation.INCOMING || it == Relation.OUTGOING }) repo.removePerson(id) }

    /** Returns whether it was sent, and what to tell you. */
    suspend fun request(raw: String): Pair<Boolean, String> {
        val un = cleanUsername(raw.trim().removePrefix("@"))
        val now = now()
        if (un.length < 2) return false to "Usernames only have lowercase letters, numbers, periods and underscores."
        if (un == repo.me.username) return false to "That's you."
        repo.friends.find { it.username == un }?.let { return false to "You're already friends with ${it.shown}." }
        if (repo.outgoing.any { it.username == un }) return false to "You already sent that one. It's in Pending."
        openRequests(now).find { it.username == un }?.let { accept(it.id); return true to "${it.name} had already added you, so you're friends now." }
        val p = freshPersona()
        val life = rollLife(p)
        val id = localIdentity(p, World.country(life.country))
        val first = un.split(Regex("[._\\d]+")).find { it.length > 2 }
        val x = Random.nextDouble()
        val s = person(p, id.copy(username = un, name = if (first != null && chance(.75)) first.take(24) else id.name), life, Relation.OUTGOING)
        repo.addPerson(s.copy(requestAt = now, requestDue = Life.answerTime(s, now), verdict = if (x < p.closed * .38) "ignore" else if (x < p.closed * .5) "decline" else "accept", knows = if (repo.friends.isNotEmpty() && chance(.18)) listOf(repo.friends.pick().id) else emptyList()))
        return true to "Friend request sent to $un."
    }

    /** People answer your requests on their own time, and new ones get announced when they arrive. */
    suspend fun settleRequests() {
        val now = now()
        for (p in repo.outgoing.filter { it.requestDue <= now && it.verdict != "ignore" }) {
            if (p.verdict == "decline") { repo.removePerson(p.id); continue } // like the real thing, nobody tells you
            befriend(withPicture(p), true)
            alert(p, "accepted your friend request", p.id)
        }
        for (p in repo.incoming.filter { it.requestAt <= now && it.verdict != "told" }) {
            repo.editPerson(p.id) { it.copy(verdict = "told") }
            alert(p, "sent you a friend request", "")
        }
    }
    private fun alert(p: Person, text: String, chatId: String) = signals.alert(chatId, p, p.name, text, repo.me.status == "dnd" && repo.settings.dndQuiet)

    private suspend fun befriend(s: Person, asked: Boolean) {
        val now = now()
        val wakes = if (Life.sleep(s, now) == Sleep.ASLEEP) Life.wakeTime(s, now) + between(2 * MINUTE, 30 * MINUTE) else 0
        // Someone who accepted your request may well wait for you to say something first.
        val waits = asked && chance(.6)
        val knows = s.knows.filter { repo.friend(it) != null }
        val f = s.copy(relation = Relation.FRIEND, since = now, asked = asked, intro = knows.firstOrNull() ?: "", greeted = waits, verdict = "", requestSeen = true, onlineUntil = if (wakes > 0) 0 else now + 8 * MINUTE)
        repo.addPerson(f.copy(nextPingAt = if (waits) engine.rollPing(f, now) else if (wakes > 0) wakes else now + if (asked) between(40_000, 5 * MINUTE) else between(12_000, 55_000)))
        for (k in knows) repo.link(listOf(f.id, k))
    }

    // ---------- group chats ----------
    suspend fun newGroup(name: String, ids: List<String>, by: String): Group {
        val now = now()
        val g = Group(newId(), name.trim().take(40).ifEmpty { "group" }, ids, by, now)
        repo.addGroup(g.copy(nextPingAt = engine.rollPing(g, now)))
        repo.link(ids)
        repo.addMessage(Message(newId(), g.id, SYS, if (by.isEmpty()) "You created the group." else "${repo.friend(by)?.name} added you to the group.", now))
        return g
    }

    /** Very rarely, a friend puts you in a chat with one or two people you both know. */
    suspend fun inviteToGroup(force: Boolean = false): Group? {
        val host = repo.friends.filter { (force || it.tier >= 1) && !it.blocked && repo.mutuals(it).any { m -> !m.blocked } }.randomOrNull() ?: return null
        val ids = listOf(host.id) + repo.mutuals(host).filter { !it.blocked }.shuffled().take(1 + Random.nextInt(2)).map { it.id }
        if (!force && repo.groups.value.values.any { it.members.toSet() == ids.toSet() }) return null
        val name = listOf("the group", "gc (real)", "no plans club", "3am council", "soup enjoyers", "do not add ${World.data.names.pick()}", "idk what to call this", "table for ${ids.size + 1}").pick()
        val g = newGroup(name, ids, host.id)
        repo.editGroup(g.id) { it.copy(unread = 1, nextPingAt = now() + between(20_000, 90_000)) }
        signals.alert(g.id, host, name, "${host.name} added you to a group", repo.me.status == "dnd" && repo.settings.dndQuiet)
        return g
    }

    // ---------- Developer Mode ----------
    /** Two friends who know each other, so that something can happen between them. */
    private suspend fun acquaint(): Boolean {
        val l = repo.friends.filter { !it.blocked }.shuffled()
        if (l.size < 2) return false
        if (repo.links.value.none { repo.friend(it.a)?.blocked == false && repo.friend(it.b)?.blocked == false }) repo.link(l.take(2).map { it.id })
        return true
    }
    suspend fun forceRequest(): Person { val p = stranger().copy(requestAt = now()); repo.addPerson(p); settleRequests(); return p }
    /** Accepts the oldest request you sent. Returns who it was. */
    suspend fun forceAccept(): Person? {
        val p = repo.outgoing.minByOrNull { it.requestAt } ?: return null
        repo.editPerson(p.id) { it.copy(verdict = "accept", requestDue = now()) }
        settleRequests()
        return p
    }
    suspend fun forceGroup(): Group? = if (acquaint()) inviteToGroup(true) else null
    suspend fun forceDrama(): Lore? { if (!acquaint()) return null; val l = rollLore(true) ?: return null; engine.force(l.a, Force.GOSSIP, l); return l }

    /** With the boost on, several friends get something to say within minutes of the app closing. It is saved, so it works even if Android ends the app. */
    suspend fun boost() {
        val b = Dev.boost
        if (b <= 1) return
        val now = now()
        repo.friends.filter { !it.blocked }.shuffled().take(b).forEachIndexed { i, f -> repo.editPerson(f.id) { it.copy(nextPingAt = minOf(it.nextPingAt, now + (i + 1) * MINUTE + between(0, 2 * MINUTE)), pings = 0) } }
    }

    // ---------- gifts, blocking, leaving ----------
    suspend fun gift(id: String, item: Item) {
        repo.editPerson(id) { p -> wear(p, item).copy(lookAt = now()) }
        engine.send(id, given = Media(Media.GIFT, kind = item.kind, title = item.id))
    }

    private fun wear(p: Person, i: Item): Person = when (i.kind) {
        Catalog.DECO -> p.copy(deco = i.id); Catalog.BANNER -> p.copy(banner = i.id, bannerUrl = ""); Catalog.PLATE -> p.copy(plate = i.id); Catalog.THEME -> p.copy(theme = i.id); Catalog.FX -> p.copy(fx = i.id)
        else -> p.copy(badges = (p.badges + i.id).distinct())
    }

    suspend fun block(id: String, on: Boolean) {
        if (on) engine.stop(id)
        val p = repo.editPerson(id) { it.copy(blocked = on, awaiting = false, holdUntil = 0) } ?: return
        if (!on) repo.editPerson(id) { it.copy(nextPingAt = max(p.nextPingAt, now() + HOUR)) }
    }

    suspend fun unfriend(id: String) {
        engine.stop(id)
        for (g in repo.groups.value.values.filter { id in it.members }) {
            if (g.members.size <= 1) { engine.stop(g.id); repo.removeGroup(g.id) }
            else { repo.editGroup(g.id) { it.copy(members = it.members - id) }; repo.addMessage(Message(newId(), g.id, SYS, "${repo.friend(id)?.name} left the group.", now())) }
        }
        repo.removePerson(id)
    }

    suspend fun leave(id: String) { engine.stop(id); repo.removeGroup(id) }

    /** The next moment anything could happen, so the phone can be woken for exactly that. */
    fun nextDue(now: Long): Long? {
        val s = repo.settings
        val key = repo.keys.value.gemini.isNotBlank()
        val dnd = repo.me.status == "dnd" && !s.dndPings
        val chats = if (!key) emptyList() else repo.chats().mapNotNull { c ->
            when {
                c is Person && c.blocked -> null
                c.awaiting -> max(c.holdUntil, now)
                c is Person && !c.greeted -> c.nextPingAt
                s.pings && c.pings < 3 && (!dnd || (c as? Person)?.attach == "clingy") -> c.nextPingAt
                else -> null
            }
        }
        return (chats + repo.incoming.filter { it.requestAt > now }.map { it.requestAt } + repo.outgoing.filter { it.verdict != "ignore" }.map { it.requestDue }).minOrNull()
    }
}

/** From this many quiet days on, people slowly drift apart. */
const val DRIFT_AFTER = 6

/**
 * The points left after [quiet] days without a word from you, when the last look was [days] days ago. It's slow, about
 * one in a hundred a day, and somebody you know never turns back into a stranger.
 */
fun drift(p: Person, quiet: Int, days: Int): Int {
    val n = minOf(days, quiet - DRIFT_AFTER + 1)
    if (n <= 0 || p.blocked || p.xp <= TIER_XP[1]) return p.xp
    val rate = .01 * (mapOf("clingy" to 1.3, "chill" to .6)[p.attach] ?: 1.0)
    return maxOf(TIER_XP[1], p.xp - Math.ceil(p.xp * rate * n).toInt())
}
