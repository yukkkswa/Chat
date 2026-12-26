package app.nookdm.chat

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.nookdm.chat.data.*
import app.nookdm.chat.engine.Dev
import app.nookdm.chat.engine.Eyes
import app.nookdm.chat.engine.Own
import app.nookdm.chat.engine.Pick
import app.nookdm.chat.engine.Stage
import app.nookdm.chat.engine.answers
import app.nookdm.chat.engine.wantsToCall
import app.nookdm.chat.net.Hosts
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Whole calls, from the first ring to what is left in the chat, with a pretend Google and a pretend phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CallsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>(); private val spoken = CopyOnWriteArrayList<String>()
    @Volatile private var line: WebSocket? = null
    @Volatile private var blind = false
    private val phone = PretendPhone()
    private lateinit var g: Graph

    @Before fun up() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().build())
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS, android.Manifest.permission.RECORD_AUDIO)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if ("BidiGenerateContent" in request.url.encodedPath) return MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) { spoken += text; if ("\"setup\"" in text) { line = webSocket; webSocket.send("""{"setupComplete":{}}""".encodeUtf8()) } }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }
                }).build()
                if (request.url.encodedPath == "/oembed") return if ("AAAAAAAAAAA" in request.url.query.orEmpty()) MockResponse.Builder().code(401).body("Unauthorized").build() else MockResponse.Builder().code(200).body("""{"title":"Dog (drives) a car","author_name":"Dogs"}""").build()
                val body = request.body?.utf8() ?: ""; asked += body
                if ("fileData" in body) return if (blind) MockResponse.Builder().code(403).body("""{"error":{"message":"private"}}""").build() else MockResponse.Builder().code(200).body("""{"candidates":[{"content":{"parts":[{"text":"{\"moments\":[{\"at\":\"0:04\",\"what\":\"the dog honks\",\"big\":3}]}"}]},"finishReason":"STOP"}]}""").build()
                val text = if ("phone call, written down" in body) """{\"facts\":[\"has a dog called Biscuit\"],\"gist\":\"talked about the new dog\"}""" else "yeah"
                return MockResponse.Builder().code(200).body("""{"candidates":[{"content":{"parts":[{"text":"$text"}]},"finishReason":"STOP"}]}""").build()
            }
        }
        server.start(); val u = server.url("/").toString().trimEnd('/')
        g = Graph(app, Hosts(u, u, u, u, u), Room.inMemoryDatabaseBuilder(app, NookDatabase::class.java).build(), "test${System.nanoTime()}")
        g.engine.pace = 0.0; g.calls.pace = 0.0; g.ears = { phone }; Own.still = true
        runBlocking { g.repo.awaitReady(); g.restore(Demo.backup(withKeys = true)); g.auth.later() }
    }
    @After fun down() { Dev.reset(); server.close() }
    private fun wait(what: String, ok: suspend () -> Boolean) = runBlocking { try { withTimeout(15_000) { while (!ok()) delay(20) } } catch (e: kotlinx.coroutines.TimeoutCancellationException) { fail("Waited too long: $what") } }
    private suspend fun calls(id: String) = g.repo.db.messages().recent(id, 50).filter { it.media?.type == Media.CALL }
    private val now get() = g.calls.state.value
    private fun say(json: String) { line!!.send(json.encodeUtf8()) }
    /** Everyone awake, and nobody lets it ring. */
    private fun friendly() { Dev.unlock(); Dev.edit { it.copy(noLeftOnRead = true, awake = true) } }

    @Test fun `you call, talk, and they remember it`() = runBlocking {
        friendly(); g.calls.call("theo"); wait("them") { now?.stage == Stage.LIVE }
        val setup = spoken.first(); assertTrue("RIGHT NOW THIS IS A VOICE CALL" in setup); assertFalse("HIDDEN TAGS" in setup); assertTrue("hang_up" in setup); wait("the device") { g.repo.device.value.talked }
        val note = g.notifier.talking(g.repo.friend("theo")!!, now!!, g.look()); assertEquals(Notification.CATEGORY_CALL, note.category); assertTrue(note.extras.getBoolean("android.showChronometer"))
        assertTrue(phone.speaker); g.calls.loud(); assertFalse(phone.speaker); g.calls.mute(); assertTrue(now!!.muted); g.calls.mute()
        // A message to them during the call is noticed on the phone, not answered in the chat.
        val before = asked.size; g.engine.send("theo", "look at this lol").join(); wait("the text") { spoken.any { "look at this lol" in it } }; assertEquals(before, asked.size); assertFalse(g.repo.friend("theo")!!.awaiting)
        say("""{"serverContent":{"inputTranscription":{"text":"i got a dog, his name is biscuit"}}}"""); say("""{"serverContent":{"outputTranscription":{"text":"no way"}}}"""); say("""{"serverContent":{"inputTranscription":{"text":"yeah hes asleep on my foot"}}}""")
        delay(8300); g.calls.hangUp(); wait("the entry") { calls("theo").singleOrNull()?.media?.by?.isNotEmpty() == true }
        val m = calls("theo").single(); assertTrue(m.mine); assertEquals(Media.TALKED, m.media!!.kind); assertTrue(m.media.w in 8..14); assertEquals("talked about the new dog", m.media.by)
        assertTrue(g.repo.db.vault().of("theo").any { "Biscuit" in it.text }); wait("the end") { now == null }; assertEquals(1, phone.stopped)
        // Nothing that was said is kept word for word.
        assertFalse("asleep on my foot" in NookJson.encodeToString(Backup.serializer(), g.repo.snapshot(true)))
        assertTrue("talked about the new dog" in g.engine.prompts.plain(m))
    }

    @Test fun `they call and you pick up, or say no, or miss it`() = runBlocking {
        g.calls.pace = 1.0; g.calls.ring("theo"); wait("ringing") { now?.stage == Stage.RINGING }; assertTrue(now!!.incoming); assertTrue(spoken.isEmpty())
        // The app is closed in this test, so the phone itself rings, with buttons.
        val m = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        wait("the notification") { shadowOf(m).allNotifications.any { it.category == Notification.CATEGORY_CALL } }
        g.calls.answer("some other call").join(); assertEquals(Stage.RINGING, now!!.stage)
        g.calls.answer(now!!.id); wait("the talk") { now?.stage == Stage.LIVE }; assertTrue(shadowOf(m).allNotifications.none { it.category == Notification.CATEGORY_CALL && it.extras.getString("android.text") == "Incoming voice call" }); assertTrue("You called them and they just picked up" in spoken.first())
        g.calls.pace = 0.0; g.calls.hangUp(); wait("the end") { now == null }; assertEquals(false, calls("theo").single().mine)
        g.calls.pace = 1.0; g.calls.ring("theo"); wait("ringing") { now != null }; g.calls.pace = 0.0; g.calls.hangUp(); wait("no") { calls("theo").any { it.media!!.kind == Media.DECLINED } }; wait("the end") { now == null }
        val unread = g.repo.friend("jonah")!!.unread; g.calls.ring("jonah"); wait("a missed call") { calls("jonah").singleOrNull()?.media?.kind == Media.MISSED }; wait("the badge") { g.repo.friend("jonah")!!.unread > unread }
    }

    @Test fun `a call nobody answers is seen like a message`() = runBlocking {
        g.repo.editPerson("theo") { it.copy(afkUntil = System.currentTimeMillis() + 60_000, afkWhy = "battery") }; g.calls.call("theo"); wait("the entry") { calls("theo").isNotEmpty() }
        assertEquals(Media.MISSED, calls("theo").single().media!!.kind); wait("the hold") { g.repo.friend("theo")!!.run { awaiting && holdUntil > 0 } }; assertTrue(spoken.isEmpty())
        g.repo.editPerson("theo") { it.copy(afkUntil = 0, holdUntil = 1) }; wait("their answer") { g.engine.sweep(true); asked.any { "tried to call you and you didn't pick up" in it } }
    }

    @Test fun `a video you watch together`() = runBlocking {
        val id = "dQw4w9WgXcQ"; friendly(); assertTrue(g.calls.watch(id).isNotEmpty()); g.calls.call("theo"); wait("them") { now?.stage == Stage.LIVE }
        assertTrue("private" in g.calls.watch("AAAAAAAAAAA")); assertNull(now!!.film)
        assertEquals("", g.calls.watch(id)); assertEquals("Dog [drives] a car", now!!.film!!.title); wait("the start") { spoken.any { "put on a video" in it && "drives" in it } }
        wait("their eyes") { now?.film?.eyes == Eyes.READY }; val ask = asked.first { "fileData" in it }; assertTrue("watch?v=$id" in ask && "600s" in ask && "MEDIA_RESOLUTION_LOW" in ask)
        for (i in 0..5) g.calls.seen(id, i, 30, true).join(); wait("a reaction") { spoken.any { "the dog honks" in it } }; assertEquals(1, spoken.count { "the dog honks" in it })
        // The answer is about this video only, and a finished one says so once.
        g.calls.seen("somethingel", 9, 30, true).join(); assertEquals(5, now!!.film!!.at); repeat(3) { g.calls.seen(id, 30, 30, false, true).join() }; wait("the end") { spoken.any { "the video is over" in it } }; delay(200); assertEquals(1, spoken.count { "the video is over" in it })
        g.calls.hangUp(); wait("the entry") { calls("theo").singleOrNull()?.media?.h == 1 }; wait("the end") { now == null }
    }
    @Test fun `a video they can't see`() = runBlocking {
        blind = true; friendly(); g.calls.call("theo"); wait("them") { now?.stage == Stage.LIVE }; assertEquals("", g.calls.watch("dQw4w9WgXcQ")); wait("nothing") { now?.film?.eyes == Eyes.BLIND }; wait("the excuse") { spoken.any { "never pretend to have seen" in it } }
        g.calls.unwatch().join(); assertNull(now!!.film); g.repo.editSettings { it.copy(theme = "signal") }; assertTrue(g.calls.watch("dQw4w9WgXcQ").isNotEmpty()); g.calls.hangUp().join()
    }

    @Test fun `one call at a time, and another account ends it`() = runBlocking {
        friendly(); g.calls.call("theo"); wait("them") { now?.stage == Stage.LIVE }; g.calls.ring("maya").join(); g.calls.call("maya").join(); assertEquals("theo", now!!.friend)
        assertNull(g.testCall("maya", phone)); g.auth.logOut(); assertNull(now); assertEquals(1, phone.stopped)
    }

    @Test fun `a key that can't make calls says so and leaves nothing in the chat`() = runBlocking {
        friendly(); g.repo.editKeys { it.copy(gemini = "") }; g.calls.call("theo"); wait("the note") { now?.broken == true }; assertTrue("API key" in now!!.note); assertTrue(calls("theo").isEmpty()); g.calls.hangUp().join(); assertNull(now)
    }

    @Test fun `who picks up depends on their day`() = runBlocking {
        val t = System.currentTimeMillis(); val p = g.repo.friend("theo")!!.copy(afkUntil = 0)
        fun share(p: Person, tries: Int = 0) = (0 until 200).count { answers(p, t, tries, false, it / 200.0).pick == Pick.TAKE }
        Dev.unlock(); Dev.edit { it.copy(awake = true) }
        assertTrue(share(p.copy(xp = 0)) < share(p.copy(xp = 100_000))); assertTrue(share(p) <= share(p, 1))
        assertEquals(Pick.MISS, answers(p.copy(afkUntil = t + 1000), t, 0, false, 0.0).pick.let { if (Dev.awake) Pick.MISS else it })
        assertEquals(Pick.TAKE, answers(p.copy(xp = 0), t, 0, true, .99).pick)
        val close = p.copy(xp = 100_000, greeted = true, muted = false, blocked = false); assertFalse(wantsToCall(close, t, 3, 0, 0.0)); assertFalse(wantsToCall(close, t, 15, t - HOUR, 0.0)); assertFalse(wantsToCall(p.copy(xp = 0), t, 15, 0, 0.0)); assertFalse(wantsToCall(close, t, 15, 0, .9))
        // Never before a call of your own has worked.
        assertFalse(g.calls.rings(close))
    }

    @Test fun `calls survive a backup and strange ones don't`() = runBlocking {
        g.engine.logCall("theo", true, Media.TALKED, 90); val a = g.repo.snapshot(true); val text = NookJson.encodeToString(Backup.serializer(), a)
        val b = Backup.parse(text, g.files); assertEquals(90, b.worlds.single().messages.single { it.media?.type == Media.CALL }.media!!.w)
        assertTrue(Backup.parse(text.replace("\"kind\":\"talked\"", "\"kind\":\"weird\""), g.files).worlds.single().messages.none { it.media?.type == Media.CALL })
    }
}
