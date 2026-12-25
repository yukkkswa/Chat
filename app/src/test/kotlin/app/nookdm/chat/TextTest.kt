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

    @Test fun `every version has notes and the newest one is this one`() { assertEquals(BuildConfig.VERSION_NAME, CHANGELOG.first().first); assertEquals("3.0.0", BuildConfig.VERSION_NAME); assertTrue(CHANGELOG.all { it.second.isNotEmpty() }) }

    @Test fun `presence follows the week and sleep`() {
        for (r in World.personas) { val p = Demo.person("x${r.id}", r.id, "X").copy(onlineUntil = 0); for (h in 0 until 168 step 3) { val t = now + h * 3_600_000L; val pr = Life.presence(p, t); assertTrue(pr.status in setOf("online", "idle", "dnd", "offline")); assertTrue(Life.mood(p, t) in 0.0..100.0); assertTrue(Life.energy(p, t) in 0..100) } }
    }
}
