package app.nookdm.chat.engine

import app.nookdm.chat.data.DAY
import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.TIER_XP
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

enum class Sleep(val label: String) { AWAKE("Awake"), SLEEPY("Half asleep"), ASLEEP("Deep sleep") }

data class Holiday(val name: String, val off: Boolean)

/** A live activity, for example "Playing Geometry Dash". */
data class Rich(val verb: String, val name: String, val since: Long, val track: Track? = null, val at: Int = 0, val seconds: Int = 0) {
    fun line(now: Long): String = "$verb $name — " + (track?.title ?: span(now - since))
}

data class Presence(val status: String, val text: String = "", val rich: Rich? = null) {
    fun line(now: Long): String = rich?.line(now) ?: text
}

/** One piece of a normal day. Hours can run past 24 when it ends after midnight. */
data class Block(val from: Double, val to: Double, val what: String)

fun span(ms: Long): String { val m = max(1, ms / MINUTE); return if (m < 60) "${m}m" else "${m / 60}h" + if (m % 60 > 0) " ${m % 60}m" else "" }
val STATUS_NAME = mapOf("online" to "Online", "idle" to "Idle", "dnd" to "Do Not Disturb", "offline" to "Offline")

fun tierOf(xp: Int): Int = TIER_XP.count { xp >= it } - 1
val Person.tier: Int get() = tierOf(xp)

/** Sleep, routine, mood and presence. All of it follows the friend's own clock and works the same with the app closed. */
object Life {
    /** Hours until a mood has mostly gone. Bad ones stay longer than good ones. */
    const val SOUR = 28.0
    const val SWEET = 16.0
    private val ALWAYS_ON = setOf("nightnurse", "nightbus", "latenight")

    /** Milliseconds of local wall clock time, as if the zone were UTC. */
    private fun localMs(p: Person, ts: Long) = ts + p.zoneAt(ts).rules.getOffset(java.time.Instant.ofEpochMilli(ts)).totalSeconds * 1000L
    fun hour(p: Person, ts: Long): Double = localMs(p, ts).mod(DAY) / HOUR.toDouble()
    /** 0 is Sunday. */
    fun day(p: Person, ts: Long): Int = weekday(Math.floorDiv(localMs(p, ts), DAY))
    private fun weekday(epochDay: Long) = Math.floorMod(epochDay + 4, 7L).toInt()

    class Night(val at: Double, val bed: Double, val wake: Double)

    /** The position inside the friend's night. Nights are counted from local noon, so they never split. */
    fun night(p: Person, ts: Long): Night? {
        val l = localMs(p, ts) - 12 * HOUR
        val n = Math.floorDiv(l, DAY)
        val x = (l - n * DAY) / HOUR.toDouble()
        for (k in 0..1) {
            val key = n - k
            val late = if (weekday(key) in listOf(5, 6)) .9 else 0.0
            val len = ((p.wake - p.bed + 48) % 24).let { if (it == 0.0) 8.0 else it }
            val bed = (p.bed + 12) % 24 + (hash("${p.id}b$key") - .5) * 1.4 + late
            val wake = bed + len + (hash("${p.id}w$key") - .5) * .9
            val at = x + 24 * k
            if (at >= bed - 1.2 && at < wake + .5) return Night(at, bed, wake)
        }
        return null
    }

    private fun clockAsleep(p: Person, ts: Long) = night(p, ts)?.let { it.at >= it.bed && it.at < it.wake } ?: false

    fun sleep(p: Person, ts: Long): Sleep {
        if (Dev.awake) return Sleep.AWAKE
        if (ts < p.wokenUntil) return Sleep.SLEEPY
        if (ts < p.gnUntil) return Sleep.ASLEEP
        val n = night(p, ts) ?: return Sleep.AWAKE
        if (n.at >= n.bed && n.at < n.wake) return if (ts < p.onlineUntil && n.at < n.bed + .7) Sleep.SLEEPY else Sleep.ASLEEP
        return Sleep.SLEEPY
    }

    /** When they next wake up, from inside a night or shortly before one. */
    fun wakeTime(p: Person, ts: Long): Long {
        var t = ts
        val step = 10 * MINUTE
        var i = 0
        while (i++ < 36 && !clockAsleep(p, t)) t += step
        if (!clockAsleep(p, t)) return ts + 7 * HOUR
        i = 0
        while (i++ < 130 && clockAsleep(p, t)) t += step
        return t
    }

    fun event(p: Person, ts: Long): LifeEvent? = (if (Dev.scene(p.id, Scene.SICK)) "sick" else if (p.eventUntil > ts) p.eventId else null)?.let { id -> World.data.events.find { it.id == id } }

    /** What yesterday left behind: a bad day or a bad talk isn't gone after one night. */
    fun hangover(p: Person, ts: Long): String? {
        if (offDay(p, ts) != null) return null
        if (p.offWhy.isNotEmpty() && ts - p.offUntil in 0 until 30 * HOUR || Dev.scene(p.id, Scene.YESTERDAY)) return "Yesterday was rough: ${p.offWhy.ifEmpty { World.data.offDays[0] }}"
        val sour = p.mood < 42 && ts - p.moodTs in 5 * HOUR until 34 * HOUR && Math.floorDiv(localMs(p, ts) - 4 * HOUR, DAY) > Math.floorDiv(localMs(p, p.moodTs) - 4 * HOUR, DAY)
        return if (sour) "Your last talk with the person you're texting left a bad taste, and you slept on it" else null
    }
    fun offDay(p: Person, ts: Long): String? = p.offWhy.takeIf { it.isNotEmpty() && p.offUntil > ts }

    fun holiday(p: Person, ts: Long): Holiday? {
        val d = p.local(ts)
        fun listed(l: String) = when { l == "*" || l == "all" -> true; l.startsWith("!") -> p.country !in l.drop(1).split(","); else -> p.country in l.split(",") }
        if (p.country == "the US" && d.monthValue == 11 && d.dayOfWeek.value == 4 && (d.dayOfMonth + 6) / 7 == 4) return Holiday("Thanksgiving", true)
        val h = World.data.holidays.find { it.date == "${d.monthValue}-${d.dayOfMonth}" } ?: return null
        val off = h.off.isNotEmpty() && listed(h.off)
        return if (off || h.seen.isNotEmpty() && listed(h.seen)) Holiday(h.name, off) else null
    }

    /** What they are tied up with right now, or an empty string. */
    fun busy(p: Person, ts: Long): String {
        if (Dev.awake) return ""
        val job = p.role
        val (from, to) = World.data.jobs.getValue(job.job)
        val h = hour(p, ts)
        val d = day(p, ts)
        val e = event(p, ts)?.id
        Own.trip(p, ts)?.let { t -> return if (ts - t.from < 5 * HOUR && !Dev.scene(p.id, Scene.TRIP)) "on the way to ${t.to}" else if (t.until - ts < 4 * HOUR) "on the way home" else "" }
        if (e == "sick" || holiday(p, ts)?.off == true && p.persona !in ALWAYS_ON) return ""
        if (d in p.workdays && h >= from && h < to) return job.busy
        if (to > 24 && (d + 6) % 7 in p.workdays && h + 24 < to) return job.busy
        if (e == "crunch" && h >= 18 && h < 21.5) return "studying".takeIf { job.job == "class" } ?: "finishing something for a deadline"
        if (p.gym >= 0 && d % 2 == 1 && h >= p.gym && h < p.gym + 1.2) return "at the gym"
        return ""
    }

    /** The regular week, Sunday first. [busy] follows the same rules, so what you see is what they do. */
    fun week(p: Person): List<List<Block>> = (0..6).map { d ->
        val (from, to) = World.data.jobs.getValue(p.role.job)
        buildList {
            if (d in p.workdays) add(Block(from, to, p.role.busy))
            if (p.gym >= 0 && d % 2 == 1 && !(d in p.workdays && p.gym >= from && p.gym < to)) add(Block(p.gym.toDouble(), p.gym + 1.2, "at the gym"))
        }.sortedBy { it.from }
    }

    fun mood(p: Person, ts: Long): Double {
        Dev.mood(p.id)?.let { return it }
        val e = event(p, ts)
        val m = 60 + (p.mood - 60) * exp(-(ts - p.moodTs).coerceAtLeast(0) / ((if (p.mood < 60) SOUR else SWEET) * HOUR))
        val b = Own.birthdayIn(p, ts)
        return (m + (if (e == null) 0 else if (e.id == "good") 12 else -8) + (Own.arc(p, ts)?.step?.mood ?: 0) + (if (Own.still) 0 else Own.weather(p, ts).mood) + (if (b == 0) 9 else 0) + (if (Own.trip(p, ts) != null) 8 else 0) - (if (hangover(p, ts) != null) 9 else 0) - (if (offDay(p, ts) != null) 22 else 0) + (if (holiday(p, ts)?.off == true) 6 else 0)).coerceIn(0.0, 100.0)
    }

    fun energy(p: Person, ts: Long): Int {
        Dev.energy(p.id)?.let { return it }
        val s = sleep(p, ts)
        if (s == Sleep.ASLEEP) return 6
        val awake = (hour(p, ts) - p.wake % 24 + 24) % 24
        var e = 78 - hash("${p.id}debt${Math.floorDiv(localMs(p, ts), DAY)}") * 26 - max(0.0, awake - 9) * 4 - (if (awake > 5 && awake < 8) 8 else 0) + (mood(p, ts) - 60) * .3
        if (s == Sleep.SLEEPY) e -= 28
        if (event(p, ts)?.id == "sick") e -= 32
        if (hangover(p, ts) != null) e -= 7
        if (p.cond == "burnout" || p.cond == "fatigue") e -= 14
        if (offDay(p, ts) != null) e -= 14
        if (busy(p, ts).isNotEmpty()) e -= 6
        if (holiday(p, ts)?.off == true || day(p, ts) in listOf(0, 6)) e += 5
        return e.coerceIn(4.0, 100.0).roundToInt()
    }

    fun presence(p: Person, now: Long): Presence {
        val s = sleep(p, now)
        val slot = now / (25 * MINUTE)
        val r = hash("${p.id}$slot")
        if (s == Sleep.ASLEEP) return Presence(if (r < .08) "idle" else "offline")
        val cutOff = p.afkWhy == "battery" || p.afkWhy == "wifi"
        if (now < p.afkUntil && !Dev.awake) return if (cutOff) Presence("offline") else Presence("idle", "brb")
        val b = busy(p, now)
        val ev = event(p, now)
        var status = when {
            s == Sleep.SLEEPY -> if (r < .35) "online" else if (r < .8) "idle" else "offline"
            b.isNotEmpty() -> if (r < .3) "online" else if (r < .55) "idle" else if (r < .8) "dnd" else "offline"
            else -> if (r < .62) "online" else if (r < .8) "idle" else if (r < .87) "dnd" else "offline"
        }
        if (now < p.onlineUntil && status != "dnd" || Dev.awake) status = "online"
        if (status == "offline") return Presence(status)
        var rich: Rich? = null
        if (b.isEmpty()) {
            val long = 95 * MINUTE
            val off = (hash(p.id + "off") * long).toLong()
            val k = (now + off) / long
            val start = k * long - off
            val pickAct = hash("${p.id}rp$k")
            val len = (.35 + hash("${p.id}len$k") * .65) * long
            if (pickAct < .55 && now - start < len) {
                val (verb, name) = p.role.live.split("|").pick(pickAct / .55).split(":", limit = 2)
                if (name == "Spotify") {
                    // Songs change every few minutes while the session goes on.
                    val n = (now - start) / (200 * 1000L)
                    val t = World.track(p, "${n + k}")
                    val secs = World.trackSeconds(t)
                    rich = Rich("Listening to", name, start, t, (((now - start) / 1000) % secs).toInt(), secs)
                } else rich = Rich(mapOf("p" to "Playing", "l" to "Listening to", "w" to "Watching").getValue(verb), name, start)
            }
        }
        // A custom status can be left empty, and then there is nothing under the name.
        val text = when {
            b.isNotEmpty() -> b.replaceFirstChar { it.uppercase() }
            ev != null && hash("${p.id}e${slot / 8}") < .55 -> ev.status
            Own.birthdayIn(p, now) == 0 && hash("${p.id}bd") < .6 -> "it's my birthday"
            Own.trip(p, now)?.let { hash("${p.id}t${slot / 8}") < .5 } == true -> "in ${Own.trip(p, now)?.to}"
            Own.arc(p, now)?.step?.status?.isNotEmpty() == true && hash("${p.id}a${slot / 8}") < .35 -> Own.arc(p, now)?.step?.status.orEmpty()
            p.custom.isNotEmpty() -> p.custom
            else -> ""
        }
        return Presence(status, text, rich)
    }
    private val OUT = listOf("class", "shift", "work", "at the", "on set")

    /** A few throwaway words for how they are right now, or nothing. */
    fun custom(p: Person, now: Long): String {
        val s = World.data.statuses
        val h = hour(p, now)
        fun from(k: String) = s.getValue(k).pick()
        val doing = p.role.acts.filter { a -> OUT.none { it in a } }
        return when {
            sleep(p, now) != Sleep.AWAKE || energy(p, now) < 28 -> if (chance(.3)) "" else from(if (h < 4 && chance(.5)) "night" else "tired")
            chance(.3) -> ""
            mood(p, now) < 42 -> from("low")
            busy(p, now).isNotEmpty() -> from("busy")
            h >= 5 && h < 10 && chance(.5) -> from("morning")
            (h >= 23 || h < 4) && chance(.5) -> from("night")
            chance(.22) -> from("lyrics")
            mood(p, now) > 72 && chance(.5) -> from("good")
            doing.isNotEmpty() && chance(.45) -> doing.pick()
            else -> from("bored")
        }
    }

    /** When a stranger gets round to answering a friend request. Closed off people take their time. */
    fun answerTime(p: Person, from: Long): Long {
        var t = from + (between(4.0, 40.0) * MINUTE * (1 + p.role.closed * 3) * (if (chance(.35)) between(3.0, 9.0) else 1.0)).toLong()
        var i = 0
        while (i < 90 && (sleep(p, t) == Sleep.ASLEEP || busy(p, t).isNotEmpty() && hash("${p.id}$i") < .7)) { t += between(12 * MINUTE, 30 * MINUTE); i++ }
        return t
    }

    fun clock(hour: Double): String { val m = floor((hour % 24) * 60).toInt(); return "%02d:%02d".format(m / 60, m % 60) }
}
