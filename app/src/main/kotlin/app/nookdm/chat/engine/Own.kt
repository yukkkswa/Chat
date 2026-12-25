package app.nookdm.chat.engine

import app.nookdm.chat.data.DAY
import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.Person
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable data class ArcStep(val note: String, val status: String = "", val days: Double, val mood: Int = 0)
/** A longer story in somebody's life. [no] lists the kinds of job it doesn't fit. Which of the [ends] comes true is decided per person. */
@Serializable data class Plot(val id: String, val no: List<String> = emptyList(), val steps: List<ArcStep>, val ends: List<ArcStep>)

/** Where somebody is in a longer story. */
class Arc(val id: String, val step: ArcStep, val before: List<ArcStep>, val since: Long, val until: Long, val over: Boolean)
class Trip(val to: String, val tz: String, val why: String, val from: Long, val until: Long) { fun on(ts: Long) = ts in from until until }
class Weather(val kind: String, val temp: Int, val mood: Int)

/** Things Developer Mode can switch on in a friend's life, to see what they do. */
enum class Scene(val label: String) { ARC("Storyline"), TRIP("On a trip"), BIRTHDAY("Birthday"), SICK("Sick day"), STORM("Bad weather"), YESTERDAY("Bad yesterday"), FEUD("Fight with a friend") }

/**
 * What happens to a friend whether you write or not: longer stories, trips, birthdays and weather. Everything comes
 * from their ID and the date, so nothing is stored, it never matters how often the app wakes up, and two looks at the
 * same day always agree.
 */
object Own {
    /** Tests switch chance off with this. What Developer Mode turns on still happens. */
    var still = false

    private const val ARC_DAYS = 62.0
    private const val TRIP_DAYS = 84.0

    /** The start of the stretch of [length] days somebody is in. Everyone's begin on another day. */
    private fun stretch(id: String, what: String, length: Double, ts: Long): Pair<Long, Long> {
        val off = hash(id + what) * length
        val k = floor((ts / DAY.toDouble() + off) / length).toLong()
        return k to ((k * length - off) * DAY).toLong()
    }

    // ---------- longer stories ----------
    private fun plots(p: Person) = World.data.arcs.filter { p.role.job !in it.no }
    /** Everyone goes through the list in an order of their own, so nothing happens twice before everything else did. */
    private fun plotAt(p: Person, k: Long): Plot {
        val all = plots(p)
        fun common(a: Int, b: Int): Int = if (b == 0) a else common(b, a % b)
        val step = (1 until all.size).filter { common(it, all.size) == 1 }.pick(hash(p.id + "order"))
        return all[Math.floorMod((hash(p.id + "first") * all.size).toLong() + k * step, all.size.toLong()).toInt()]
    }

    fun arc(p: Person, ts: Long): Arc? {
        val (k, from) = stretch(p.id, "arc", ARC_DAYS, ts)
        val plot = plotAt(p, k)
        val end = plot.ends.pick(hash("${p.id}end$k"))
        if (!still && hash("${p.id}arc$k") > .2) {
            val steps = plot.steps + end
            val slow = .75 + hash("${p.id}slow$k") * .55
            var t = from + (hash("${p.id}when$k") * max(0.0, ARC_DAYS - steps.sumOf { it.days } * slow) * DAY).toLong()
            for ((i, s) in steps.withIndex()) {
                val until = t + (s.days * slow * DAY).toLong()
                if (ts in t until until) return Arc(plot.id, s, steps.take(i), t, until, i == steps.lastIndex)
                t = until
            }
        }
        return if (Dev.scene(p.id, Scene.ARC)) plot.steps.let { l -> Arc(plot.id, l[1], l.take(1), ts - HOUR, ts + 2 * DAY, false) } else null
    }

    // ---------- trips ----------
    /** The trip somebody is on, is about to take, or just came back from. */
    fun journey(p: Person, ts: Long): Trip? {
        val forced = Dev.scene(p.id, Scene.TRIP)
        if (still && !forced) return null
        val (k, start) = stretch(p.id, "trip", TRIP_DAYS, ts)
        val days = 3 + hash("${p.id}long$k") * 6
        val from = if (forced) ts - DAY else start + ((6 + hash("${p.id}go$k") * (TRIP_DAYS - 22)) * DAY).toLong()
        val until = from + (days * DAY).toLong()
        if (!forced && (hash("${p.id}trip$k") > .5 || ts < from - 4 * DAY || ts > until + 3 * DAY)) return null
        val now = Instant.ofEpochMilli(from)
        val home = zoneOf(p.tz).rules.getOffset(now).totalSeconds
        fun away(tz: String) = abs(zoneOf(tz).rules.getOffset(now).totalSeconds - home) / 3600.0
        val all = World.data.countries.filter { it.name != p.country && p.tz !in it.tz }
        // Most people don't fly around the world for four days.
        val near = all.filter { c -> c.tz.any { away(it) <= 3 } }
        val to = (if (near.isNotEmpty() && hash("${p.id}far$k") < .8) near else all).pick(hash("${p.id}to$k"))
        return Trip(to.name, to.tz.minBy(::away), World.data.trips.pick(hash("${p.id}why$k")), from, until)
    }
    fun trip(p: Person, ts: Long): Trip? = journey(p, ts)?.takeIf { it.on(ts) }

    // ---------- birthdays ----------
    fun birthday(p: Person): LocalDate = LocalDate.ofYearDay(2023, 1 + (hash(p.id + "bday") * 364.99).toInt())

    /** Telegram has a field for it, and not everyone fills it in. */
    fun showsBirthday(p: Person) = hash(p.id + "bdshow") < .6

    /** Days until their birthday: 0 today, -1 yesterday, or null when it's nowhere near. */
    fun birthdayIn(p: Person, ts: Long): Int? {
        if (Dev.scene(p.id, Scene.BIRTHDAY)) return 0
        if (still) return null
        val today = p.local(ts).toLocalDate()
        val b = birthday(p)
        return (-1..1).map { ChronoUnit.DAYS.between(today, b.withYear(today.year + it)).toInt() }.firstOrNull { it in -2..5 }
    }

    // ---------- weather ----------
    /** Believable weather for the place and season, made up on the phone. The same for everyone in one time zone. */
    fun weather(p: Person, ts: Long): Weather {
        val tz = trip(p, ts)?.tz ?: p.tz
        val date = Instant.ofEpochMilli(ts).atZone(zoneOf(tz)).toLocalDate()
        val (low, high, peak, wet) = World.data.climate[tz] ?: listOf(8.0, 24.0, 200.0, .3)
        val d = date.toEpochDay()
        // A few days in a row feel alike, and then it turns.
        val swing = (hash("$tz${d / 4}t") * .65 + hash("$tz${d}t") * .35 - .5) * 11
        val temp = ((low + high) / 2 + (high - low) / 2 * cos(2 * PI * (date.dayOfYear - peak) / 365.0) + swing).roundToInt()
        val r = hash("$tz${d}w")
        return when {
            Dev.scene(p.id, Scene.STORM) -> Weather("storm", temp, -5)
            r < wet * .12 && temp > 2 -> Weather("storm", temp, -4)
            r < wet -> if (temp <= 1) Weather("snow", temp, if (d % 2 == 0L) 3 else -1) else Weather("rain", temp, -3)
            temp >= 32 -> Weather("heat", temp, -2)
            r > .93 && temp < 14 -> Weather("fog", temp, -1)
            r > .72 -> Weather("grey", temp, -1)
            else -> Weather("clear", temp, if (temp in 14..28) 4 else 1)
        }
    }

    /**
     * The weather as a sentence. Whoever lives in the zone this phone is in could be compared with the real window,
     * so for them it's only the season.
     */
    fun weatherText(p: Person, ts: Long): String {
        val w = weather(p, ts)
        val tz = trip(p, ts)?.tz ?: p.tz
        val feel = when { w.temp <= 0 -> "freezing"; w.temp < 9 -> "cold"; w.temp < 17 -> "cool"; w.temp < 25 -> "mild"; w.temp < 31 -> "warm"; else -> "very hot" }
        if (tz == ZoneId.systemDefault().id && !Dev.scene(p.id, Scene.STORM)) return "It's $feel outside, the usual for the season."
        val deg = if (p.country == "the US") "${(w.temp * 1.8 + 32).roundToInt()}F" else "${w.temp} degrees"
        return when (w.kind) {
            "storm" -> "There's a storm outside, $deg."; "snow" -> "It's snowing outside, $deg."; "rain" -> "It's raining outside, $deg."; "heat" -> "It's far too hot today, $deg."
            "fog" -> "It's foggy and $feel outside, $deg."; "grey" -> "It's grey and $feel outside, $deg."; else -> "It's clear and $feel outside, $deg."
        }
    }
}

/** Two friends who fell out. [over] means they made up in the last days. */
class Feud(val a: String, val b: String, val text: String, val since: Long, val until: Long, val over: Boolean) { fun has(id: String) = id == a || id == b }
/** Something two friends do together. [at] is when it starts. */
class Meet(val a: String, val b: String, val what: String, val near: Boolean, val at: Long, val until: Long, val off: Boolean)

/** What goes on between friends who know each other. It works like [Own]: both of them, and the group, always tell the same story. */
object Circle {
    private const val FEUD_DAYS = 44.0
    private fun sorted(x: Person, y: Person) = if (x.id < y.id) x to y else y to x

    fun feud(x: Person, y: Person, ts: Long): Feud? {
        val (p, q) = sorted(x, y)
        val key = "${p.id}+${q.id}"
        val forced = Dev.scene(p.id, Scene.FEUD) || Dev.scene(q.id, Scene.FEUD)
        if (Own.still && !forced) return null
        val off = hash(key + "feud") * FEUD_DAYS
        val k = floor((ts / DAY.toDouble() + off) / FEUD_DAYS).toLong()
        val since = if (forced) ts - DAY else ((k * FEUD_DAYS - off + 1 + hash("$key$k") * (FEUD_DAYS - 14)) * DAY).toLong()
        val until = since + ((2 + hash("${key}long$k") * 5) * DAY).toLong()
        if (!forced && (hash("${key}fall$k") > .28 || ts < since || ts > until + 3 * DAY)) return null
        val (a, b) = if (hash("${key}who$k") < .5) p to q else q to p
        return Feud(a.id, b.id, World.data.dramas.pick(hash("${key}why$k")).replace("{a}", a.name).replace("{b}", b.name), since, until, ts >= until)
    }

    /** At most one thing a week, at an hour when both are free and awake. */
    fun meet(x: Person, y: Person, ts: Long): Meet? {
        if (Own.still) return null
        val (p, q) = sorted(x, y)
        val key = "${p.id}+${q.id}"
        for (w in (ts / DAY / 7).let { listOf(it, it - 1) }) {
            if (hash("${key}meet$w") > .2) continue
            val day = LocalDate.ofEpochDay(w * 7 + 2 + (hash("${key}day$w") * 5).toLong())
            val at = day.atStartOfDay(zoneOf(p.tz)).toInstant().toEpochMilli() + ((16 + hash("${key}hour$w") * 5) * HOUR).toLong()
            val until = at + 3 * HOUR
            if (ts < at - 3 * DAY || ts > until + 2 * DAY) continue
            if (listOf(p, q).any { Life.night(it, at) != null || Life.busy(it, at).isNotEmpty() || Own.trip(it, at) != null } || feud(p, q, at)?.over == false) continue
            val near = p.tz == q.tz && p.country == q.country
            return Meet(p.id, q.id, World.data.meets.getValue(if (near) "near" else "far").pick(hash("${key}what$w")), near, at, until, hash("${key}off$w") < .22)
        }
        return null
    }
}
