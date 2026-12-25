package app.nookdm.chat

import androidx.activity.compose.setContent
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.nookdm.chat.data.NewAccount
import app.nookdm.chat.engine.Call
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.Dev
import app.nookdm.chat.engine.Live
import app.nookdm.chat.ui.NookRoot
import app.nookdm.chat.ui.Sheet
import app.nookdm.chat.ui.Ui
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
        warm(); rule.mainClock.autoAdvance = false
        until("the first look for a backup") { graph.welcome.value != Welcome.Checking }
        runBlocking { graph.restore(Demo.backup(theme)) }; shot("a0claim"); runBlocking { graph.auth.signUp(NewAccount("sam.wise@example.com", "samwise", "Sam", "not-a-real-one", claim = true)); graph.repo.editDevice { it.copy(lastSeenVersion = BuildConfig.VERSION_NAME, autosave = false) } }
        rule.activity.runOnUiThread { rule.activity.setContent { NookRoot(rule.activity.graph, MutableStateFlow(""), { ui = it }) {} } }
        until("the app") { ::ui.isInitialized && ui.graph.repo.lasts.value.size == 5 }
        settle(1500)
    }
    protected fun go(f: Ui.() -> Unit) { rule.runOnUiThread { ui.f() }; settle() }

    @Test open fun main() {
        start()
        go { closeAll() }; shot("1home"); go { open("maya") }; shot("2chat"); go { back(); open("gc") }; shot("3group"); go { back(); profile("maya") }; shot("4profile"); go { home(); go(Ui.YOU) }; shot("5settings"); go { go(Ui.STORE) }; shot("6store")
        go { home(); open("gc") }; dots("gc", "maya", "theo"); shot("3typing"); dots("gc"); go { home() }; runBlocking { graph.banners.emit(Banner("maya", graph.repo.friend("maya"), "Maya", "ok watch this")) }; shot("3banner"); go { home(); open("maya", "m2") }; shot("2jump"); go { home() }
        more()
    }
    open fun more() {}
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
        go { go(Ui.FRIENDS) }; shot("7friends"); for (p in listOf("account", "look")) { go { home(); page(p) }; shot("page-$p") }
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
