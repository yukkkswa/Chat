package app.nookdm.chat

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.nookdm.chat.data.*
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.net.Hosts
import app.nookdm.chat.work.Background
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The app without a screen, with a pretend Gemini that always has something to say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    @Volatile private var answer = "yeah ||| ok"
    private lateinit var g: Graph

    @Before fun up() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().build())
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest): MockResponse { asked += request.body?.utf8() ?: ""; return MockResponse.Builder().code(200).body(NookJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), kotlinx.serialization.json.buildJsonObject { put("candidates", kotlinx.serialization.json.JsonArray(listOf(NookJson.parseToJsonElement("""{"content":{"parts":[{"text":${kotlinx.serialization.json.JsonPrimitive(answer)}}]}}""")))) })).build() } }
        server.start(); val u = server.url("/").toString().trimEnd('/')
        g = Graph(app, Hosts(u, u, u, u), Room.inMemoryDatabaseBuilder(app, NookDatabase::class.java).build(), "test${System.nanoTime()}")
        g.engine.pace = 0.0
        runBlocking { g.repo.awaitReady(); g.restore(Demo.backup(withKeys = true)) }
    }
    @After fun down() = server.close()
    private fun wait(what: String, ok: suspend () -> Boolean) = runBlocking { try { withTimeout(15_000) { while (!ok()) delay(20) } } catch (e: kotlinx.coroutines.TimeoutCancellationException) { fail("Waited too long: $what") } }
    private suspend fun log(id: String) = g.repo.db.messages().recent(id, 50)

    @Test fun `a friend answers and the reply is saved`() = runBlocking {
        val before = log("theo").size
        g.engine.send("theo", "are you around")
        wait("an answer") { g.engine.sweep(true); g.repo.editPerson("theo") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; log("theo").count { it.sender == "theo" } > 1 && log("theo").size >= before + 2 }
        assertTrue(asked.any { "are you around" in it })
    }

    @Test fun `with the app closed a waiting reply becomes a notification`() = runBlocking {
        g.engine.send("jonah", "you alive"); wait("the answer") { g.repo.editPerson("jonah") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.live(); (g.repo.friend("jonah")?.unread ?: 0) > 0 }
        val m = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        wait("the notification") { shadowOf(m).allNotifications.isNotEmpty() }
    }

    @Test fun `there is always exactly one next wake-up`() = runBlocking {
        val w = androidx.work.WorkManager.getInstance(app)
        suspend fun waiting() = w.getWorkInfosForUniqueWork(Background.NEXT).get().filter { !it.state.isFinished }
        g.repo.editSettings { it.copy(pings = true) }; repeat(3) { g.scheduleNext() }; wait("the wake-up") { waiting().size == 1 }
        assertTrue(waiting().single().initialDelayMillis >= 45_000); Background.wakeAt(app, null); wait("no wake-up") { waiting().isEmpty() }
    }

    @Test fun `blocked friends stay quiet`() = runBlocking {
        g.social.block("theo", true); val n = asked.size
        g.engine.send("theo", "hello?").join(); g.engine.sweep(true)
        assertFalse(g.repo.friend("theo")!!.awaiting); assertEquals(1, log("theo").count { it.text == "hello?" }); assertTrue(asked.drop(n).none { "hello?" in it })
    }

    @Test fun `accepting a request makes a friend with their mutual links`() = runBlocking {
        g.social.accept("sasha"); val s = g.repo.friend("sasha"); assertNotNull(s); assertEquals(listOf("maya"), g.repo.mutuals(s!!).map { it.id })
    }

    @Test fun `someone can add you to a group with people you both know`() = runBlocking {
        val made = (1..20).firstNotNullOfOrNull { g.social.inviteToGroup() }; assertNotNull(made); assertTrue(made!!.members.size in 2..3); assertTrue(log(made.id).any { it.sender == SYS && "added you" in it.text })
    }

    @Test fun `a username search answers later, not at once`() = runBlocking {
        answer = "{}"
        val (sent, _) = g.social.request("some.body"); assertTrue(sent)
        val p = g.repo.people.value.values.single { it.relation == Relation.OUTGOING }; assertTrue(p.requestDue > System.currentTimeMillis())
        g.social.settleRequests(); assertEquals(Relation.OUTGOING, g.repo.person(p.id)!!.relation)
    }

    @Test fun `gifts are worn, and removing a friend removes everything about them`() = runBlocking {
        g.social.gift("theo", Catalog.find(Catalog.DECO, "crown")!!); wait("the gift") { log("theo").any { it.media?.type == Media.GIFT } }; assertEquals("crown", g.repo.friend("theo")!!.deco)
        g.social.unfriend("maya"); assertNull(g.repo.person("maya")); assertTrue(log("maya").isEmpty()); assertTrue(g.repo.links.value.isEmpty()); assertFalse("maya" in g.repo.group("gc")!!.members); assertTrue(g.repo.db.vault().plans("maya").isEmpty())
    }

    @Test fun `a backup comes back whole`() = runBlocking {
        val a = g.repo.snapshot(true); val text = NookJson.encodeToString(Backup.serializer(), a); val b = Backup.parse(text, g.files)
        assertEquals(a.people.map { it.id }.toSet(), b.people.map { it.id }.toSet()); assertEquals(a.messages.map { it.id to it.text }.toSet(), b.messages.map { it.id to it.text }.toSet()); assertEquals(a.memories.size, b.memories.size); assertEquals("test-gemini", b.keys!!.gemini)
        g.eraseAll(); assertTrue(g.repo.people.value.isEmpty()); g.restore(b); assertEquals(a.people.size, g.repo.people.value.size); assertEquals(a.messages.size, g.repo.snapshot(false).messages.size); assertNull(g.repo.snapshot(false).keys)
    }

    @Test fun `version 1 and 2 backups still open, other files don't`() {
        val v2 = """{"app":"nook","format":2,"state":{"v":2,"me":{"name":"Sam","username":"sam"},"friends":[{"id":"f1","persona":"chess","name":"Ann","username":"ann","xp":30,"deco":"arc","vault":{"facts":[{"t":"Likes tea."}]}}],"groups":[],"requests":[],"owned":["deco:arc"]},"messages":{"f1":[{"id":"a","from":"me","t":"hi","ts":1},{"id":"b","from":"f1","t":"hey","ts":2}]}}"""
        val b = Backup.parse(v2, g.files); assertEquals("Ann", b.people.single().name); assertEquals(listOf(ME, "f1"), b.messages.map { it.sender }); assertEquals("facts", b.memories.single().kind); assertEquals("Sam", b.prefs.me.name)
        val v1 = """{"app":"nook","state":{"me":{"name":"Sam"},"friends":[{"id":"f1","persona":"femboy","name":"Bo","username":"bo"}]},"messages":{"f1":[{"from":"me","t":"yo","ts":1},{"from":"bot","t":"sup","ts":2}]}}"""
        assertEquals("f1", Backup.parse(v1, g.files).messages.last().sender)
        for (bad in listOf("", "[]", "{}", """{"app":"other"}""", """{"app":"nook","format":99}""")) assertThrows(IllegalArgumentException::class.java) { Backup.parse(bad, g.files) }
    }

    @Test fun `the automatic copy lands in Documents and can be found again`() = runBlocking { g.repo.editSettings { it.copy(autosave = true) }; val ok = g.backup.write(); assertTrue(g.repo.prefs.value.backupError, ok) }
}
