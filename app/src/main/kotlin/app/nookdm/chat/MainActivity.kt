package app.nookdm.chat

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.app.KeyguardManager
import android.text.format.DateFormat
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import app.nookdm.chat.engine.Dev
import app.nookdm.chat.ui.Clock
import app.nookdm.chat.ui.NookRoot
import app.nookdm.chat.work.Notifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val link = MutableStateFlow("")
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { graph.welcome.value == Welcome.Checking }
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        // Developer Mode lasts as long as the app is open. A rotation isn't closing it.
        if (savedInstanceState == null) { Dev.reset(); follow(intent) }
        // A call may be answered without unlocking the phone. Everything else stays behind the lock.
        overLock(graph.calls.busy)
        lifecycleScope.launch {
            var over = false
            graph.calls.state.map { it != null && !it.small }.distinctUntilChanged().collect { on ->
                // The chats are right behind a call that ends on the lock screen, so the app leaves with it.
                if (over && !on && getSystemService(KeyguardManager::class.java).isKeyguardLocked) moveTaskToBack(true)
                over = on; overLock(on)
            }
        }
        setContent { NookRoot(graph, link) { link.value = "" } }
        // Asked once, when there is something to notify about: after the first launch is settled.
        if (Build.VERSION.SDK_INT >= 33 && savedInstanceState == null) lifecycleScope.launch { graph.welcome.first { it == Welcome.Done }; if (!graph.notifier.allowed) permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    override fun onStart() { super.onStart(); Clock.use24 = DateFormat.is24HourFormat(this) }
    override fun onDestroy() { if (isFinishing) Dev.reset(); super.onDestroy() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); follow(intent) }

    @Suppress("DEPRECATION")
    private fun overLock(on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(on); setTurnScreenOn(on) } else if (on) window.addFlags(f) else window.clearFlags(f)
    }

    private fun follow(i: Intent?) {
        val call = i?.getStringExtra(Notifier.EXTRA_CALL)
        if (call != null) { graph.calls.small(false); if (i.action == Notifier.ANSWER) graph.calls.answer(call) }
        i?.getStringExtra(Notifier.EXTRA_CHAT)?.let { link.value = it }
    }
}
