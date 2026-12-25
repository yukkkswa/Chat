package app.nookdm.chat.ui

import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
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
import app.nookdm.chat.work.Notifier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The whole app. [link] is the chat a tapped notification asked for. Tests reach the navigation through [onUi]. */
@Composable
fun NookRoot(graph: Graph, link: StateFlow<String>, onUi: (Ui) -> Unit = {}, onLink: () -> Unit) {
    val model: AppModel = viewModel { AppModel(graph) }
    val snap by model.snap.collectAsStateWithLifecycle()
    val welcome by graph.welcome.collectAsStateWithLifecycle()
    // Each account gets its own screens, so nothing of the last one is left open.
    key(snap.device.session) { World(model, snap, welcome, link, onUi, onLink) }
}

@Composable
private fun World(model: AppModel, snap: Snap, welcome: Welcome, link: StateFlow<String>, onUi: (Ui) -> Unit, onLink: () -> Unit) {
    val graph = model.graph
    val nav = rememberNavController(); val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(snap)
    val u = remember(nav, model) { Ui(model, nav, scope) { current.settings.theme != "discord" } }
    LaunchedEffect(u) { onUi(u) }
    val inside = snap.device.session != null
    val theme = if (inside) snap.settings.theme else snap.device.theme
    val skin = remember(theme) { Skins.of(theme) }
    CompositionLocalProvider(LocalSnap provides snap, LocalUi provides u) {
        NookTheme(skin, snap.settings.motion) {
            Box(Modifier.fillMaxSize().background(skin.deep)) {
                val w = welcome
                if (w is Welcome.Offer) AuthFlow(w)
                else if (w == Welcome.Done && snap.loaded && !inside) AuthFlow(null)
                else if (w == Welcome.Done && snap.loaded) {
                    val asked by link.collectAsStateWithLifecycle()
                    val call by graph.calls.state.collectAsStateWithLifecycle(); val full = call?.small == false
                    MicGate()
                    Column(Modifier.fillMaxSize()) {
                        val strip = call?.takeIf { it.small && it.on }
                        if (strip != null) CallStrip(strip)
                        Box(Modifier.weight(1f).then(if (strip != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) { Pages(nav, u) }
                    }
                    // Waits for the graph above to be in place.
                    LaunchedEffect(asked) { if (asked.isEmpty()) return@LaunchedEffect; graph.calls.small(true); if (asked == Notifier.FRIENDS) u.go(Ui.FRIENDS) else if (graph.repo.chat(asked) != null) { u.open(asked) } else u.home(); onLink() }
                    LaunchedEffect(Unit) { if (graph.repo.device.value.lastSeenVersion != BuildConfig.VERSION_NAME) { u.show(Sheet.WhatsNew); u.model.run { graph.repo.editDevice { it.copy(lastSeenVersion = BuildConfig.VERSION_NAME) } } } }
                    // A call covers everything else. That also keeps chats out of sight when the phone is locked.
                    if (!full) { SheetHost(); EffectHost(); BannerHost() }
                    AnimatedContent(call.takeIf { full }, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) }, contentKey = { it != null }, label = "call") { c -> if (c != null) CallScreen(c) }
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

/** A message from a chat you aren't in slides down from the top. */
@Composable
private fun BannerHost() {
    val u = ui; val s = skin
    var last by remember { mutableStateOf<Banner?>(null) }; var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { u.graph.banners.collect { last = it; on = true } }
    LaunchedEffect(last) { if (last != null) { delay(4200); on = false } }
    // Opening the chat it is about is as good as reading it.
    val viewing by u.graph.viewing.collectAsState()
    LaunchedEffect(viewing) { if (viewing != null && viewing == last?.chatId) on = false }
    AnimatedVisibility(on && last != null, Modifier.fillMaxWidth(), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        val b = last ?: return@AnimatedVisibility
        val tap = Modifier.clickable { on = false; if (b.chatId.isEmpty()) u.go(Ui.FRIENDS) else u.open(b.chatId) }
        // Each app drops its own kind of card: Discord's flat slab, Signal's rounded one, Telegram's floating pill.
        val shape = RoundedCornerShape(when (s.id) { "telegram" -> 26.dp; "signal" -> 18.dp; else -> 10.dp })
        val card = Modifier.statusBarsPadding().padding(horizontal = if (s.id == "discord") 6.dp else 10.dp, vertical = 6.dp).shadow(12.dp, shape)
            .background(s.sheet, shape).then(if (s.id == "telegram") Modifier.border(1.dp, Color.White.copy(alpha = .1f), shape) else Modifier)
        Row(card.then(tap).fillMaxWidth().padding(13.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Avatar(b.person, if (s.id == "discord") 36.dp else 44.dp, deco = false, ring = s.card)
            Column(Modifier.weight(1f)) { Txt(b.title, size = if (s.id == "discord") 14.5f else 15.5f, color = s.bright, weight = if (s.id == "signal") FontWeight.SemiBold else FontWeight.Bold, lines = 1); Txt(b.text, size = 14.5f, color = s.soft, lines = if (s.id == "discord") 2 else 1) }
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
