package app.nookdm.chat.engine

import android.content.Context
import app.nookdm.chat.data.NookJson
import app.nookdm.chat.data.Person
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random
import kotlinx.serialization.Serializable

@Serializable
data class Fingerprint(val device: String, val caps: String, val apos: Boolean, val wpm: Int, val laugh: String, val dbl: Boolean, val dot: Boolean, val u: Boolean)

@Serializable
data class Persona(
    val id: String, val cat: String, val age: Int, val ch: String, val job: String, val busy: String,
    val who: String, val voice: String, val bits: String, val ex: List<String>,
    val likes: String, val dislikes: String, val peeve: String, val take: String, val gap: String,
    val acts: List<String>, val live: String, val closed: Double, val pq: List<String>, val fp: Fingerprint,
)

@Serializable data class Country(val name: String, val lang: String, val tz: List<String>, val names: List<String>, val note: String, /** First names the way people there write them. */ val native: List<String> = emptyList())
@Serializable data class LifeEvent(val id: String, val note: String, val status: String, val days: Double)
@Serializable data class Track(val title: String, val by: String)
/** Something a friend might send a link to. All of it is invented, so no card points at a real person's work. */
@Serializable data class Share(val kind: String, val title: String, val by: String, val w: Int = 0)
@Serializable data class HolidayRule(val date: String, val name: String, val off: String, val seen: String)

@Serializable
data class WorldData(
    val countries: List<Country>, val jobs: Map<String, List<Double>>, val conditions: Map<String, String>, val events: List<LifeEvent>, val lore: List<String>,
    val retention: Map<String, String>, val names: List<String>, val words: Map<String, List<String>>, val smallCaps: Map<String, String>, val pronouns: List<String>,
    val bios: Map<String, List<String>>, val offDays: List<String>, val tracks: Map<String, List<Track>>, val holidays: List<HolidayRule>,
    val jokeNames: List<String>, val nameEmoji: Map<String, List<String>>, val statuses: Map<String, List<String>>, val shares: Map<String, List<Share>>,
    val arcs: List<Plot>, val dramas: List<String>, val meets: Map<String, List<String>>, val trips: List<String>, /** Per time zone: the coldest and warmest month, the day it is warmest and the share of wet days. */ val climate: Map<String, List<Double>>,
)

fun chance(p: Double): Boolean = Random.nextDouble() < p
fun between(a: Double, b: Double): Double = a + Random.nextDouble() * (b - a)
fun between(a: Long, b: Long): Long = between(a.toDouble(), b.toDouble()).toLong()
fun <T> List<T>.pick(): T = this[Random.nextInt(size)]
fun <T> List<T>.pick(r: Double): T = this[(r * size).toInt().coerceIn(0, size - 1)]

/** The same text always gives the same number from 0 to 1, on every phone. */
fun hash(s: String): Double {
    var h = 2166136261L.toInt()
    for (c in s) h = (h xor c.code) * 16777619
    h = h xor (h ushr 13)
    h *= 0x5bd1e995
    return (h xor (h ushr 15)).toUInt().toDouble() / 4294967296.0
}

/** Everything that ships with the app: personas, countries, holidays, invented songs. */
object World {
    lateinit var data: WorldData private set
    lateinit var personas: List<Persona> private set
    private var byId: Map<String, Persona> = emptyMap()

    fun load(context: Context) {
        if (byId.isNotEmpty()) return
        fun read(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }
        data = NookJson.decodeFromString(read("world.json"))
        personas = NookJson.decodeFromString(read("personas.json"))
        byId = personas.associateBy { it.id }
    }

    fun persona(id: String): Persona = byId[id] ?: personas.first()
    fun knows(id: String) = id in byId
    fun country(name: String): Country = data.countries.find { it.name == name } ?: data.countries.first()

    /** Invented songs, so a card never credits a real artist wrongly. */
    fun track(p: Person, seed: String): Track = data.tracks.getValue(persona(p.persona).cat).pick(hash(p.id + "trk" + seed))
    fun trackSeconds(t: Track) = 128 + (hash(t.title + t.by) * 140).toInt()
}

val Person.role: Persona get() = World.persona(persona)
/** The zone they are in. On a trip that is not the one they live in. */
fun Person.zoneAt(ts: Long): ZoneId = zoneOf(Own.trip(this, ts)?.tz ?: tz)
fun zoneOf(tz: String): ZoneId = runCatching { ZoneId.of(tz) }.getOrDefault(ZoneId.systemDefault())
fun Person.local(ts: Long): ZonedDateTime = Instant.ofEpochMilli(ts).atZone(zoneAt(ts))
fun Person.wpm(): Int = Math.round(role.fp.wpm * (.92 + hash(id + "wpm") * .16)).toInt()

private val BANNED = Regex("shadow|slay|gam(er|ing)|dark|wolf|killer|sniper|ninja|dragon|legend|phantom|reaper|savage|toxic|(^|[^a-z])pro([^a-z]|$)|xx|\\d{3,}", RegexOption.IGNORE_CASE)
fun tasteless(name: String) = BANNED.containsMatchIn(name)

fun cleanUsername(raw: String): String = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFKD)
    .replace(Regex("[^a-z0-9._]"), "").replace(Regex("\\.{2,}"), ".").trim('.').take(32)

data class Identity(val name: String, val username: String, val pronouns: String, val bio: String, val custom: String, /** Their real first name. */ val first: String)

/** Letters from the fancy fonts older versions used in names, turned back into plain ones. */
fun plainName(name: String): String {
    val back = World.data.smallCaps.entries.associate { it.value to it.key }
    val t = Normalizer.normalize(name, Normalizer.Form.NFKD).takeIf { name.codePoints().anyMatch { it in 0x1D400..0x1D7FF || it == 0x210E } } ?: name
    val caps = t.map { back[it.toString()] ?: it.toString() }.joinToString("")
    // One small capital can be a real letter somewhere, a word full of them is a font.
    return if (t.count { back.containsKey(it.toString()) } > 1) caps else t
}

/**
 * What somebody calls themselves in an app. Most people type their first name and stop there, some never change it
 * from their username, and a few have a joke nobody remembers the start of.
 */
fun displayName(p: Persona, country: Country, first: String, username: String): String {
    val big = first.replaceFirstChar { it.uppercase() }
    val x = Random.nextDouble()
    return when {
        x < .22 -> first
        x < .36 -> big
        // Written the way it is at home, if that is different.
        x < .52 -> if (country.native.isNotEmpty()) country.native.pick().let { if (chance(.4)) it.lowercase() else it } else if (chance(.5)) first else big
        x < .62 -> username
        x < .69 -> when (Random.nextInt(5)) { 0 -> first.take(1); 1 -> first.take(1).uppercase(); 2 -> "${first.take(1)}."; 3 -> "${first.take(1)}${('a'..'z').random()}"; else -> "$big ${('A'..'Z').random()}." }
        x < .77 -> when (Random.nextInt(4)) { 0 -> first.take(3); 1 -> first.take(2) + first[1]; 2 -> first + first.last(); else -> first.take(3) + "s" }
        x < .87 -> when (Random.nextInt(7)) { 0 -> "$first."; 1 -> "$first ˙"; 2 -> "⋆ $first"; 3 -> ".$first"; 4 -> "$first *"; 5 -> "~$first"; else -> "$first :)" }
        x < .94 -> when (Random.nextInt(4)) { 0 -> World.data.jokeNames.pick(); 1 -> "$first (real)"; 2 -> "not $first"; else -> World.data.words.getValue(p.cat).pick() }
        else -> "$first ${World.data.nameEmoji.getValue(p.cat).pick()}"
    }
}

/** A made up profile for when Gemini can't write one. */
fun localIdentity(p: Persona, country: Country): Identity {
    while (true) {
        val n = if (chance(.75)) country.names.pick() else World.data.names.pick()
        val words = World.data.words.getValue(p.cat)
        val w = words.pick()
        val w2 = words.filter { it != w }.pick()
        fun doubled(s: String) = if (s.length > 1 && s[s.length - 1] == s[s.length - 2] || s.endsWith("x")) s else s + s.last()
        val username = cleanUsername(
            when (Random.nextInt(9)) {
                0 -> "$n.$w"; 1 -> w + w2; 2 -> n + w; 3 -> "_" + doubled(n); 4 -> "$w.${n.take(2)}"; 5 -> "not$n"
                6 -> n.filter { it !in "aeiou" }.ifEmpty { n } + "_$w"; 7 -> "$n${Random.nextInt(1, 10)}${Random.nextInt(1, 10)}"; else -> "${w}y.$w2"
            },
        )
        if (username.length < 3 || tasteless(username)) continue
        return Identity(displayName(p, country, n, username), username, if (p.id == "femboy") "he/him" else World.data.pronouns.pick(), if (chance(.2)) "" else World.data.bios.getValue(p.cat).pick(), "", n)
    }
}

data class LifeRoll(val country: String, val tz: String, val bed: Double, val wake: Double, val cond: String, val memory: String, val attach: String, val typo: Double, val workdays: List<Int>, val gym: Int)

/** A complete hidden life, rolled once and then fixed. */
fun rollLife(p: Persona, countryName: String? = null): LifeRoll {
    val now = Instant.now()
    val mine = ZoneId.systemDefault().rules.getOffset(now)
    fun same(tz: String) = zoneOf(tz).rules.getOffset(now) == mine
    val all = World.data.countries
    val near = all.filter { c -> c.tz.any(::same) }
    val c = all.find { it.name == countryName } ?: (if (near.isNotEmpty() && chance(.4)) near else all).pick()
    val close = c.tz.filter(::same)
    val tz = if (close.isNotEmpty() && chance(.6)) close.pick() else c.tz.pick()
    val (bed, wake) = when {
        p.job == "night" -> between(8.0, 9.0) to between(15.0, 16.5)
        p.id == "insomniac" || chance(.1) -> between(4.5, 6.5).let { it to it + between(6.0, 8.0) }
        p.ch == "early" || p.job == "early" -> between(21.7, 23.0) to between(5.0, 6.0)
        p.ch == "late" -> between(24.7, 27.0) % 24 to if (p.job == "class" || p.job == "day") between(8.0, 9.0) else between(9.5, 11.5)
        else -> between(22.8, 24.4) % 24 to between(7.0, 8.3)
    }
    val typical = mapOf("overthinker" to "anxiety", "shysoft" to "anxiety", "nightnurse" to "burnout", "tiredstudent" to "burnout", "memer" to "adhd", "disaster" to "adhd")[p.id]
    return LifeRoll(
        country = c.name, tz = tz, bed = bed, wake = wake,
        cond = if (typical != null && chance(.65)) typical else if (chance(.28)) World.data.conditions.keys.toList().pick() else "",
        memory = listOf("sharp", "sharp", "normal", "normal", "normal", "scatter", "scatter").pick(), attach = listOf("clingy", "normal", "normal", "normal", "chill", "chill").pick(), typo = between(.02, .16),
        workdays = when (p.job) { "class" -> (1..5).filter { chance(.85) }; "day" -> (1..5).toList(); else -> (0..6).filter { chance(.65) } },
        gym = if (chance(.3)) between(7.0, 20.0).toInt() else -1,
    )
}
