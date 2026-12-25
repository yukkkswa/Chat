package app.nookdm.chat

import androidx.activity.compose.setContent
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.nookdm.chat.engine.Catalog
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

    protected fun start() {
        rule.mainClock.autoAdvance = false
        until("the first look for a backup") { graph.welcome.value != Welcome.Checking }
        runBlocking { graph.restore(Demo.backup(theme)) }
        rule.activity.runOnUiThread { rule.activity.setContent { NookRoot(rule.activity.graph, MutableStateFlow(""), { ui = it }) {} } }
        until("the app") { ::ui.isInitialized && ui.graph.repo.lasts.value.size == 5 }
        settle(1500)
    }
    protected fun go(f: Ui.() -> Unit) { rule.runOnUiThread { ui.f() }; settle() }

    @Test fun main() {
        start()
        go { closeAll() }; shot("1home"); go { open("maya") }; shot("2chat"); go { back(); open("gc") }; shot("3group"); go { back(); profile("maya") }; shot("4profile"); go { home(); go(Ui.YOU) }; shot("5settings"); go { go(Ui.STORE) }; shot("6store")
        more()
    }
    open fun more() {}
}

@RunWith(RobolectricTestRunner::class) class WhatsAppShots : Shots("whatsapp")
@RunWith(RobolectricTestRunner::class) class TelegramShots : Shots("telegram")
@RunWith(RobolectricTestRunner::class) class SignalShots : Shots("signal") { override fun more() { go { go(Ui.FRIENDS) }; shot("7friends") } }
@RunWith(RobolectricTestRunner::class) class IMessageShots : Shots("imessage") { override fun more() { for (p in listOf("status", "chat", "data", "about")) { go { home(); page(p) }; shot("page-$p") } } }
@RunWith(RobolectricTestRunner::class) class SlackShots : Shots("slack") { override fun more() { go { home(); show(Sheet.EditMe) }; shot("7edit"); go { closeAll(); addFriend() }; shot("8add") } }
@RunWith(RobolectricTestRunner::class) class LanternShots : Shots("lantern") { override fun more() { for (k in listOf(Catalog.BANNER, Catalog.PLATE, Catalog.BADGE, Catalog.FX)) { go { storeTab = k }; shot("store-$k") } } }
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
    }
}
