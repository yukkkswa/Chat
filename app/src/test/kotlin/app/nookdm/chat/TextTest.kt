package app.nookdm.chat

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.nookdm.chat.engine.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TextTest {
    @Before fun load() { val c = ApplicationProvider.getApplicationContext<Application>(); World.load(c); Emoji.load(c) }
    private val now = System.currentTimeMillis()
    private val maya get() = Demo.person("maya", "gdplayer", "Maya")

    @Test fun `there are more than fifty people and all of them are adults`() {
        assertTrue(World.personas.size >= 50)
        assertTrue(World.personas.all { it.age >= 18 })
        assertEquals(World.personas.size, World.personas.map { it.id }.distinct().size)
    }

    @Test fun `a reply is split into bubbles, reaction and voice`() {
        val r = parseReply(maya, "[REACT:💀] nah ||| i cant [VOICE: okay but listen] [VIBE:+1]", null, now)
        assertEquals("💀", r.react); assertEquals(1, r.vibe); assertTrue(r.voice.startsWith("okay but listen")); assertEquals(listOf("nah", "i cant"), r.bubbles)
    }

    @Test fun `chatbot habits are removed`() {
        val r = parseReply(maya, "**Maya**: i dont care — really. Let me know if you need anything!", null, now)
        val all = r.bubbles.joinToString(" ")
        assertFalse(all, "—" in all); assertFalse(all, "**" in all); assertFalse(all, all.contains("let me know", true))
    }

    @Test fun `the same person always types the same way`() {
        assertEquals("i dont know what NASA is", fingerprint(maya, "I don't know what NASA is", now))
        assertEquals("https://example.com/Don't", fingerprint(maya, "https://example.com/Don't", now))
    }

    @Test fun `the buttons on a song card mean what they say`() {
        assertEquals(SongTake.KNOWS, songTake("i know this song")); assertEquals(SongTake.LOVES, songTake("i love this song")); assertEquals(SongTake.HATES, songTake("i hate this song")); assertNull(songTake("never heard it"))
    }

    @Test fun `plans are noticed, questions and past ones are not`() {
        val p = planFrom("i have an exam tomorrow", now); assertNotNull(p); assertTrue(p!!.second > now)
        assertNull(planFrom("do you have an exam tomorrow?", now)); assertNull(planFrom("the exam yesterday was awful", now))
    }

    @Test fun `every version has notes and the newest one is this one`() { assertEquals(BuildConfig.VERSION_NAME, CHANGELOG.first().first); assertEquals("3.8.0", BuildConfig.VERSION_NAME); assertTrue(CHANGELOG.all { it.second.isNotEmpty() }) }

    @Test fun `presence follows the week and sleep`() {
        for (r in World.personas) { val p = Demo.person("x${r.id}", r.id, "X").copy(onlineUntil = 0); for (h in 0 until 168 step 3) { val t = now + h * 3_600_000L; val pr = Life.presence(p, t); assertTrue(pr.status in setOf("online", "idle", "dnd", "offline")); assertTrue(Life.mood(p, t) in 0.0..100.0); assertTrue(Life.energy(p, t) in 0..100) } }
    }

    @Test fun `names look like names, and usernames stay what they were`() {
        val all = World.personas.flatMap { r -> World.data.countries.map { c -> localIdentity(r, c) } }
        for (i in all) { assertTrue(i.name, i.name.isNotBlank() && i.name.length <= 32); assertEquals(i.username, cleanUsername(i.username)) }
        assertTrue("some just use their username", all.any { it.name == it.username }); assertTrue("some write it their own way", all.any { i -> i.name.any { it.code > 0x370 } }); assertTrue("most are plain", all.count { i -> i.name.all { it.isLetter() } } > all.size / 2)
    }

    @Test fun `the typing line names one or two people and counts the rest`() {
        val ids = listOf("maya", "theo", "rin"); val g = app.nookdm.chat.data.Group("gc", "gc", ids, "maya", now)
        fun line(vararg who: String) = app.nookdm.chat.ui.Snap(people = ids.associateWith { Demo.person(it, "chess", it) }, groups = mapOf("gc" to g), live = mapOf("gc" to Live(who.toList()))).typingLine(g)
        assertEquals("", line()); assertEquals("maya is typing...", line("maya")); assertEquals("maya and theo are typing...", line("maya", "theo")); assertEquals("Several people are typing...", line("maya", "theo", "rin"))
    }

    @Test fun `tags for effects, photos and videos are read and taken out`() {
        val r = parseReply(maya, "[EFFECT:❤️] i got the job [PHOTO: wet street] [VIDEO: okay so um look | dog park]", null, now)
        assertEquals("❤️", r.effect); assertEquals("wet street", r.photo); assertEquals("dog park", r.video!!.second); assertTrue("look" in r.video!!.first); assertTrue(r.bubbles.single().let { "job" in it && "[" !in it })
        assertEquals("", parseReply(maya, "[EFFECT:🦷] ok", null, now).effect)
    }

    @Test fun `games and timers say what they mean`() {
        assertEquals("🎲", diceOf(" 🎲 ")); assertEquals("", diceOf("🎲🎲")); assertEquals("", diceOf("ok 🎲")); assertEquals(listOf(3, 3, 3), reels(64)); assertEquals(listOf(0, 0, 0), reels(1)); assertTrue("777" in outcome("🎰", 64))
        for (e in DICE) for (n in 1..sides(e)) assertTrue(outcome(e, n).isNotEmpty())
        assertEquals(listOf("4 weeks", "1 week", "1 day", "8 hours", "1 hour", "5 minutes", "30 seconds"), TIMERS.map(::timerName)); assertEquals(listOf("4w", "1w", "1d", "8h", "1h", "5m", "30s"), TIMERS.map(::timerShort))
    }

    @Test fun `clips only come from Pexels`() {
        assertTrue(app.nookdm.chat.net.okFilm("https://videos.pexels.com/a.mp4")); for (u in listOf("http://videos.pexels.com/a.mp4", "https://evilpexels.com/a.mp4", "https://pexels.com@evil.example/a.mp4", "https://evil.example/pexels.com")) assertFalse(u, app.nookdm.chat.net.okFilm(u))
    }
}
