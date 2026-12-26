package app.nookdm.chat

import app.nookdm.chat.data.*
import app.nookdm.chat.engine.*
import app.nookdm.chat.net.clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35], application = android.app.Application::class)
class WatchTest {
    @org.junit.Before fun up() { World.load(androidx.test.core.app.ApplicationProvider.getApplicationContext()) }
    private val id = "dQw4w9WgXcQ"

    @Test fun `every kind of youtube link leads to its video`() {
        for (l in listOf("https://www.youtube.com/watch?v=$id", "https://youtu.be/$id?si=abc", "m.youtube.com/watch?app=desktop&v=$id&t=10s", "https://youtube.com/shorts/$id?feature=share", "look at this https://youtu.be/$id lol", "https://www.youtube.com/live/$id", "https://www.youtube-nocookie.com/embed/$id")) assertEquals(l, id, videoIn(l))
        for (l in listOf("", "hello", "https://vimeo.com/123", "https://youtu.be/short", "https://www.youtube.com/@somebody", "https://evilyoutube.com/watch?v=$id", "https://youtube.com.evil.com/watch?v=$id", "https://youtu.be/');alert(1)//")) assertEquals(l, "", videoIn(l))
    }

    @Test fun `times are read however they are written`() { assertEquals(65, clock("1:05")); assertEquals(3723, clock("1:02:03")); assertEquals(65, clock("65")); assertNull(clock("soon")); assertNull(clock("1:2:3:4")) }

    @Test fun `they react to what is on, not to everything`() {
        val r = Reel(); r.add(listOf(Beat(3, "a dog", 1), Beat(5, "the dog drives a car", 3), Beat(8, "it parks", 3), Beat(40, "credits", 2))); var now = 1_000_000L
        assertNotNull(r.next(3, now, true)); now += 2000
        assertNull("too soon", r.next(5, now, true)); now += 3000; assertNull("somebody talks", r.next(8, now, false)); now += 5000
        val t = r.next(9, now, true)!!; assertTrue("dog drives a car" in t || "it parks" in t); assertNull(r.next(9, now + 60_000, true))
        // Skipping ahead isn't seeing it, and going back isn't either.
        assertNull(r.next(39, now + 90_000, true)); assertNotNull(r.next(40, now + 91_000, true)); assertNull(r.next(2, now + 200_000, true))
    }
    @Test fun `old moments are not worth a word`() { val r = Reel(); r.add(listOf(Beat(2, "a joke", 3))); for (i in 1..12) assertNull(r.next(i, 1_000_000L + i * 1000, false)); assertNull(r.next(13, 1_100_000L, true)) }

    @Test fun `long videos are looked at in pieces`() { assertEquals(listOf(0), pieces(0, 5000)); assertEquals(listOf(0, 1), pieces(520, 5000)); assertEquals(listOf(0), pieces(520, 590)); assertEquals(listOf(2), pieces(1250, 5000)) }

    // ---------- the year ----------
    private val z: ZoneId = ZoneOffset.UTC
    private var n = 0
    private fun at(m: Int, d: Int, h: Int, min: Int = 0, y: Int = 2026) = LocalDateTime.of(y, m, d, h, min).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun msg(chat: String, who: String, text: String, ts: Long, media: Media? = null, more: Message.() -> Message = { this }) = Message("r${n++}", chat, who, text, ts, media).more()

    @Test fun `a year is there in december and january`() { assertEquals(2026, recapYear(at(12, 1, 0), z)); assertEquals(2026, recapYear(at(1, 31, 23, y = 2027), z)); assertNull(recapYear(at(2, 1, 0), z)); assertNull(recapYear(at(11, 30, 23), z)) }

    @Test fun `the year is counted right`() {
        val maya = Demo.person("maya", "gdplayer", "Maya"); val theo = Demo.person("theo", "bassist", "Theo")
        val list = buildList {
            repeat(12) { add(msg("maya", ME, "literally 🔥 the", at(3, 4, 21, it))) }; repeat(9) { add(msg("theo", ME, "the and you", at(5, 6, 15, it))) }; repeat(4) { add(msg("theo", "theo", "ok 💀", at(5, 6, 16, it))) }
            add(msg("maya", ME, "still up", at(7, 8, 4, 12))); add(msg("maya", ME, "gone", at(7, 9, 5, 0)) { copy(deleted = true) }); add(msg("maya", ME, "old", at(12, 31, 23, y = 2025))); add(msg("maya", ME, "new", at(1, 1, 0, y = 2027)))
            add(msg("theo", "theo", "", at(8, 1, 12), Media(Media.CALL, kind = Media.TALKED, w = 600, h = 2))); add(msg("maya", ME, "", at(8, 2, 3), Media(Media.CALL, kind = Media.TALKED, w = 125))); add(msg("maya", ME, "", at(8, 2, 5), Media(Media.CALL, kind = Media.MISSED)))
            add(msg("theo", "theo", "lol", at(9, 1, 12)) { copy(reactions = listOf(Reaction("💀", listOf(ME)))) }); add(msg("theo", "theo", "", at(9, 1, 13), Media(Media.VOICE, title = "hey", w = 3))); add(msg("gc", SYS, "x", at(9, 1, 14)))
        }
        val r = recapOf(2026, list, listOf(maya, theo), z)
        assertEquals(22, r.sent); assertEquals(6, r.got); assertEquals(3, r.days); assertEquals(12, r.best!!.second); assertEquals(21, r.hour); assertEquals(listOf("theo" to 15, "maya" to 13), r.top)
        assertEquals("🔥" to 12, r.emoji.first()); assertEquals("💀" to 1, r.emoji[1]); assertEquals("literally" to 12, r.word); assertEquals(4, r.late!!.first.hour); assertEquals("maya", r.late!!.second)
        assertEquals(2, r.calls); assertEquals(12, r.minutes); assertEquals("theo" to 600, r.longest); assertEquals(2, r.films); assertEquals(1, r.voices); assertTrue(r.enough)
        val none = recapOf(2020, list, listOf(maya), z); assertFalse(none.enough); assertTrue(none.top.isEmpty()); assertNull(none.late)
    }
}
