package app.nookdm.chat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.nookdm.chat.Banner
import app.nookdm.chat.BuildConfig
import app.nookdm.chat.Graph
import app.nookdm.chat.Welcome
import app.nookdm.chat.data.Backup
import app.nookdm.chat.data.Relation
import app.nookdm.chat.work.Notifier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The whole app. [link] is the chat a tapped notification asked for. Tests reach the navigation through [onUi]. */
@Composable
fun NookRoot(graph: Graph, link: StateFlow<String>, onUi: (Ui) -> Unit = {}, onLink: () -> Unit) {
    val model: AppModel = viewModel { AppModel(graph) }
    val snap by model.snap.collectAsStateWithLifecycle()
    val nav = rememberNavController(); val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(snap)
    val u = remember(nav, model) { Ui(model, nav, scope) { current.settings.theme != "discord" } }
    LaunchedEffect(u) { onUi(u) }
    val skin = remember(snap.settings.theme) { Skins.of(snap.settings.theme) }
    val welcome by graph.welcome.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalSnap provides snap, LocalUi provides u) {
        NookTheme(skin, snap.settings.motion) {
            Box(Modifier.fillMaxSize().background(skin.deep)) {
                val w = welcome
                if (w is Welcome.Offer) WelcomeScreen(w.found)
                else if (w == Welcome.Done && snap.loaded) {
                    val asked by link.collectAsStateWithLifecycle()
                    Pages(nav, u)
                    // Waits for the graph above to be in place.
                    LaunchedEffect(asked) { if (asked.isEmpty()) return@LaunchedEffect; if (asked == Notifier.FRIENDS) u.go(Ui.FRIENDS) else if (graph.repo.chat(asked) != null) { u.open(asked) } else u.home(); onLink() }
                    LaunchedEffect(Unit) { if (graph.repo.prefs.value.lastSeenVersion != BuildConfig.VERSION_NAME) { u.show(Sheet.WhatsNew); u.model.run { graph.repo.editPrefs { it.copy(lastSeenVersion = BuildConfig.VERSION_NAME) } } } }
                    SheetHost()
                    BannerHost()
                }
                Toast()
            }
        }
    }
}

@Composable
private fun Pages(nav: androidx.navigation.NavHostController, u: Ui) {
    val motion = LocalMotion.current
    NavHost(
        nav, MainRoute, Modifier.fillMaxSize(),
        enterTransition = { if (motion) slideInHorizontally(tween(260)) { it / 5 } + fadeIn(tween(180)) else EnterTransition.None }, exitTransition = { if (motion) fadeOut(tween(160)) else ExitTransition.None },
        popEnterTransition = { if (motion) fadeIn(tween(180)) else EnterTransition.None }, popExitTransition = { if (motion) slideOutHorizontally(tween(240)) { it / 4 } + fadeOut(tween(200)) else ExitTransition.None },
    ) {
        composable<MainRoute> { MainScreen() }
        composable<ChatRoute> { val r = it.toRoute<ChatRoute>(); ChatScreen(r.id, r.message) }
        composable<ProfileRoute> { ProfileScreen(it.toRoute<ProfileRoute>().id) }
        composable<DossierRoute> { DossierScreen(it.toRoute<DossierRoute>().id) }
        composable<PageRoute> { SettingsPage(it.toRoute<PageRoute>().page) }
        composable<AddFriendRoute> { AddFriendScreen() }
    }
}

/** The first launch, and the first one after a reinstall. */
@Composable
fun WelcomeScreen(found: Backup?) {
    val s = skin; val u = ui; val g = u.graph
    var busy by remember { mutableStateOf(false) }
    fun bring(b: Backup) { busy = true; u.model.run { g.restore(b) } }
    val pick = rememberPickBackup { bring(it) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp), Arrangement.Bottom, Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f)); Twemoji("👋", 86.dp, true); Spacer(Modifier.height(24.dp))
        Txt("Welcome to Nook", size = 31f, color = s.bright, weight = FontWeight.ExtraBold, align = TextAlign.Center)
        Txt(if (found != null) "There's a backup on this phone with ${count(found.people.count { it.relation == Relation.FRIEND }, "friend")} and ${count(found.messages.size, "message")}." else "If you had Nook before, bring everything back from **nook-backup.json** in Documents/Nook. If there are several, pick the newest.", Modifier.padding(top = 10.dp).widthIn(max = 340.dp), 16f, s.soft, align = TextAlign.Center, rich = true)
        Spacer(Modifier.weight(1f))
        Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(10.dp)) {
            if (found != null) Btn(if (busy) "Restoring..." else "Restore my chats", Modifier.fillMaxWidth(), enabled = !busy) { bring(found) }
            Btn("Start fresh", Modifier.fillMaxWidth(), if (found != null) Tone.SOFT else Tone.MAIN, enabled = !busy) { busy = true; u.model.run { g.startFresh() } }
            Btn("Choose a backup file", Modifier.fillMaxWidth(), Tone.SOFT, Ic.up, enabled = !busy) { pick() }
        }
    }
}

/** A message from a chat you aren't in slides down from the top. */
@Composable
private fun BannerHost() {
    val u = ui; val s = skin
    var last by remember { mutableStateOf<Banner?>(null) }; var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { u.graph.banners.collect { last = it; on = true } }
    LaunchedEffect(last) { if (last != null) { delay(4200); on = false } }
    AnimatedVisibility(on && last != null, Modifier.fillMaxWidth(), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        val b = last ?: return@AnimatedVisibility
        Row(Modifier.statusBarsPadding().padding(10.dp).shadow(12.dp, RoundedCornerShape(18.dp)).background(s.card).clickable { on = false; if (b.chatId.isEmpty()) u.go(Ui.FRIENDS) else u.open(b.chatId) }.fillMaxWidth().padding(13.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Avatar(b.person, 40.dp, deco = false, ring = s.card); Column(Modifier.weight(1f)) { Txt(b.title, size = 15.5f, color = s.bright, weight = FontWeight.Bold, lines = 1); Txt(b.text, size = 14.5f, color = s.soft, lines = 2) }
        }
    }
}

@Composable
private fun Toast() {
    val u = ui; val s = skin
    var text by remember { mutableStateOf("") }
    LaunchedEffect(u.toast) { if (u.toast.isNotEmpty()) text = u.toast }
    Box(Modifier.fillMaxSize().imePadding().navigationBarsPadding().padding(bottom = 92.dp), Alignment.BottomCenter) { AnimatedVisibility(u.toast.isNotEmpty(), enter = fadeIn() + scaleIn(initialScale = .9f), exit = fadeOut()) { Box(Modifier.padding(horizontal = 26.dp).shadow(8.dp, CircleShape).background(s.button).padding(horizontal = 19.dp, vertical = 12.dp)) { Txt(text, color = androidx.compose.ui.graphics.Color.White, weight = FontWeight.Medium, align = TextAlign.Center) } } }
}
