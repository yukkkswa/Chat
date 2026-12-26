package app.nookdm.chat

import androidx.activity.compose.setContent
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import app.nookdm.chat.audio.*
import app.nookdm.chat.data.*
import app.nookdm.chat.engine.Call
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.Dev
import app.nookdm.chat.engine.Eyes
import app.nookdm.chat.engine.Film
import app.nookdm.chat.engine.Live
import app.nookdm.chat.engine.Ongoing
import app.nookdm.chat.engine.Stage
import app.nookdm.chat.ui.NookRoot
import app.nookdm.chat.ui.Sheet
import app.nookdm.chat.ui.Ui
import app.nookdm.chat.ui.react
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opens the real app in one theme and walks through its screens. Pictures land in app/build/shots when Roborazzi records. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w392dp-h850dp-xhdpi")
abstract class Shots(private val theme: String) {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    protected lateinit var ui: Ui
    protected val graph get() = rule.activity.graph

    /** Gives Room, coroutines and pictures real time, then moves the clock along. */
    protected fun settle(ms: Long = 700) { repeat((ms / 50).toInt()) { Thread.sleep(50); shadowOf(android.os.Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(48) } }
    protected fun until(what: String, max: Int = 200, ok: () -> Boolean) { repeat(max) { if (ok()) return; settle(100) }; throw ComposeTimeoutException("Waited too long for $what") }
    protected fun shot(name: String) { settle(900); captureScreenRoboImage("build/shots/$theme-$name.png") }

    /** Robolectric looks up its buffer classes the first time it needs one, and aborts the whole process if two threads get there together. This does it once, before anything is drawn. */
    private fun warm() { val b = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888); b.copyPixelsToBuffer(java.nio.ByteBuffer.allocate(4)); b.recycle() }

    protected fun start() {
        app.nookdm.chat.engine.Own.still = true; warm(); rule.mainClock.autoAdvance = false
        until("the first look for a backup") { graph.welcome.value != Welcome.Checking }
        runBlocking { graph.restore(Demo.backup(theme)) }; shot("a0claim"); runBlocking { graph.auth.signUp(NewAccount("sam.wise@example.com", "samwise", "Sam", "not-a-real-one", claim = true)); graph.repo.editDevice { it.copy(lastSeenVersion = BuildConfig.VERSION_NAME, autosave = false) } }
        rule.activity.runOnUiThread { rule.activity.setContent { NookRoot(rule.activity.graph, MutableStateFlow(""), { ui = it }) {} } }
        until("the app") { ::ui.isInitialized && ui.graph.repo.lasts.value.size == 5 }
        settle(1500)
    }
    /** Scrolls until [text] is near the top. The usual helper needs a clock that runs by itself. */
    protected fun reveal(text: String) { val y = rule.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y; rule.onAllNodes(hasScrollAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, y - 400f) }; settle(1500) }
    protected fun go(f: Ui.() -> Unit) { rule.runOnUiThread { ui.f() }; settle() }

    @Test open fun main() {
        start()
        go { closeAll() }; shot("1home"); go { open("maya") }; shot("2chat"); go { back(); open("gc") }; shot("3group"); go { back(); profile("maya") }; shot("4profile"); go { home(); go(Ui.YOU) }; shot("5settings"); go { go(Ui.STORE) }; shot("6store")
        go { home(); open("gc") }; dots("gc", "maya", "theo"); shot("3typing"); dots("gc"); go { home() }; runBlocking { graph.banners.emit(Banner("maya", graph.repo.friend("maya"), "Maya", "ok watch this")) }; shot("3banner"); go { home(); open("maya", "m2") }; shot("2jump"); go { home() }
        news(); extras(); calls(); year(); more()
    }
    /** Pretends the voice note is half way, without asking Gemini. */
    @Suppress("UNCHECKED_CAST") private fun playing(p: Playing? = Playing("m8", Playback.PLAYING, 5200, 11_000)) {
        fun state(n: String) = graph.voices.javaClass.getDeclaredField(n).apply { isAccessible = true }.get(graph.voices) as MutableStateFlow<Any?>
        state("_clips").value = mapOf("m8" to Clip(11_000, FloatArray(40) { i -> .2f + (i * 7 % 9) / 11f })); state("_now").value = p
    }

    /** Polls, a voice note that is playing, and stories where the theme has them. */
    private fun news() {
        val now = System.currentTimeMillis(); val v = listOf("maya", "theo")
        runBlocking {
            graph.repo.addMessage(Message("p1", "gc", "theo", "", now - 50_000, Media(Media.POLL, title = "where are we eating friday", poll = Poll(listOf(Choice("that noodle place", v), Choice("pizza", listOf("rin")), Choice("someone cooks"))))))
            graph.repo.addMessage(Message("p2", "gc", ME, "", now - 40_000, Media(Media.POLL, title = "Which day works?", poll = Poll(listOf(Choice("Friday", listOf("theo", ME)), Choice("Saturday", listOf("maya", ME)), Choice("Sunday")), true))))
        }
        go { closeAll(); home(); open("gc") }; shot("n1polls"); go { show(Sheet.Votes("p2")) }; shot("n2votes"); go { closeAll(); show(Sheet.NewPoll {}) }; shot("n3newpoll"); go { closeAll(); home() }
        playing(); go { open("maya", "m8") }; shot("n0voice"); playing(null); go { home() }
        if (theme == "discord") return
        runBlocking {
            graph.repo.addStory(Story("s1", "theo", text = "why is it so loud here", hue = 1, ts = now - HOUR)); graph.repo.addStory(Story("s2", "maya", Story.SONG, "Midnight City", by = "M83", hue = 2, ts = now - 2 * HOUR)); graph.repo.addStory(Story("s3", "jonah", text = "long day", hue = 3, ts = now - 5 * HOUR, seen = true))
        }
        go { go(if (theme == "signal") Ui.STORIES else Ui.HOME) }; shot("n4stories"); go { story("theo") }; shot("n5viewer"); go { closeAll(); show(Sheet.NewStory) }; shot("n6newstory"); go { closeAll() }
        runBlocking { graph.repo.addStory(Story("s4", ME, text = "finally weekend", hue = 4, ts = now - HOUR, seen = true, views = v, likes = listOf(Reaction("❤️", listOf("maya"))))) }
        go { story(ME) }; shot("n7mine"); go { closeAll(); open("theo") }
        runBlocking { graph.repo.addMessage(Message("q1", "theo", "theo", "same", now, reply = Reply(Story.REF + "s4", ME, "finally weekend"))) }; shot("n8quote"); go { home() }
    }
    open fun more() {}
    /** Ringing, talking, and what is left of it, without calling anybody. */
    @Suppress("UNCHECKED_CAST") private fun calls() {
        val now = System.currentTimeMillis(); val f = graph.calls.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(graph.calls) as MutableStateFlow<Ongoing?>
        fun c(incoming: Boolean, stage: Stage, more: Ongoing.() -> Ongoing = { this }) { f.value = Ongoing("c1", "maya", incoming, stage, if (stage == Stage.LIVE) System.currentTimeMillis() - 83_000 else 0).more() }
        go { home() }; c(true, Stage.RINGING); shot("c1incoming"); c(false, Stage.RINGING); shot("c2calling"); c(false, Stage.LIVE) { copy(theirs = true, loud = true) }; shot("c3live"); c(false, Stage.LIVE) { copy(muted = true, weak = true) }; shot("c4muted")
        if (theme == "discord") {
            c(false, Stage.LIVE) { copy(theirs = true, film = Film("dQw4w9WgXcQ", "93% fail then GG, live reaction", "clips", 74, 214, true, eyes = Eyes.READY)) }; shot("c8watch"); c(false, Stage.LIVE); settle(300)
            rule.onNode(androidx.compose.ui.test.hasContentDescription("Watch Together")).performClick(); shot("c9pick")
        }
        c(false, Stage.ENDED) { copy(note = "Google refused the API key for calls.", broken = true, since = 0) }; shot("c5broken")
        fun put(id: String, who: String, kind: String, w: Int = 0) = runBlocking { graph.repo.addMessage(Message(id, "jonah", who, "", now - 400_000 + w, Media(Media.CALL, kind = kind, w = w))) }
        put("k1", ME, Media.TALKED, 754); put("k2", "jonah", Media.MISSED); put("k3", ME, Media.MISSED); put("k4", "jonah", Media.DECLINED); put("k5", "jonah", Media.TALKED, 41)
        c(false, Stage.LIVE) { copy(small = true) }; go { open("jonah") }; shot("c6chat"); f.value = null
        if (theme == "signal") { go { go(Ui.CALLS) }; shot("c7list") } else if (theme == "telegram") { go { home(); page("calls") }; shot("c7list") }
        go { home() }
    }
    /** A year with something in it, page by page. */
    private fun year() {
        val y = java.time.LocalDate.now().year; val z = java.time.ZoneId.systemDefault(); fun t(m: Int, d: Int, h: Int, min: Int) = java.time.LocalDateTime.of(y, m, d, h, min).atZone(z).toInstant().toEpochMilli()
        runBlocking { graph.repo.db.messages().putAll((0 until 40).map { Message("yr$it", if (it % 3 == 0) "theo" else "maya", if (it % 4 == 0) "theo" else ME, if (it % 2 == 0) "literally 🔥" else "okay 💀", t(1, 1 + it % 9, 0, it), accountId = graph.repo.session.value!!) }) }
        runBlocking { graph.repo.addMessage(Message("yrz", "jonah", ME, "happy holidays", System.currentTimeMillis())) }
        go { home(); go(Ui.HOME) }; if (app.nookdm.chat.engine.recapYear(System.currentTimeMillis()) == y) { until("the note") { rule.onAllNodes(androidx.compose.ui.test.hasText("Your $y", substring = true)).fetchSemanticsNodes().isNotEmpty() }; shot("y0note") }
        go { show(Sheet.Recap(y)) }; settle(1500)
        for (i in 1..7) { if (rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Your $y", substring = true)).fetchSemanticsNodes().isEmpty()) break; shot("y$i"); rule.onNode(androidx.compose.ui.test.hasContentDescription("Your $y", substring = true)).performSemanticsAction(SemanticsActions.OnClick); settle(1200) }
        go { closeAll(); home() }
    }
    /** What only this theme has. */
    private fun extras() {
        val now = System.currentTimeMillis(); var n = 0
        fun put(who: String, text: String = "", media: Media? = null, more: Message.() -> Message = { this }) = runBlocking { n++; graph.repo.addMessage(Message("x$n", "theo", who, text, now - 60_000 + n * 1000, media).more()) }
        when (theme) {
            "discord" -> {
                put(ME, "i passed") { copy(reactions = listOf(Reaction("🔥", listOf("theo", ME), listOf("theo")), Reaction("👍", listOf("theo")))) }
                go { open("theo") }; shot("x1super"); go { fly("🔥", androidx.compose.ui.geometry.Offset(400f, 1100f)) }; captureScreenRoboImage("build/shots/$theme-x2burst.png"); settle(2000); go { react("x1", "💀", true) }; shot("x3react")
            }
            "signal" -> {
                runBlocking { graph.engine.setTimer("theo", 7 * DAY).join() }
                put("theo", "did you see the thing i sent") { copy(lasts = DAY, goneAt = now + DAY / 2) }; put(ME, "not yet") { copy(lasts = DAY, goneAt = now + DAY / 5) }; put("theo", "", Media(Media.IMAGE, "https://images.pexels.com/x.jpg", "cold coffee", once = Media.SEALED)); put("theo", "", Media(Media.IMAGE, title = "cold coffee", once = Media.OPENED)); put(ME, "", Media(Media.IMAGE, "https://images.pexels.com/x.jpg", once = Media.SEALED))
                go { open("theo") }; shot("x1chat"); go { show(Sheet.Timer("theo")) }; shot("x2timer"); go { closeAll(); profile("theo") }; shot("x3profile")
            }
            else -> {
                put(ME, "", Media(Media.DICE, title = "🎲", w = 5)); put("theo", "", Media(Media.DICE, title = "🎯", w = 6)); put(ME, "", Media(Media.DICE, title = "🏀", w = 5)); put("theo", "", Media(Media.DICE, title = "🎳", w = 4)); go { open("theo") }; shot("x1dice")
                put(ME, "", Media(Media.DICE, title = "⚽", w = 5)); put("theo", "", Media(Media.DICE, title = "🎰", w = 64)); put("theo", "", Media(Media.PRESENT, title = "bear", by = "so you sleep better")); put(ME, "happy birthday") { copy(effect = "🎉") }; go { open("theo", "x7") }; shot("x2gift")
                put("theo", "", Media(Media.ROUND, "https://videos.pexels.com/x.mp4", "okay so um look at this", w = 7, credit = "Video by Ann on Pexels")); put(ME, "", Media(Media.PRESENT, title = "rocket")); go { open("theo", "x10") }; shot("x3round")
                go { fly("❤️") }; repeat(9) { rule.mainClock.advanceTimeBy(100) }; captureScreenRoboImage("build/shots/$theme-x4effect.png"); settle(3500); go { show(Sheet.Presents("theo")) }; shot("x5presents"); go { closeAll(); profile("theo") }; shot("x6profile")
            }
        }
        go { closeAll(); home() }
    }
    /** Puts dots in a chat without asking Gemini. */
    @Suppress("UNCHECKED_CAST") private fun dots(id: String, vararg who: String) { val f = graph.engine.javaClass.getDeclaredField("_live").apply { isAccessible = true }.get(graph.engine) as MutableStateFlow<Map<String, Live>>; f.value = if (who.isEmpty()) emptyMap() else mapOf(id to Live(who.toList())) }
    /** The screens you see without an account. */
    protected fun door() {
        runBlocking { graph.auth.logOut() }; settle(1500); shot("a1landing")
        rule.onNodeWithText("Log In").performClick(); settle(); shot("a2login"); rule.onNodeWithText("Log In").performClick(); settle(); shot("a3login-errors")
        rule.onNodeWithText("Need an account? Sign up").performClick(); settle(); shot("a4signup"); rule.onNodeWithText("Sign Up").performClick(); settle(); shot("a5signup-errors")
    }
}

@RunWith(RobolectricTestRunner::class) class TelegramShots : Shots("telegram") {
    override fun more() {
        go { profile("theo") }; shot("4birthday"); go { home(); go(Ui.FRIENDS) }; shot("7friends"); for (p in listOf("account", "look")) { go { home(); page(p) }; shot("page-$p") }
        go { home(); show(Sheet.EditMe) }; shot("7edit"); go { closeAll(); addFriend() }; shot("8add"); for (k in listOf(Catalog.BANNER, Catalog.PLATE, Catalog.BADGE, Catalog.FX)) { go { home(); go(Ui.STORE); storeTab = k }; shot("store-$k") }
        door()
    }
}
@RunWith(RobolectricTestRunner::class) class SignalShots : Shots("signal") {
    override fun more() { go { go(Ui.FRIENDS) }; shot("7friends"); for (p in listOf("account", "status", "chat", "data", "about", "look")) { go { home(); page(p) }; shot("page-$p") }; door() }
}
@RunWith(RobolectricTestRunner::class) class DiscordShots : Shots("discord") {
    override fun more() {
        go { home(); go(Ui.FRIENDS) }; shot("7friends")
        for (p in listOf("keys", "look", "notif")) { go { home(); page(p) }; shot("page-$p") }
        go { home(); dossier("maya") }; shot("8dossier")
        app.nookdm.chat.engine.Dev.unlock(); for (s in app.nookdm.chat.engine.Scene.entries) app.nookdm.chat.engine.Dev.toggle("maya", s)
        go { home(); dossier("maya") }; reveal("Their own life"); shot("8life"); reveal("What they notice about you"); shot("8notice"); go { home(); page("dev") }; reveal("Storyline"); shot("8scenes"); app.nookdm.chat.engine.Dev.reset()
        go { home(); show(Sheet.Inspect(Catalog.find(Catalog.DECO, "arc")!!)) }; shot("9inspect")
        go { closeAll(); show(Sheet.Spin(Catalog.cases[0])) }; shot("9case")
        go { closeAll(); show(Sheet.WhatsNew) }; shot("9new")
        go { closeAll(); open("maya") }; go { show(Sheet.MessageMenu(kotlinx.coroutines.runBlocking { graph.repo.db.messages().get("m6")!! }) {}) }; shot("9menu")
        go { closeAll(); show(Sheet.GroupEdit("")) }; shot("9groupedit")
        go { closeAll(); show(Sheet.Accounts) }; shot("9accounts"); go { closeAll(); show(Sheet.DeleteAccount) }; shot("9delete")
        for (p in listOf("account", "about")) { go { home(); page(p) }; shot("page-$p") }
        go { home(); profile("me") }; shot("4me")
        Dev.unlock(); Dev.log { Call(System.currentTimeMillis(), "gemini-flash", 200, 2140, 1830, 212, 24, "be maya", "nah ||| im good") }; go { home(); page("dev") }; shot("page-dev"); go { show(Sheet.TestCall("maya")) }; shot("9testcall"); go { closeAll() }; Dev.reset()
        door()
    }
}
