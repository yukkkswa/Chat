package app.nookdm.chat

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.nookdm.chat.data.*
import app.nookdm.chat.engine.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What happens to friends on its own, over years, without storing any of it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LifeTest {
    @Before fun load() { World.load(ApplicationProvider.getApplicationContext<Application>()); Own.still = false; Dev.reset() }
    @After fun done() { Own.still = false }
    private val start = 1_790_000_000_000L
    private fun who(i: Int, country: Int = i) = Demo.person("p$i", World.personas[i % World.personas.size].id, "P$i").let { val c = World.data.countries[country % World.data.countries.size]; it.copy(country = c.name, tz = c.tz[0], bed = 23.5, wake = 7.5, workdays = listOf(1, 2, 3, 4, 5)) }

    @Test fun `storylines go on step by step and end`() {
        var on = 0; var all = 0; val seen = HashSet<String>()
        for (i in 0 until 60) { val p = who(i); var last: Arc? = null
            for (d in 0 until 400) { val t = start + d * DAY; val a = Own.arc(p, t); all++
                if (a != null) { on++; seen += a.id; assertTrue(t in a.since until a.until); assertEquals(a.step.note, Own.arc(p, t)!!.step.note); assertTrue(p.role.job !in World.data.arcs.first { it.id == a.id }.no)
                    last?.let { l -> if (l.id == a.id && t - l.until < 40 * DAY) assertTrue(a.before.size >= l.before.size) } }
                last = a ?: last } }
        assertTrue("$on of $all", on * 100 / all in 25..70); assertEquals(World.data.arcs.size, seen.size)
    }

    @Test fun `on a trip the clock is another one and there is no work`() {
        var days = 0; var moved = 0
        for (i in 0 until 60) { val p = who(i); for (d in 0 until 400) { val t = start + d * DAY + 11 * HOUR; val trip = Own.trip(p, t) ?: continue
            days++; assertNotEquals(p.country, trip.to); assertEquals(trip.tz, p.zoneAt(t).id); if (trip.tz != p.tz) moved++; assertTrue(Life.busy(p, t).let { it.isEmpty() || "on the way" in it }); assertTrue(trip.until - trip.from in 3 * DAY..9 * DAY) } }
        assertTrue("$days", days in 200..2000); assertTrue(moved > 0); val p = who(3); assertEquals(p.tz, p.zoneAt(generateSequence(start) { it + DAY }.first { Own.trip(p, it) == null }).id)
    }

    @Test fun `everyone has one birthday a year`() {
        for (i in 0 until 40) { val p = who(i); val on = (0 until 365 * 6).map { start + it * 4 * HOUR }.filter { Own.birthdayIn(p, it) == 0 }.map { p.local(it).toLocalDate() }.toSet(); assertEquals(1, on.size); assertEquals(Own.birthday(p).dayOfYear, on.single().withYear(2023).dayOfYear) }
    }

    @Test fun `the weather fits the place and the season`() {
        fun avg(country: String, from: String) = who(0).copy(country = country, tz = World.country(country).tz[0]).let { p -> val s = java.time.Instant.parse(from).toEpochMilli(); (0 until 30).map { Own.weather(p, s + it * DAY).temp }.average() }
        assertTrue(avg("Finland", "2027-01-05T12:00:00Z") < 4); assertTrue(avg("Finland", "2027-07-05T12:00:00Z") > 15); assertTrue(avg("Australia", "2027-01-05T12:00:00Z") > avg("Australia", "2027-07-05T12:00:00Z") + 4)
        for (i in 0 until 27) for (d in 0 until 365 step 5) { val p = who(i); val t = start + d * DAY; val w = Own.weather(p, t); assertTrue("${p.country} ${w.temp}", w.temp in -20..45); if (w.kind == "snow") assertTrue(w.temp <= 1); assertFalse("null" in Own.weatherText(p, t)) }
    }

    @Test fun `both sides of a fight and a plan tell the same story`() {
        var fights = 0; var meets = 0
        for (i in 0 until 40) { val a = who(i, 2); val b = who(i + 100, 2)
            for (d in 0 until 300) { val t = start + d * DAY + 15 * HOUR
                val x = Circle.feud(a, b, t); val y = Circle.feud(b, a, t); assertEquals(x?.text, y?.text); if (x != null) { fights++; assertFalse("{" in x.text) }
                val m = Circle.meet(a, b, t); assertEquals(m?.what, Circle.meet(b, a, t)?.what); if (m != null) { meets++; for (p in listOf(a, b)) assertTrue(Life.busy(p, m.at).isEmpty() && Life.night(p, m.at) == null) } } }
        assertTrue("$fights", fights in 200..3000); assertTrue("$meets", meets in 200..4000)
    }

    @Test fun `a bad day is still there the next morning, a good one fades`() {
        Own.still = true; val p = who(1).copy(offWhy = "a friend cancelled", offUntil = start, mood = 60.0, moodTs = start)
        assertNotNull(Life.offDay(p, start - HOUR)); assertNull(Life.hangover(p, start - HOUR)); assertTrue("cancelled" in Life.hangover(p, start + 10 * HOUR)!!); assertNull(Life.hangover(p, start + 40 * HOUR))
        val low = who(1).copy(mood = 30.0, moodTs = start); val high = low.copy(mood = 90.0); val t = start + 20 * HOUR; assertTrue(60 - Life.mood(low, t) > Life.mood(high, t) - 60)
        assertTrue((0 until 34).any { Life.hangover(low, start + it * HOUR) != null }); assertNull(Life.hangover(low, start + HOUR))
    }

    @Test fun `friends notice how you write`() {
        fun m(i: Int, mine: Boolean, t: String) = Message("m$i", "x", if (mine) ME else "x", t, start + i * MINUTE)
        val lol = (0 until 60).map { m(it, it % 4 != 0, if (it % 4 == 1) "lol ok" else "so what now") }
        val h = habits(lol); assertTrue(h.toString(), h.any { "\"lol\"" in it }); assertTrue(h.any { "tiny messages" in it }); assertTrue(habits(lol.take(8)).isEmpty())
        val p = Demo.person("theo", "bassist", "Theo"); val ngl = (0 until 60).map { m(it, true, if (it % 3 == 0) "ngl this is good" else "ok sure then") }
        assertEquals("ngl", rubsOff(p, ngl, emptySet())); assertNull(rubsOff(p, ngl, setOf("ngl"))); assertNull(rubsOff(p, ngl.take(10), emptySet()))
    }

    @Test fun `drifting is slow and never makes a stranger`() {
        val p = who(1).copy(xp = 220, attach = "normal"); assertEquals(220, drift(p, 3, 3)); assertEquals(220, drift(p, DRIFT_AFTER - 1, 1)); assertTrue(drift(p, 10, 1) in 215..218)
        var q = p; repeat(400) { q = q.copy(xp = drift(q, 10 + it, 1)) }; assertEquals(TIER_XP[1], q.xp); assertEquals(5, drift(p.copy(xp = 5), 90, 30))
        assertTrue(DROP_ASKED.matches("what") && DROP_ASKED.matches("??") && !DROP_ASKED.matches("ok")); assertTrue(DROPPED.matches("nvm") && DROPPED.matches("its nothing")); assertTrue(WISHES.containsMatchIn("HAPPY BDAY"))
    }
}
