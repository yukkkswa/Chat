package app.nookdm.chat

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.nookdm.chat.audio.Playback
import app.nookdm.chat.data.*
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.DICE
import app.nookdm.chat.engine.Dev
import app.nookdm.chat.engine.EFFECTS
import app.nookdm.chat.engine.sides
import app.nookdm.chat.engine.Force
import app.nookdm.chat.engine.Nudge
import app.nookdm.chat.engine.Own
import app.nookdm.chat.engine.Scene
import app.nookdm.chat.engine.hash
import app.nookdm.chat.net.Hosts
import app.nookdm.chat.work.Background
import app.nookdm.chat.work.Notifier
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.min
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
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest): MockResponse { asked += request.body?.utf8() ?: ""; if ("interactions" in request.url.encodedPath) return spoken(); if ("videos/search" in request.url.encodedPath) return json(FILMS); if ("v1/search" in request.url.encodedPath) return json(PHOTOS); return MockResponse.Builder().code(200).body(NookJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), kotlinx.serialization.json.buildJsonObject { put("candidates", kotlinx.serialization.json.JsonArray(listOf(NookJson.parseToJsonElement("""{"content":{"parts":[{"text":${kotlinx.serialization.json.JsonPrimitive(answer)}}]}}""")))) })).build() } }
        server.start(); val u = server.url("/").toString().trimEnd('/')
        g = Graph(app, Hosts(u, u, u, u), Room.inMemoryDatabaseBuilder(app, NookDatabase::class.java).build(), "test${System.nanoTime()}", speaker)
        g.engine.pace = 0.0; Own.still = true
        runBlocking { g.repo.awaitReady(); g.restore(Demo.backup(withKeys = true)); g.auth.later() }
    }
    @After fun down() = server.close()

    private fun json(text: String) = MockResponse.Builder().code(200).body(text).build()
    private val FILMS = """{"videos":[{"image":"https://images.pexels.com/a.jpg","duration":12,"user":{"name":"Ann Lee"},"video_files":[{"file_type":"video/mp4","width":1920,"height":1080,"link":"https://videos.pexels.com/big.mp4"},{"file_type":"video/mp4","width":640,"height":360,"link":"https://videos.pexels.com/small.mp4"},{"file_type":"video/mp4","width":426,"height":240,"link":"https://videos.pexels.com/tiny.mp4"},{"file_type":"video/mp4","width":640,"height":360,"link":"https://evil.example/pexels.com.mp4"}]}]}"""
    private val PHOTOS = """{"photos":[{"src":{"original":"https://images.pexels.com/p.jpg"},"photographer":"Bo"}]}"""
    /** A second of sound, the way Gemini sends it. */
    private fun spoken(): MockResponse { val pcm = ByteArray(48_000) { (it / 480).toByte() }; return MockResponse.Builder().code(200).body("""{"steps":[{"type":"model_output","content":[{"type":"audio","mime_type":"audio/l16","data":"${java.util.Base64.getEncoder().encodeToString(pcm)}"}]}]}""").build() }
    private val speaker = object : app.nookdm.chat.audio.Speaker {
        val played = CopyOnWriteArrayList<Pair<Long, Int>>(); @Volatile var where = 0; @Volatile var finish: (() -> Unit)? = null; @Volatile var pace = 1f
        override fun play(file: java.io.File, from: Int, speed: Float, done: () -> Unit): Boolean { played += file.length() to from; finish = done; return true }
        override fun at() = where
        override fun speed(speed: Float) { pace = speed }
        override fun stop() { finish = null }
    }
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
        val w = a.worlds.single(); val v = b.worlds.single()
        assertEquals(w.people.map { it.id }.toSet(), v.people.map { it.id }.toSet()); assertEquals(w.messages.map { it.id to it.text }.toSet(), v.messages.map { it.id to it.text }.toSet()); assertEquals(w.memories.size, v.memories.size); assertEquals("test-gemini", b.keys!!.gemini)
        g.eraseAll(); assertTrue(g.repo.people.value.isEmpty()); g.restore(b); g.auth.later(); assertEquals(w.people.size, g.repo.people.value.size); assertEquals(a.messages, g.repo.snapshot(false).messages); assertNull(g.repo.snapshot(false).keys)
    }

    @Test fun `version 1 and 2 backups still open, other files don't`() {
        val v2 = """{"app":"nook","format":2,"state":{"v":2,"me":{"name":"Sam","username":"sam"},"friends":[{"id":"f1","persona":"chess","name":"Ann","username":"ann","xp":30,"deco":"arc","vault":{"facts":[{"t":"Likes tea."}]}}],"groups":[],"requests":[],"owned":["deco:arc"]},"messages":{"f1":[{"id":"a","from":"me","t":"hi","ts":1},{"id":"b","from":"f1","t":"hey","ts":2}]}}"""
        val b = Backup.parse(v2, g.files); val w = b.worlds.single(); assertEquals("Ann", w.people.single().name); assertEquals(listOf(ME, "f1"), w.messages.map { it.sender }); assertEquals("facts", w.memories.single().kind); assertEquals("Sam", w.prefs.me.name)
        val v1 = """{"app":"nook","state":{"me":{"name":"Sam"},"friends":[{"id":"f1","persona":"femboy","name":"Bo","username":"bo"}]},"messages":{"f1":[{"from":"me","t":"yo","ts":1},{"from":"bot","t":"sup","ts":2}]}}"""
        assertEquals("f1", Backup.parse(v1, g.files).worlds.single().messages.last().sender)
        for (bad in listOf("", "[]", "{}", """{"app":"other"}""", """{"app":"nook","format":99}""")) assertThrows(IllegalArgumentException::class.java) { Backup.parse(bad, g.files) }
    }

    @Test fun `the automatic copy lands in Documents and can be found again`() = runBlocking { g.repo.editDevice { it.copy(autosave = true) }; val ok = g.backup.write(); assertTrue(g.repo.device.value.backupError, ok) }

    @Test fun `a version 3 backup opens and its old theme becomes Discord`() {
        // Version 3.0 kept one world at the top of the file.
        fun json(x: String) = NookJson.parseToJsonElement(x) as kotlinx.serialization.json.JsonObject
        val world = json(NookJson.encodeToString(AccountData.serializer(), Demo.backup("slack").worlds.single()).replace("\"accountId\":\"\",", ""))
        val v4 = kotlinx.serialization.json.JsonObject((world - "account") + json("""{"app":"nook","format":4,"version":"3.0.0","keys":{"gemini":"k"}}""")).toString()
        val b = Backup.parse(v4, g.files); assertEquals(5, b.worlds.single().people.size); assertEquals("discord", b.worlds.single().prefs.settings.theme); assertEquals("k", b.keys!!.gemini); assertEquals(Demo.backup().messages, b.messages)
    }

    // ---------- accounts ----------
    private fun fails(f: Field, block: suspend () -> Unit) { try { runBlocking { block() }; fail("Expected a problem with $f") } catch (e: AuthError) { assertEquals(f, e.field) } }
    private suspend fun join(name: String, claim: Boolean = false) = g.auth.signUp(NewAccount("$name@example.com", name, name, "pass-$name-1", claim = claim))

    @Test fun `the first account can take everything from before along`() = runBlocking {
        val friends = g.repo.friends.size; val before = log("maya").size; join("ada", true)
        assertEquals(friends, g.repo.friends.size); assertEquals(before, log("maya").size); assertEquals("ada", g.repo.me.name); assertEquals("eating toast", g.repo.me.custom); assertEquals("test-gemini", g.repo.keys.value.gemini); assertTrue("deco:arc" in g.repo.db.store().all(g.repo.session.value!!).map { it.item })
        assertFalse(g.repo.unclaimed()); assertEquals(1, g.repo.lore().size)
    }

    @Test fun `every account has its own world`() = runBlocking {
        join("ada", true); val ada = g.repo.session.value!!; val friends = g.repo.friends.size
        join("bob"); assertTrue(g.repo.people.value.isEmpty()); assertTrue(g.repo.groups.value.isEmpty()); assertTrue(g.repo.lore().isEmpty()); assertTrue(g.repo.findAll("level").isEmpty()); wait("empty lists") { g.repo.lasts.value.isEmpty() && g.repo.owned.value.isEmpty() }
        val bob = g.repo.session.value!!; val someone = g.social.forceRequest()
        g.auth.switchTo(ada); assertEquals(friends, g.repo.friends.size); assertNull(g.repo.person(someone.id)); assertEquals(1, g.repo.findAll("level").size)
        g.auth.switchTo(bob); assertNotNull(g.repo.person(someone.id)); assertEquals("bob", g.repo.me.name)
    }

    @Test fun `logging in needs the right password`() = runBlocking {
        join("ada"); val id = g.repo.session.value!!; g.auth.logOut(); assertNull(g.repo.session.value)
        fails(Field.PASSWORD) { g.auth.logIn("ada@example.com", "nope-nope") }; fails(Field.EMAIL) { g.auth.logIn("who@example.com", "nope-nope") }; fails(Field.EMAIL) { g.auth.logIn("ada", "x") }; fails(Field.PASSWORD) { g.auth.switchTo(id) }
        g.auth.logIn(" Ada@Example.com ", "pass-ada-1"); assertEquals(id, g.repo.session.value)
        fails(Field.OTHER) { g.auth.changePassword("wrong", "new-pass-22") }; g.auth.changePassword("pass-ada-1", "new-pass-22"); g.auth.logOut()
        fails(Field.PASSWORD) { g.auth.logIn("ada@example.com", "pass-ada-1") }; g.auth.logIn("ada@example.com", "new-pass-22"); assertEquals(id, g.repo.session.value)
    }

    @Test fun `sign up explains what is wrong`() {
        fails(Field.EMAIL) { g.auth.signUp(NewAccount("nope", "ada", "", "long-enough-1")) }; fails(Field.USERNAME) { g.auth.signUp(NewAccount("a@b.co", "Bad Name", "", "long-enough-1")) }; fails(Field.PASSWORD) { g.auth.signUp(NewAccount("a@b.co", "ada", "", "short")) }
        runBlocking { join("ada") }; fails(Field.EMAIL) { g.auth.signUp(NewAccount("ADA@example.com", "ada2", "", "long-enough-1")) }; fails(Field.USERNAME) { g.auth.signUp(NewAccount("b@b.co", "ada", "", "long-enough-1")) }
    }

    @Test fun `passwords are only ever kept as a salted hash`() = runBlocking {
        join("ada"); join("bob"); val all = g.repo.db.accounts().all(); assertEquals(2, all.map { it.salt }.toSet().size)
        assertNotEquals(Passwords.hash("same", all[0].salt, 1000), Passwords.hash("same", all[1].salt, 1000))
        val text = NookJson.encodeToString(Backup.serializer(), g.repo.snapshot(true)); assertTrue(all[0].hash in text); assertFalse("pass-ada-1" in text)
    }

    @Test fun `a backup brings accounts back with their passwords`() = runBlocking {
        join("ada", true); val friends = g.repo.friends.size; join("bob"); val text = NookJson.encodeToString(Backup.serializer(), g.repo.snapshot(true)); g.eraseAll(); assertNull(g.repo.session.value)
        g.restore(Backup.parse(text, g.files)); assertNull(g.repo.session.value); fails(Field.PASSWORD) { g.auth.logIn("ada@example.com", "guess-guess") }
        g.auth.logIn("ada@example.com", "pass-ada-1"); assertEquals(friends, g.repo.friends.size); assertEquals("test-gemini", g.repo.keys.value.gemini); assertEquals(2, g.repo.db.accounts().all().size)
    }

    @Test fun `deleting an account leaves the others alone`() = runBlocking {
        join("ada", true); val ada = g.repo.session.value!!; val friends = g.repo.friends.size; join("bob"); g.social.forceRequest(); val bob = g.repo.session.value!!
        fails(Field.PASSWORD) { g.auth.delete("wrong") }; g.auth.delete("pass-bob-1"); assertNull(g.repo.session.value); assertEquals(0, g.repo.db.accounts().size(bob)); g.auth.switchTo(ada); assertEquals(friends, g.repo.friends.size)
    }

    @Test fun `keys can be shared or separate without losing one`() = runBlocking {
        join("ada"); g.repo.shareKeys(false); g.repo.editKeys { it.copy(gemini = "adas") }; join("bob"); assertNotEquals("adas", g.repo.keys.value.gemini); g.repo.editKeys { it.copy(gemini = "bobs") }
        g.auth.switchTo(g.repo.db.accounts().byEmail("ada@example.com")!!.id); assertEquals("adas", g.repo.keys.value.gemini); g.repo.shareKeys(true); g.auth.switchTo(g.repo.db.accounts().byEmail("bob@example.com")!!.id); assertEquals("adas", g.repo.keys.value.gemini)
    }

    // ---------- developer mode ----------
    @Test fun `every developer trigger puts something in the chat`() = runBlocking {
        try {
            answer = "probably going home soon then ||| ok"; Dev.unlock(); Dev.edit { it.copy(speed = 0, awake = true) }
            for (f in Force.entries.filter { it.theme.isEmpty() } - Force.STORY - Force.LOOK - Force.CALL) { val before = log("theo").firstOrNull()?.ts ?: 0; withTimeout(20_000) { g.engine.force("theo", f).join() }; assertTrue(f.name, log("theo").any { it.sender == "theo" && it.ts > before }); assertTrue(f.name, g.engine.live.value["theo"]?.typing.isNullOrEmpty()) }
            assertTrue(log("theo").any { it.media?.type == Media.LINK }); assertTrue(log("theo").any { it.edited && it.was.isNotEmpty() }); assertTrue(Dev.state.value.calls.isNotEmpty()); assertFalse(Dev.state.value.calls.any { "test-gemini" in it.prompt })
        } finally { Dev.reset() }
        assertFalse(Dev.awake); assertEquals(1.0, Dev.pace, 0.0)
    }

    // ---------- what only one of the apps has ----------
    private suspend fun theme(t: String) = g.repo.editSettings { it.copy(theme = t) }
    private suspend fun fast() { Dev.unlock(); Dev.edit { it.copy(speed = 0, awake = true, noLeftOnRead = true) } }
    private suspend fun answered(what: String, ok: suspend () -> Boolean) = wait(what) { g.repo.editPerson("theo") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.engine.sweep(true); ok() }

    @Test fun `super reactions add up, turn off and belong to Discord`() = runBlocking {
        val m = g.repo.addMessage(Message("sr", "theo", ME, "look at this", System.currentTimeMillis()))!!
        g.engine.react(m.id, "🔥", ME); g.engine.react(m.id, "🔥", ME, true); var r = g.repo.db.messages().get("sr")!!.reactions.single(); assertEquals(listOf(ME), r.by); assertEquals(listOf(ME), r.burst)
        g.engine.react(m.id, "🔥", "theo", true); g.engine.react(m.id, "🔥", ME); r = g.repo.db.messages().get("sr")!!.reactions.single(); assertEquals(listOf("theo"), r.by); assertEquals(listOf("theo"), r.burst)
        g.engine.react(m.id, "🔥", "theo"); assertTrue(g.repo.db.messages().get("sr")!!.reactions.isEmpty())
        try { fast(); g.engine.force("theo", Force.BURST).join(); assertEquals(listOf("theo"), g.repo.db.messages().get("sr")!!.reactions.single().burst) } finally { Dev.reset() }
    }

    @Test fun `messages with a timer are really deleted, and only in Signal do new ones get one`() = runBlocking {
        theme("signal"); g.engine.setTimer("theo", 30_000).join(); assertTrue(log("theo").any { it.sender == SYS && "30 seconds" in it.text })
        g.engine.send("theo", "gone soon").join(); val m = log("theo").first { it.text == "gone soon" }; assertEquals(30_000L, m.lasts); assertEquals(m.ts + 30_000, m.goneAt)
        // Something they wrote starts counting when you read it.
        g.repo.addMessage(Message("in", "theo", "theo", "read me", System.currentTimeMillis(), lasts = 30_000)); assertEquals(0L, g.repo.db.messages().get("in")!!.goneAt); g.engine.read("theo"); wait("the clock") { g.repo.db.messages().get("in")!!.goneAt > 0 }
        for (id in listOf(m.id, "in")) g.repo.editMessage(id) { it.copy(goneAt = System.currentTimeMillis() - 1) }
        val saved = NookJson.encodeToString(Backup.serializer(), g.repo.snapshot(false)); assertTrue(Backup.parse(saved, g.files).worlds.single().messages.none { it.id == m.id })
        g.engine.sweep(true); assertNull(g.repo.db.messages().get(m.id)); assertNull(g.repo.db.messages().get("in"))
        theme("telegram"); g.engine.send("theo", "this one stays").join(); assertEquals(0L, log("theo").first { it.text == "this one stays" }.lasts)
    }

    @Test fun `an expired message goes by itself while the app is open`() = runBlocking {
        theme("signal"); g.engine.setTimer("rin", 30_000).join(); g.repo.addMessage(Message("quick", "rin", ME, "psst", System.currentTimeMillis(), lasts = 700, goneAt = System.currentTimeMillis() + 700)); g.engine.send("rin", "later").join()
        assertNotNull(g.repo.db.messages().get("quick")); wait("it to go") { g.repo.db.messages().get("quick") == null }; assertTrue(log("rin").any { it.text == "later" })
    }

    @Test fun `a view-once photo is seen once and then deleted`() = runBlocking {
        try {
            theme("signal"); fast(); val url = "nook:0123456789abcdef.jpg"; g.files.restore(url.removePrefix("nook:"), android.util.Base64.encodeToString(byteArrayOf(1, 2, 3), android.util.Base64.NO_WRAP))
            val f = g.files.file(url); assertNotNull(f); assertTrue(f!!.exists())
            g.engine.send("theo", given = Media(Media.IMAGE, url, once = Media.SEALED)); answered("them to look") { log("theo").any { it.mine && it.media?.once == Media.OPENED } }
            assertTrue(asked.any { "view-once photo" in it && "AQID" in it }); assertFalse(f.exists()); assertTrue(log("theo").none { url in (it.media?.url ?: "") })
            // One of theirs, which you open.
            g.repo.editKeys { it.copy(pexels = "test-pexels") }; answer = "[PHOTO: cold coffee] look at this"; g.engine.force("theo", Force.ONCE).join()
            val m = log("theo").first { it.sender == "theo" && it.media?.once == Media.SEALED }; assertEquals("cold coffee", m.media!!.title); assertFalse(m.isPicture)
            g.engine.opened(m.id); assertEquals("", g.repo.db.messages().get(m.id)!!.media!!.url); assertEquals(Media.OPENED, g.repo.db.messages().get(m.id)!!.media!!.once)
        } finally { Dev.reset() }
    }

    @Test fun `dice are thrown, not written, and a friend throws back`() = runBlocking {
        try {
            theme("telegram"); fast(); answer = "ha"
            for (e in DICE) { g.engine.send("rin", e).join(); val d = log("rin").first { it.mine }.media!!; assertEquals(Media.DICE, d.type); assertEquals(e, d.title); assertTrue(d.w in 1..sides(e)) }
            theme("discord"); g.engine.send("rin", "🎲").join(); assertNull(log("rin").first { it.mine }.media); theme("telegram")
            g.engine.force("theo", Force.DICE).join(); assertTrue(log("theo").any { it.sender == "theo" && it.media?.type == Media.DICE })
            wait("a throw back") { g.engine.send("theo", "🎯").join(); answered("an answer") { g.repo.friend("theo")!!.awaiting.not() }; log("theo").any { it.sender == "theo" && it.media?.title == "🎯" } }
            assertTrue(asked.any { "They threw 🎯" in it })
        } finally { Dev.reset() }
    }

    @Test fun `gifts, effects and video messages in Telegram`() = runBlocking {
        try {
            theme("telegram"); fast(); answer = "for you"; val xp = g.repo.friend("theo")!!.xp
            g.engine.send("theo", given = Media(Media.PRESENT, title = "bear", by = "so you sleep better")); answered("a thank you") { log("theo").any { it.sender == "theo" && it.text == "for you" } }
            assertTrue(asked.any { "a teddy bear, with the words" in it }); assertTrue(g.repo.friend("theo")!!.xp >= xp)
            g.engine.force("theo", Force.PRESENT).join(); assertEquals("for you", log("theo").first { it.sender == "theo" && it.media?.type == Media.PRESENT }.media!!.by)
            g.engine.force("theo", Force.EFFECT).join(); assertTrue(log("theo").any { it.sender == "theo" && it.effect in EFFECTS })
            g.engine.send("theo", "boom", effect = "🔥").join(); assertEquals("🔥", log("theo").first { it.text == "boom" }.effect); g.engine.send("gc", "boom", effect = "🔥").join(); assertEquals("", log("gc").first { it.text == "boom" }.effect)
            g.repo.editKeys { it.copy(pexels = "test-pexels") }; answer = "[VIDEO: okay so um look at this rain | rain window]"; g.engine.force("theo", Force.ROUND).join()
            val v = log("theo").first { it.media?.type == Media.ROUND }.media!!; assertEquals("https://videos.pexels.com/small.mp4", v.url); assertTrue("look at this rain" in v.title); assertEquals("Video by Ann Lee on Pexels", v.credit)
            // All of it has to survive a backup.
            val was = log("theo").filter { it.media != null || it.effect.isNotEmpty() }.map { Triple(it.id, it.media, it.effect) }; val b = Backup.parse(NookJson.encodeToString(Backup.serializer(), g.repo.snapshot(false)), g.files); val by = b.worlds.single().messages.associateBy { it.id }
            for ((id, media, fx) in was) { assertEquals(media, by[id]!!.media); assertEquals(fx, by[id]!!.effect) }
        } finally { Dev.reset() }
    }

    // ---------- lives of their own ----------
    private suspend fun prompt(id: String) = g.engine.prompts.system(g.repo.friend(id)!!, System.currentTimeMillis())

    @Test fun `what goes on in a life reaches the prompt`() = runBlocking {
        try {
            assertFalse("A longer thing" in prompt("theo")); Dev.unlock(); for (s in Scene.entries) Dev.toggle("theo", s)
            val p = prompt("theo")
            for (t in listOf("A longer thing in your life", "not at home", "It's your birthday today", "You've caught a cold", "There's a storm outside", "Yesterday was rough", "aren't talking right now")) assertTrue(t, t in p)
            assertTrue("a friend of both knows", "It's Theo's birthday today" in prompt("maya")); assertTrue("the other side too", "aren't talking right now" in prompt("maya"))
            assertTrue("Not talking to each other" in g.engine.prompts.group(g.repo.group("gc")!!, g.repo.members(g.repo.group("gc")!!), false, false, System.currentTimeMillis()))
        } finally { Dev.reset() }
        assertFalse("A longer thing" in prompt("theo"))
    }

    @Test fun `friends learn your birthday and wish you well once`() = runBlocking {
        val d = java.time.LocalDate.now(); val key = "%02d-%02d".format(d.monthValue, d.dayOfMonth)
        g.repo.editPerson("theo") { it.copy(memory = "sharp", sinceMem = 20, xp = 100) }
        answer = """{"facts":[],"birthday":"$key"}"""; g.engine.send("theo", "its my birthday btw"); wait("the memory") { g.repo.editPerson("theo") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.engine.sweep(true); g.repo.db.vault().of("theo").any { it.text == "Their birthday is $key" } }
        assertTrue("It's their birthday today" in prompt("theo"))
        answer = "ok"; g.engine.sweep(true); g.engine.stopAll(); g.repo.db.messages().clear("theo"); assertTrue("birthday today" in g.engine.prompts.nudge(g.repo.friend("theo")!!, Nudge.REGULAR, System.currentTimeMillis()).first)
        g.repo.addMessage(Message("w1", "theo", "theo", "happy bday", System.currentTimeMillis())); assertFalse("Wish them" in g.engine.prompts.nudge(g.repo.friend("theo")!!, Nudge.REGULAR, System.currentTimeMillis()).first)
    }

    @Test fun `a wish on their birthday is noticed`() = runBlocking {
        try {
            Dev.unlock(); Dev.edit { it.copy(noLeftOnRead = true) }; Dev.toggle("theo", Scene.BIRTHDAY); val x = g.repo.friend("theo")!!
            assertTrue("haven't said anything about your birthday" in prompt("theo")); g.engine.send("theo", "happy birthday!!").join()
            assertTrue("They wished you" in prompt("theo")); assertTrue(g.repo.friend("theo")!!.xp >= x.xp + 4); assertTrue(g.repo.friend("theo")!!.mood > x.mood)
        } finally { Dev.reset() }
    }

    @Test fun `a word that rubbed off stays, also in a backup`() = runBlocking {
        val now = System.currentTimeMillis(); g.repo.editPerson("theo") { it.copy(xp = 150, sinceMem = 20) }
        for (i in 0 until 40) g.repo.addMessage(Message("s$i", "theo", ME, if (i % 2 == 0) "ngl that was number $i" else "it happened again $i", now - DAY + i * MINUTE)); answer = """{"facts":[]}"""
        g.engine.send("theo", "ngl same"); wait("the word") { g.repo.editPerson("theo") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.engine.sweep(true); g.repo.db.vault().of("theo").any { it.kind == SLANG && it.text == "ngl" } }
        assertTrue("started saying \"ngl\"" in prompt("theo")); assertFalse("(null)" in prompt("theo"))
        val b = Backup.parse(NookJson.encodeToString(Backup.serializer(), g.repo.snapshot(false)), g.files); assertTrue(b.worlds.single().memories.any { it.kind == SLANG })
    }

    @Test fun `a group that agrees on a day comes back to it`() = runBlocking {
        val day = java.time.LocalDate.now().plusDays(3)
        answer = """[{"who":"maya.exe","text":"film night?"},{"who":"theo.exe","text":"sure","plan":{"what":"film night on a call","day":"$day"}},{"who":"rin.exe","text":"idk"}]"""
        g.engine.send("gc", "im so bored"); wait("the plan") { g.repo.editGroup("gc") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.engine.sweep(true); g.repo.db.vault().plans("gc").isNotEmpty() }
        val p = g.repo.db.vault().plans("gc").single(); assertTrue(g.repo.group("gc")!!.nextPingAt <= p.at)
        val b = Backup.parse(NookJson.encodeToString(Backup.serializer(), g.repo.snapshot(false)), g.files); assertTrue(b.worlds.single().plans.any { it.personId == "gc" })
        // The day has come.
        g.repo.dropPlan(p); g.repo.addPlan(Plan(personId = "gc", text = p.text, at = System.currentTimeMillis() - MINUTE)); g.repo.editGroup("gc") { it.copy(nextPingAt = 1, awaiting = false, holdUntil = 0, pings = 0) }; g.repo.editSettings { it.copy(pings = true) }
        answer = """[{"who":"rin.exe","text":"wait was that today"},{"who":"theo.exe","text":"yes"},{"who":"maya.exe","text":"oh no"}]"""; wait("somebody brings it up") { g.repo.editGroup("gc") { it.copy(nextPingAt = min(it.nextPingAt, 1)) }; g.engine.sweep(true); g.repo.db.vault().plans("gc").isEmpty() }
        assertTrue(asked.any { "film night on a call" in it && "around now" in it })
        g.social.leave("gc"); assertTrue(g.repo.db.vault().plans("gc").isEmpty())
    }

    @Test fun `nvm is answered in character and an old message can come back`() = runBlocking {
        g.repo.db.messages().clear("theo"); val now = System.currentTimeMillis()
        g.repo.addMessage(Message("o1", "theo", ME, "i think i want to learn the accordion", now - 12 * DAY)); assertTrue("accordion" in g.engine.prompts.memoryLane(g.repo.friend("theo")!!, now)!!)
        g.repo.db.messages().clear("theo"); g.repo.addMessage(Message("o2", "theo", ME, "i was crying all night about the funeral", now - 12 * DAY)); assertNull(g.engine.prompts.memoryLane(g.repo.friend("theo")!!, now))
        assertTrue("hadn't talked for 11 days" in run { g.repo.addMessage(Message("o3", "theo", ME, "hey stranger", now - DAY + HOUR * 13)); prompt("theo") })
        g.repo.addMessage(Message("o4", "theo", "theo", "nvm", now - MINUTE)); g.engine.send("theo", "what"); wait("the question") { g.repo.editPerson("theo") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.engine.sweep(true); asked.any { "You were typing something and dropped it" in it } }
    }

    @Test fun `people drift apart slowly when you stay away`() = runBlocking {
        answer = "{}"; val now = System.currentTimeMillis(); g.repo.db.messages().clear("theo"); g.repo.addMessage(Message("d1", "theo", ME, "bye then", now - 20 * DAY)); g.repo.editPerson("theo") { it.copy(xp = 200) }; g.repo.editPerson("maya") { it.copy(xp = 200) }
        g.repo.editPrefs { it.copy(lastRoll = java.time.LocalDate.now().minusDays(5).toString()) }; g.social.dailyRoll()
        assertTrue(g.repo.friend("theo")!!.xp in 170 until 200); assertEquals(200, g.repo.friend("maya")!!.xp)
    }

    @Test fun `dots never outlive an answer that failed`() = runBlocking {
        answer = ""; g.engine.send("theo", "you there"); wait("the error") { g.repo.editPerson("theo") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.engine.sweep(true); g.engine.live.value["theo"]?.error != null }
        assertTrue(g.engine.live.value["theo"]!!.typing.isEmpty())
    }

    @Test fun `everyone in a group can answer and nobody keeps typing`() = runBlocking {
        answer = """[{"who":"maya.exe","text":"no way"},{"who":"theo.exe","text":"way"},{"who":"rin.exe","text":"lol"}]"""; val n = log("gc").size; g.engine.send("gc", "did you see that"); wait("a group answer") { g.repo.editGroup("gc") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.engine.sweep(true); log("gc").size > n + 1 }
        wait("no dots") { g.engine.live.value["gc"]?.typing.isNullOrEmpty() }
    }

    // ---------- voice notes ----------
    @Test fun `a voice note is made once, plays, pauses and goes on`() = runBlocking {
        val m = log("maya").single { it.media?.type == Media.VOICE }; val v = g.voices; v.clear(); val tap = { g.playVoice(m) { fail(it) } }
        assertTrue(asked.none { "speech_metadata" in it })
        tap(); wait("the sound") { v.now.value?.phase == Playback.PLAYING }; assertEquals(48_044L to 0, speaker.played.last()); assertEquals(1000, v.clips.value[m.id]!!.length)
        speaker.where = 400; tap(); assertEquals(Playback.PAUSED, v.now.value!!.phase); assertEquals(400, v.now.value!!.at)
        tap(); wait("the rest") { v.now.value?.phase == Playback.PLAYING }; assertEquals(400, speaker.played.last().second)
        v.faster(); assertEquals(1.5f, speaker.pace); speaker.finish!!(); assertNull(v.now.value)
        tap(); wait("it again") { v.now.value?.phase == Playback.PLAYING }; assertEquals(1, asked.count { "speech_metadata" in it }); v.stop(); assertNull(v.now.value)
    }

    @Test fun `without a key a voice note says what is missing`() = runBlocking {
        g.voices.clear(); g.repo.editKeys { it.copy(gemini = "") }; var said = ""; g.playVoice(log("maya").single { it.media?.type == Media.VOICE }) { said = it }
        wait("the reason") { "API key" in said }; assertNull(g.voices.now.value)
    }

    // ---------- polls ----------
    private fun poll(q: String, vararg o: String, many: Boolean = false) = Media(Media.POLL, title = q, poll = Poll(o.map { Choice(it) }, many))
    private suspend fun open(id: String) = log(id).last { it.media?.type == Media.POLL }.media!!.poll!!
    private suspend fun due(id: String) { if (id == "gc") g.repo.editGroup(id) { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) } else g.repo.editPerson(id) { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) } }

    @Test fun `a friend votes in your poll`() = runBlocking {
        answer = "[VOTE:2] obviously"; g.engine.send("theo", "", poll("tea or coffee", "tea", "coffee")).join()
        wait("the vote") { due("theo"); g.engine.sweep(true); "theo" in open("theo").options[1].by }
        assertTrue(asked.any { "tea or coffee" in it }); wait("the comment") { log("theo").any { it.sender == "theo" && it.text.length > 6 } }; assertTrue(log("theo").none { "VOTE" in it.text })
    }

    @Test fun `you can vote once, change it and take it back`() = runBlocking {
        g.engine.send("rin", "", poll("one", "a", "b")).join(); val id = log("rin").first { it.media?.poll != null }.id
        suspend fun mine() = open("rin").options.map { ME in it.by }
        g.engine.vote(id, 0).join(); assertEquals(listOf(true, false), mine()); g.engine.vote(id, 1).join(); assertEquals(listOf(false, true), mine()); g.engine.vote(id, 1).join(); assertEquals(listOf(false, false), mine())
    }

    @Test fun `a group votes, also the ones who say nothing`() = runBlocking {
        answer = """[{"who":"maya.exe","vote":1},{"who":"theo.exe","text":"easy","vote":1}]"""; g.engine.send("gc", "", poll("movie", "alien", "shrek")).join()
        wait("a vote") { due("gc"); g.engine.sweep(true); open("gc").voters.isNotEmpty() }; assertFalse(ME in open("gc").voters)
        // One in ten never votes, which depends on the poll. This one gets everybody.
        val id = (0..999).map { "poll$it" }.first { m -> listOf("maya", "theo", "rin").all { hash(m + it) < .9 } }
        g.repo.addMessage(Message(id, "gc", "maya", "", System.currentTimeMillis() - MINUTE, poll("snack", "chips", "fruit"))); g.engine.sweep(true)
        assertEquals(setOf("maya", "theo", "rin"), g.repo.db.messages().get(id)!!.media!!.poll!!.voters.toSet())
    }

    @Test fun `friends make polls, but only where the real app has them`() = runBlocking {
        try {
            Dev.unlock(); Dev.edit { it.copy(speed = 0, awake = true) }
            answer = "[POLL: worst chore | dishes | laundry]"; withTimeout(20_000) { g.engine.force("theo", Force.POLL).join() }
            val m = log("theo").first { it.media?.type == Media.POLL }; assertEquals("theo", m.sender); assertEquals(2, m.media!!.poll!!.options.size); assertTrue("worst chore" in m.media.title.lowercase())
            g.repo.editSettings { it.copy(theme = "signal") }; g.repo.db.messages().delete(m.id)
            answer = """[{"who":"theo.exe","poll":{"question":"where next","options":["bar","home","bar"]}},{"who":"maya.exe","text":"home"}]"""; withTimeout(20_000) { g.engine.force("theo", Force.POLL).join() }
            assertTrue(log("theo").none { it.media?.type == Media.POLL }); assertEquals(2, open("gc").options.size)
        } finally { Dev.reset() }
    }

    // ---------- stories ----------
    @Test fun `stories live a day, and never in Discord`() = runBlocking {
        assertFalse(g.stories.force("theo")); g.repo.editSettings { it.copy(theme = "telegram") }; answer = """{"text":"why is it so loud","photo":""}"""
        assertTrue(g.stories.force("theo")); wait("the story") { g.repo.stories.value.any { it.author == "theo" && "loud" in it.text.lowercase() } }
        val s = g.repo.stories.value.single { it.author == "theo" }; g.repo.editStory(s.id) { it.copy(ts = System.currentTimeMillis() - DAY - 1) }; g.stories.sweep(); wait("it to go") { g.repo.stories.value.none { it.id == s.id } }
    }

    @Test fun `friends look at your story, and one can answer it`() = runBlocking {
        try {
            Dev.unlock(); Dev.edit { it.copy(speed = 0, awake = true) }; g.repo.editSettings { it.copy(theme = "signal") }; answer = "lol where is that"
            repeat(6) { g.stories.postMine("look at this $it", "", 1) }; g.stories.sweep(); wait("views") { g.repo.stories.value.any { it.mine && it.views.isNotEmpty() } }
            val s = g.repo.stories.value.first { it.mine }; g.engine.stopAll(); g.repo.editPerson("jonah") { it.copy(awaiting = false) }; g.engine.answerStory("jonah", s)
            wait("the answer") { log("jonah").any { it.reply?.id == Story.REF + s.id && it.text.length > 6 } }; assertTrue(asked.any { "their story" in it && s.text in it })
            val text = NookJson.encodeToString(Backup.serializer(), g.repo.snapshot(false)); assertEquals(g.repo.stories.value.map { it.id }.toSet(), Backup.parse(text, g.files).worlds.single().stories.map { it.id }.toSet())
        } finally { Dev.reset() }
    }

    @Test fun `friends change their bio, one by one`() = runBlocking {
        answer = """{"bio":"ask me tomorrow"}"""; val old = g.repo.friend("theo")!!.bio; assertTrue("key" in g.social.forceLook("theo")); val p = g.repo.friend("theo")!!
        assertNotEquals(old, p.bio); assertTrue(p.bioAt > System.currentTimeMillis() - MINUTE); assertEquals(g.repo.friend("maya")!!.bio, Demo.person("maya", "gdplayer", "Maya").bio)
    }

    private val manager get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private fun note(id: String) = manager.activeNotifications.find { it.tag == id }?.notification
    private fun lines(id: String) = note(id)?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) }?.messages?.map { it.text.toString() }.orEmpty()
    private val maya get() = g.repo.friend("maya")!!

    @Test fun `a reply from the notification is sent, shown and gets an answer`() = runBlocking {
        g.engine.pace = 1.0 // The answer takes its time, so it can't arrive before the checks.
        g.alert("maya", maya, "Maya", "u up", false); wait("the notification") { note("maya") != null }
        assertEquals(listOf("Reply", "Mark as Read"), note("maya")!!.actions.map { it.title.toString() }); assertEquals(1, note("maya")!!.actions[0].remoteInputs.size)
        g.fromNotification(Notifier.REPLY, "maya", g.repo.session.value!!, "yeah whats up")
        assertTrue(log("maya").any { it.mine && it.text == "yeah whats up" }); assertEquals(0, maya.unread); assertEquals(listOf("u up", "yeah whats up"), lines("maya"))
        g.fromNotification(Notifier.READ, "maya", g.repo.session.value!!, ""); assertNull(note("maya"))
    }

    @Test fun `a notification from another account can't write into this one`() = runBlocking {
        g.alert("maya", maya, "Maya", "u up", false); wait("the notification") { note("maya") != null }
        g.fromNotification(Notifier.REPLY, "maya", "somebody-else", "wrong world")
        assertTrue(log("maya").none { it.text == "wrong world" }); assertNull(note("maya"))
    }

    @Test fun `hidden text stays out of the notification, but a friend request still says what it is`() = runBlocking {
        g.repo.editSettings { it.copy(hideText = true) }; g.repo.editMe { it.copy(status = "online") }; answer = "a very private thing"
        g.engine.send("jonah", "tell me"); wait("the answer") { g.repo.editPerson("jonah") { it.copy(holdUntil = if (it.holdUntil > 0) 1 else 0) }; g.live(); note("jonah") != null }
        assertTrue(lines("jonah").all { it == "New message" })
        g.fromNotification(Notifier.REPLY, "jonah", g.repo.session.value!!, "my secret"); assertFalse(note("jonah")?.extras.toString().contains("secret")); assertTrue(lines("jonah").none { "secret" in it })
        g.alert("", maya, "Maya", "sent you a friend request", false); wait("the request") { note(Notifier.FRIENDS) != null }
        assertEquals(listOf("sent you a friend request"), lines(Notifier.FRIENDS)); assertNull(note(Notifier.FRIENDS)!!.actions)
    }

    @Test fun `a group notification names the sender once`() = runBlocking {
        g.alert("gc", maya, "no plans club", "Maya: hey", false); wait("the notification") { note("gc") != null }
        assertEquals(listOf("hey"), lines("gc"))
    }
}
