package app.nookdm.chat.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nookdm.chat.audio.Playback
import app.nookdm.chat.audio.VoiceNotes
import app.nookdm.chat.data.Story
import app.nookdm.chat.engine.pollsIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.lifecycle.viewmodel.compose.viewModel
import app.nookdm.chat.data.Chat
import app.nookdm.chat.data.Group
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Media
import app.nookdm.chat.engine.EFFECTS
import app.nookdm.chat.engine.burstsIn
import app.nookdm.chat.engine.effectsIn
import app.nookdm.chat.engine.onceIn
import app.nookdm.chat.engine.playIn
import app.nookdm.chat.engine.timerShort
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.SYS
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.Emoji
import app.nookdm.chat.engine.Track
import app.nookdm.chat.engine.World
import app.nookdm.chat.engine.hash
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One line of the log. The list runs newest first. */
private sealed interface Entry {
    val key: String
    data class Msg(val m: Message, val first: Boolean, val last: Boolean) : Entry { override val key get() = m.id }
    data class Sys(val m: Message) : Entry { override val key get() = m.id }
    data class Day(val ts: Long) : Entry { override val key get() = "d" + Clock.day(ts) }
    data object New : Entry { override val key = "new" }
    data object Typing : Entry { override val key = "typing" }
    data object Failed : Entry { override val key = "failed" }
    data class Seen(val m: Message) : Entry { override val key = "seen" }
    data object Start : Entry { override val key = "start" }
}

/** How long someone can go on under one name and picture. Discord allows seven minutes, the others five. */
private fun span(theme: String) = if (theme == "discord") 7 * MINUTE else 5 * MINUTE

/** A call is a line in the chat everywhere but in Telegram, which has a bubble for it. */
private fun happened(m: Message, theme: String) = m.media?.type == Media.CALL && theme != "telegram"

private fun breaks(old: Message?, new: Message?, newest: String, theme: String) = old == null || new == null || happened(old, theme) || happened(new, theme) || old.sender != new.sender || new.ts - old.ts > span(theme) || theme == "discord" && new.reply != null || new.id == newest || Clock.day(old.ts) != Clock.day(new.ts)

private fun entries(list: List<Message>, whole: Boolean, newest: String, typing: Boolean, failed: Boolean, theme: String): List<Entry> = buildList {
    if (failed) add(Entry.Failed)
    if (typing) add(Entry.Typing)
    val top = list.firstOrNull()
    if (top?.mine == true && !failed && theme == "discord" && top.media?.type != Media.CALL) add(Entry.Seen(top))
    for ((i, m) in list.withIndex()) {
        val older = list.getOrNull(i + 1)
        add(if (m.sender == SYS || happened(m, theme)) Entry.Sys(m) else Entry.Msg(m, breaks(older, m, newest, theme), breaks(m, list.getOrNull(i - 1), newest, theme)))
        if (m.id == newest) add(Entry.New)
        if (older == null && whole || older != null && Clock.day(older.ts) != Clock.day(m.ts)) add(Entry.Day(m.ts))
    }
    if (whole) add(Entry.Start)
}

@Composable
fun ChatScreen(id: String, jumpTo: String) {
    val s = skin; val u = ui; val x = snap
    val vm: ChatModel = viewModel(key = id) { ChatModel(u.graph, id) }
    val c = x.chat(id)
    if (c == null) { LaunchedEffect(x.loaded) { if (x.loaded) u.back() }; Box(Modifier.fillMaxSize().background(s.chat)); return }
    DisposableEffect(id) { u.graph.show(id); onDispose { u.graph.hide(id) } }
    LaunchedEffect(jumpTo) { if (jumpTo.isNotEmpty()) vm.jump(jumpTo) }
    // What comes in while Nook is in the background counts as new when you're back.
    var left by rememberSaveable { mutableLongStateOf(0L) }
    LifecycleResumeEffect(id) { if (left > 0) vm.cameBack(left); left = 0; onPauseOrDispose { left = System.currentTimeMillis() } }
    val messages by vm.messages.collectAsStateWithLifecycle()
    val total by vm.total.collectAsStateWithLifecycle()
    val pinned by vm.pinned.collectAsStateWithLifecycle()
    val typers = x.typers(id); val error = x.live[id]?.error
    val list = messages.orEmpty()
    // Signal shows dots as a bubble, Discord above the message box and Telegram under the name.
    val bubble = typers.isNotEmpty() && s.id == "signal"
    val rows = remember(messages, total, vm.newest, bubble, error != null, s.id) { if (messages == null) emptyList() else entries(list, list.size >= total, vm.newest, bubble, error != null, s.id) }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var flash by remember { mutableStateOf("") }
    val target = vm.target
    var height by remember { mutableIntStateOf(0) }
    LaunchedEffect(target, rows) {
        if (target.isEmpty()) return@LaunchedEffect
        val i = rows.indexOfFirst { it.key == target }
        if (i < 0) return@LaunchedEffect
        // Far away it jumps close first, so the last stretch can glide.
        if (abs(i - state.firstVisibleItemIndex) > 30) state.scrollToItem(i, -height / 2)
        state.animateScrollToItem(i, -height / 2); flash = target; vm.target = ""
    }
    // Stay at the bottom when something new arrives, unless you scrolled up to read.
    val newestKey = list.firstOrNull()?.id
    var known by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(newestKey, bubble, error) {
        val first = known == null; known = newestKey
        if (first || target.isNotEmpty()) return@LaunchedEffect
        val sent = list.firstOrNull()?.let { it.mine && System.currentTimeMillis() - it.ts < 1500 } == true
        if (state.firstVisibleItemIndex > 2 && !sent) return@LaunchedEffect
        if (state.firstVisibleItemIndex > 20) state.scrollToItem(12)
        state.animateScrollToItem(0)
    }
    LaunchedEffect(state) { snapshotFlow { state.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) > totalItemsCount - 25 } }.collect { if (it) vm.older() } }
    val away by remember { derivedStateOf { state.firstVisibleItemIndex > 4 } }
    val atEnd by remember { derivedStateOf { state.firstVisibleItemIndex <= 1 } }
    val lineSeen by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.any { it.key == "new" } } }
    // Opening a chat with a lot to catch up on starts at the first message you missed. Discord offers a bar for that instead.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.newest, rows.isEmpty()) {
        if (opened || rows.isEmpty() || vm.newest.isEmpty()) return@LaunchedEffect
        opened = true
        val i = rows.indexOfFirst { it.key == "new" }
        if (!s.flat && jumpTo.isEmpty() && vm.missed > 7 && i > 0) state.scrollToItem(i, -(height * .72f).toInt())
    }
    // Once you have seen the line and are at the end, it fades away.
    LaunchedEffect(vm.newest, lineSeen, atEnd) { if (vm.newest.isNotEmpty() && lineSeen && atEnd) { delay(6000); vm.caughtUp() } }
    // What came in below while you were reading further up.
    var readTo by rememberSaveable { mutableLongStateOf(Long.MAX_VALUE) }
    LaunchedEffect(atEnd, newestKey) { if (atEnd && list.isNotEmpty()) readTo = list.first().ts }
    val below = remember(messages, readTo) { list.count { !it.mine && it.sender != SYS && it.ts > readTo } }
    BackHandler(vm.picker.isNotEmpty() || vm.finding) { if (vm.picker.isNotEmpty()) vm.picker = "" else vm.find(false) }

    val log: @Composable (PaddingValues) -> Unit = { pad ->
        val motion = LocalMotion.current
        LazyColumn(Modifier.fillMaxSize().onSizeChanged { height = it.height }, state, contentPadding = pad, reverseLayout = true) {
            items(rows, { it.key }, { it::class }) { e ->
                Box(if (motion) Modifier.animateItem(fadeInSpec = if (e is Entry.Msg) null else tween(220), placementSpec = spring(1f, 700f), fadeOutSpec = tween(220)) else Modifier) {
                    when (e) {
                        is Entry.Msg -> MessageRow(e.m, c, e.first, e.last, flash == e.m.id, { flash = "" }, vm)
                        is Entry.Sys -> if (e.m.media?.type == Media.CALL) CallLine(e.m) else SystemLine(e.m)
                        is Entry.Day -> DayLine(Clock.header(e.ts, x.now, s.id))
                        Entry.New -> NewLine(vm.missed)
                        Entry.Typing -> TypingBubble(c, typers)
                        is Entry.Seen -> SeenLine(e.m, c)
                        Entry.Failed -> if (error != null) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).background(Danger.copy(alpha = .16f), RoundedCornerShape(14.dp)).padding(12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                            Txt(error.message ?: "Something went wrong.", Modifier.weight(1f), 14f, s.bright)
                            if (error.code in setOf("nokey", "badkey", "nomodel")) Btn("Settings", tone = Tone.SOFT, small = true) { u.page("keys") }
                            Btn("Retry", small = true) { u.graph.engine.retry(id) }
                        }
                        Entry.Start -> ChatStart(c)
                    }
                }
            }
        }
    }
    val jumpButton: @Composable BoxScope.(PaddingValues, Frost?) -> Unit = { pad, frost ->
        AnimatedVisibility(away, Modifier.align(Alignment.BottomEnd).padding(pad).padding(end = 12.dp, bottom = 10.dp), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            val shape = if (s.flat) RoundedCornerShape(14.dp) else CircleShape
            Box(Modifier.padding(top = 9.dp)) {
                val skin = if (frost != null) Modifier.glass(frost, shape) else Modifier.shadow(6.dp, shape).background(if (s.flat) s.input else s.card, shape).border(1.dp, s.hover, shape)
                Box(skin.clip(shape).clickable(onClickLabel = "Go to the newest message") { u.tick(); scope.launch { if (state.firstVisibleItemIndex > 30) state.scrollToItem(20); state.animateScrollToItem(0) } }.size(42.dp), Alignment.Center) { Icon(Ic.down2, "Jump to bottom", Modifier.size(23.dp), s.bright) }
                Count(below, Modifier.align(Alignment.TopCenter).offset(y = (-9).dp))
            }
        }
    }

    if (s.nav == Nav.GLASS) {
        // Messages run underneath the floating bars, which blur them.
        val frost = rememberFrost(); val density = LocalDensity.current
        var top by remember { mutableIntStateOf(0) }; var bottom by remember { mutableIntStateOf(0) }
        val pad = with(density) { PaddingValues(top = top.toDp() + 6.dp, bottom = bottom.toDp() + 4.dp) }
        Box(Modifier.fillMaxSize().background(s.chat)) {
            Box(Modifier.fillMaxSize().frostSource(frost).wallpaper(x.settings.wallpaper)) { log(pad) }
            Column(Modifier.onSizeChanged { top = it.height }) { GlassHeader(c, vm, pinned.isNotEmpty(), frost); if (vm.finding) Box(Modifier.padding(horizontal = 8.dp).glass(frost, RoundedCornerShape(24.dp), .8f)) { FindBar(vm) } }
            jumpButton(PaddingValues(bottom = pad.calculateBottomPadding()), frost)
            Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { bottom = it.height }) { Composer(c, vm, frost) }
        }
    } else Column(Modifier.fillMaxSize().background(s.chat)) {
        Header(c, vm, pinned.isNotEmpty())
        if (vm.finding) FindBar(vm)
        Box(Modifier.weight(1f)) {
            log(PaddingValues(vertical = 8.dp)); jumpButton(PaddingValues(), null)
            if (s.flat) androidx.compose.animation.AnimatedVisibility(vm.newest.isNotEmpty() && vm.missed > 1 && !lineSeen, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().background(s.accent).clickable(onClickLabel = "Go to the first new message") { scope.launch { val i = rows.indexOfFirst { it.key == "new" }; if (i >= 0) state.animateScrollToItem(i, -(height * .8f).toInt()) } }.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt("${vm.missed} new messages since ${Clock.time(vm.missedAt)}", Modifier.weight(1f), 13f, Color.White, FontWeight.SemiBold, 1); IconBtn(Ic.x, "Mark as read", tint = Color.White, size = 18.dp, box = 40.dp) { vm.caughtUp() }
                }
            }
        }
        if (s.flat) Row(Modifier.height(if (typers.isEmpty()) 4.dp else 22.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { if (typers.isNotEmpty()) { Dots(s.soft, 5.dp); Txt(typerText(x, typers), size = 12.5f, color = s.soft, lines = 1, rich = true) } }
        Composer(c, vm, null)
    }
}

private fun typerText(x: Snap, t: List<String>) = when (t.size) { 1 -> "**${x.name(t[0])}** is typing..."; 2 -> "**${x.name(t[0])}** and **${x.name(t[1])}** are typing..."; else -> "Several people are typing..." }

// ============================================================ the top
/** The line under a name: who is typing, or how they are. */
@Composable
private fun under(c: Chat): String {
    val x = snap; val typing = x.typingLine(c)
    if (typing.isNotEmpty()) return typing
    if (c is Group) { val on = x.members(c).count { x.presence(it).status != "offline" } + 1; return if (skin.flat) "$on Online" else "${c.members.size + 1} members, $on online" }
    val p = c as Person; val pr = x.presence(p)
    return if (pr.status == "offline" && pr.text.isEmpty()) (if (skin.flat) "Offline" else "Offline, ${Clock.theirs(p, x.now)} there") else x.line(p)
}

private fun Ui.details(c: Chat) { if (c is Person) profile(c.id) else show(Sheet.GroupInfo(c.id)) }

@Composable
private fun Actions(c: Chat, vm: ChatModel, pins: Boolean, tint: Color, size: androidx.compose.ui.unit.Dp = 22.dp) {
    val u = ui; val x = snap
    if (pins && x.settings.showPins) IconBtn(Ic.pin, "Pinned messages", tint = tint, size = size, box = 42.dp) { u.show(Sheet.Pins(c.id)) }
    if (x.settings.showSearch) IconBtn(Ic.search, "Search this chat", tint = tint, size = size, box = 42.dp) { vm.find(!vm.finding) }
}

@Composable
private fun ChatTitle(c: Chat, modifier: Modifier, size: Float, w: FontWeight) = if (c is Person) Name(c, modifier, size = size, weight = w) else Txt(c.title, modifier, size, skin.bright, w, 1)

@Composable
private fun Header(c: Chat, vm: ChatModel, pins: Boolean) {
    val s = skin; val u = ui; val x = snap; val sub = under(c); val typing = x.typers(c.id).isNotEmpty(); val elsewhere = x.chats.count { it.id != c.id && it.unread > 0 && !it.muted }
    Row(Modifier.fillMaxWidth().background(s.header).statusBarsPadding().height(if (s.flat) 58.dp else 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box { IconBtn(Ic.back, "Back", tint = s.bright, box = 44.dp) { u.back() }; if (s.flat) Count(elsewhere, Modifier.align(Alignment.BottomEnd).padding(bottom = 1.dp)) }
        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Details") { u.details(c) }.padding(horizontal = 6.dp, vertical = 5.dp), Arrangement.spacedBy(if (s.flat) 9.dp else 12.dp), Alignment.CenterVertically) {
            ChatAvatar(c, if (s.flat) 32.dp else 36.dp, status = s.flat, ring = s.header, animate = true)
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) { ChatTitle(c, Modifier.weight(1f, false), if (s.flat) 16f else 17f, if (s.flat) FontWeight.SemiBold else FontWeight.Medium); if (s.flat) Icon(Ic.next, null, Modifier.size(13.dp), s.bright) }
                // Signal has a lock here. Nook's version of that is where the chat is kept.
                if (!s.flat) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { if (!typing) Icon(Ic.lock, null, Modifier.size(11.dp), s.muted); Txt(if (typing) sub else "Saved on this phone", size = 12.5f, color = s.muted, lines = 1); if (!typing && c.timer > 0) { Icon(Ic.clock, "Disappearing messages", Modifier.padding(start = 4.dp).size(12.dp), s.muted); Txt(timerShort(c.timer), size = 12.5f, color = s.muted, lines = 1) } }
                else if (sub.isNotEmpty()) Txt(sub, size = 12f, color = if (typing) s.bright else s.muted, lines = 1)
            }
        }
        // Telegram keeps its phone on the profile.
        if (c is Person && !c.blocked) IconBtn(Ic.phone, "Call ${c.shown}", tint = if (s.flat) s.soft else s.bright, size = if (s.flat) 21.dp else 23.dp, box = 42.dp) { u.call(c) }
        Actions(c, vm, pins, if (s.flat) s.soft else s.bright, if (s.flat) 21.dp else 23.dp)
        if (!s.flat) IconBtn(Ic.dots, "Details", Modifier.graphicsLayer { rotationZ = 90f }, tint = s.bright, size = 22.dp, box = 42.dp) { u.details(c) }
    }
}

/** Telegram: three pieces of glass floating over the chat. */
@Composable
private fun GlassHeader(c: Chat, vm: ChatModel, pins: Boolean, frost: Frost) {
    val s = skin; val u = ui; val x = snap; val sub = under(c); val typing = x.typers(c.id).isNotEmpty()
    val on = c is Person && x.presence(c).status == "online"
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp).height(46.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.glass(frost, CircleShape).size(46.dp), Alignment.Center) { IconBtn(Ic.back, "Back", tint = s.bright, box = 46.dp) { u.back() } }
        Row(Modifier.weight(1f).glass(frost, CircleShape).clickable(onClickLabel = "Details") { u.details(c) }.fillMaxHeight().padding(start = 5.dp, end = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            ChatAvatar(c, 36.dp, ring = s.card, animate = true, deco = false)
            Column(Modifier.weight(1f)) {
                ChatTitle(c, Modifier, 15.5f, FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { if (typing) Dots(s.link, 3.5.dp); if (sub.isNotEmpty()) Txt(if (typing) sub.removeSuffix("...") else sub.replaceFirstChar { it.lowercase() }, size = 12f, color = if (typing || on) s.link else s.soft, lines = 1) }
            }
        }
        if (x.settings.showSearch || pins && x.settings.showPins) Row(Modifier.glass(frost, CircleShape).height(46.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) { Actions(c, vm, pins, s.bright, 21.dp) }
    }
}

@Composable
private fun FindBar(vm: ChatModel) {
    val s = skin
    var q by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, bottom = 5.dp, top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        SearchField(q, { q = it; vm.find(it) }, Modifier.weight(1f), "Search this chat", focus)
        Txt(if (vm.hits.isNotEmpty()) "${vm.hits.size - vm.hit} of ${vm.hits.size}" else if (q.isNotBlank()) "None" else "", Modifier.padding(start = 9.dp), 12.5f, s.soft)
        IconBtn(Ic.up2, "Older result", box = 38.dp, size = 20.dp, enabled = vm.hits.isNotEmpty()) { vm.step(1) }
        IconBtn(Ic.down2, "Newer result", box = 38.dp, size = 20.dp, enabled = vm.hits.isNotEmpty()) { vm.step(-1) }
        IconBtn(Ic.x, "Close search", box = 38.dp, size = 20.dp) { vm.find(false) }
    }
}

@Composable
private fun ChatStart(c: Chat) {
    val s = skin; val left = s.flat
    val card = if (s.id == "telegram") Modifier.background(Color(0xFF0B141D).copy(alpha = .55f), RoundedCornerShape(20.dp)).padding(horizontal = 22.dp, vertical = 16.dp) else Modifier
    Box(Modifier.fillMaxWidth(), if (left) Alignment.CenterStart else Alignment.Center) {
        Column(Modifier.padding(horizontal = if (left) 14.dp else 34.dp, vertical = 22.dp).then(card), Arrangement.spacedBy(5.dp), if (left) Alignment.Start else Alignment.CenterHorizontally) {
            ChatAvatar(c, if (left) 76.dp else 84.dp, ring = s.chat, animate = true); Spacer(Modifier.height(6.dp))
            if (c is Person) { Name(c, size = if (left) 24f else 22f, weight = if (left) FontWeight.ExtraBold else FontWeight.Medium); Txt(if (s.id == "telegram") "@${c.username}" else c.username, size = 15f, color = s.soft) } else Txt(c.title, size = if (left) 24f else 22f, color = s.bright, weight = if (left) FontWeight.ExtraBold else FontWeight.Medium)
            Txt(if (c is Group) "Welcome to the beginning of **${c.title}**." else "This is the beginning of your direct messages with **${c.title}**.", size = 14f, color = s.muted, rich = true, align = if (left) null else TextAlign.Center)
        }
    }
}

@Composable
private fun SystemLine(m: Message) {
    val s = skin; val icon = if ("pinned" in m.text) Ic.pin else if ("disappearing message" in m.text) Ic.clock else Ic.users
    if (s.id == "telegram") Box(Modifier.fillMaxWidth().padding(horizontal = 34.dp, vertical = 5.dp), Alignment.Center) { Txt(m.text, Modifier.background(PILL, CircleShape).padding(horizontal = 11.dp, vertical = 4.dp), 13f, Color.White, FontWeight.Medium, align = TextAlign.Center) }
    else Row(Modifier.fillMaxWidth().padding(horizontal = if (s.flat) 22.dp else 30.dp, vertical = 7.dp), Arrangement.spacedBy(if (s.flat) 22.dp else 7.dp, if (s.flat) Alignment.Start else Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(icon, null, Modifier.size(15.dp), s.muted); Txt(m.text, Modifier.weight(1f, false), if (s.flat) 14f else 13.5f, s.muted, align = if (s.flat) null else TextAlign.Center) }
}

private val PILL = Color(0xFF0B141D).copy(alpha = .62f)

@Composable
private fun DayLine(text: String) {
    val s = skin
    when (s.id) {
        "discord" -> Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val l = Modifier.weight(1f).height(1.dp).background(s.hover); Box(l); Txt(text, size = 11.5f, color = s.muted, weight = FontWeight.SemiBold); Box(l) }
        "telegram" -> Box(Modifier.fillMaxWidth().padding(vertical = 7.dp), Alignment.Center) { Txt(text, Modifier.background(PILL, CircleShape).padding(horizontal = 11.dp, vertical = 4.dp), 13f, Color.White, FontWeight.Medium) }
        else -> Box(Modifier.fillMaxWidth().padding(vertical = 11.dp), Alignment.Center) { Txt(text, size = 12.5f, color = s.muted, weight = FontWeight.Medium) }
    }
}

/** Above the first message you missed. */
@Composable
private fun NewLine(n: Int) {
    val s = skin
    when (s.id) {
        "discord" -> Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val l = Modifier.weight(1f).height(1.dp).background(Danger.copy(alpha = .55f)); Box(l); Txt("NEW MESSAGES", size = 10.5f, color = Danger, weight = FontWeight.Bold); Box(l) }
        "telegram" -> Box(Modifier.fillMaxWidth().padding(vertical = 7.dp).background(PILL).padding(vertical = 5.dp), Alignment.Center) { Txt("Unread Messages", size = 13.5f, color = s.link, weight = FontWeight.Medium) }
        else -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { val l = Modifier.weight(1f).height(1.dp).background(s.button); Box(l); Txt(if (n == 1) "1 unread message" else "$n unread messages", size = 13f, color = s.text, weight = FontWeight.Medium); Box(l) }
    }
}

/** Discord has no ticks, so the state of your last message stands under it. */
@Composable
private fun SeenLine(m: Message, c: Chat) { val step = stepOf(m, c); Txt(if (step == Step.READ) "Seen" else step.label, Modifier.padding(start = 60.dp, top = 2.dp), 11f, skin.muted, FontWeight.Medium) }

@Composable
private fun TypingBubble(c: Chat, who: List<String>) = Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
    val x = snap
    if (c is Group) Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) { for (w in who.take(3)) Box(Modifier.background(skin.chat, CircleShape).padding(1.5.dp)) { Avatar(x.wearer(w), 28.dp, deco = false) } }
    Box(Modifier.background(skin.them, BubbleShape(skin.id, false, true, true)).padding(horizontal = 14.dp, vertical = 13.dp)) { Dots(skin.soft) }
}

// ============================================================ one message
/** Follows the finger for a while and then gives less and less, up to [max]. */
private fun stretch(raw: Float, at: Float, max: Float): Float { val a = abs(raw); return sign(raw) * if (a <= at) a else min(at + (a - at) * .3f, max) }

/**
 * Pull a message sideways to answer it. The offset is plain state that only the finger changes while it is down.
 * However the finger leaves, be it a release, a fling, another gesture taking over or the row going away, one spring
 * takes the message back to where it was, and it ends at exactly zero.
 */
@Composable
private fun SwipeToReply(enabled: Boolean, onReply: () -> Unit, content: @Composable () -> Unit) {
    val s = skin; val u = ui; val scope = rememberCoroutineScope(); val reply by rememberUpdatedState(onReply); val can by rememberUpdatedState(enabled)
    var pull by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    var home by remember { mutableStateOf<Job?>(null) }
    val out by remember { derivedStateOf { pull != 0f } }
    val at = with(LocalDensity.current) { 52.dp.toPx() }; val max = at * 1.35f
    fun release() {
        held = false; home?.cancel()
        if (pull == 0f) { armed = false; return }
        home = scope.launch { try { animate(pull, 0f, 0f, spring(.82f, 520f)) { v, _ -> if (!held) pull = v } } finally { if (!held) { pull = 0f; armed = false } } }
    }
    Box(
        Modifier.fillMaxWidth().pointerInput(at) {
            var raw = 0f
            try {
                detectHorizontalDragGestures(
                    onDragStart = { held = true; home?.cancel(); raw = pull; armed = abs(pull) >= at },
                    onDragEnd = { if (armed && can) reply(); release() },
                    onDragCancel = { release() },
                ) { change, by ->
                    if (!can) return@detectHorizontalDragGestures
                    change.consume(); raw += by; pull = stretch(raw, at, max)
                    val over = abs(pull) >= at
                    if (over != armed) { armed = over; if (over) u.tick() }
                }
            } finally { release() }
        },
    ) {
        if (out) {
            val pop by animateFloatAsState(if (armed) 1f else .78f, spring(.5f, 900f), label = "reply")
            Box(
                Modifier.align(if (pull > 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 12.dp).graphicsLayer { val k = (abs(pull) / at).coerceIn(0f, 1f); alpha = k; scaleX = k * pop; scaleY = k * pop }.size(32.dp).background(if (s.flat || armed) s.button else PILL, CircleShape),
                Alignment.Center,
            ) { Icon(Ic.reply, null, Modifier.size(18.dp), Color.White) }
        }
        Box(Modifier.offset { IntOffset(pull.roundToInt(), 0) }) { content() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(m: Message, c: Chat, first: Boolean, last: Boolean, flash: Boolean, flashed: () -> Unit, vm: ChatModel) {
    val s = skin; val u = ui; val x = snap
    val glow = remember { Animatable(0f) }
    LaunchedEffect(flash) { if (flash) { glow.snapTo(1f); delay(350); glow.animateTo(0f, tween(1100)); flashed() } }
    val sender = x.wearer(m.sender)
    val compact = x.settings.compact
    val reply = { if (!m.deleted) vm.answer(m) }
    val hold = Modifier.combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = "Message options", onLongClick = { if (!m.deleted) { u.buzz(12); u.show(Sheet.MessageMenu(m, reply)) } }) {}
    Box(Modifier.drawBehind { if (glow.value > 0) drawRect(s.accent.copy(alpha = .28f * glow.value)) }) {
        // Telegram shows a gift in the middle, like the other things that happen in a chat.
        if (s.id == "telegram" && !m.deleted && m.media?.type == Media.PRESENT) Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { PresentCard(m, m.media, c); Reactions(m) }
        else SwipeToReply(!m.deleted, reply) { if (s.flat) FlatMessage(m, c, sender, first, compact, hold) else BubbleMessage(m, c, first, last, compact, hold) }
    }
    // An effect plays when its message arrives, or when you see it for the first time.
    if (m.effect.isNotEmpty() && !m.deleted) LaunchedEffect(m.id) { if ((x.now - m.ts < 15_000 || !m.mine && vm.missedAt in 1..m.ts) && System.currentTimeMillis() - m.ts < (if (m.mine) 5000 else 2 * 86_400_000) && u.first("fx${m.id}")) { delay(250); u.fly(m.effect) } }
}

@Composable
private fun FlatMessage(m: Message, c: Chat, sender: app.nookdm.chat.data.Wearer?, first: Boolean, compact: Boolean, hold: Modifier) {
    val s = skin; val u = ui; val x = snap
    // Discord marks messages that are meant for you.
    val forMe = c is Group && !m.mine && !m.deleted && (m.reply?.sender == ME || remember(m.text, x.me.username) { m.text.contains("@${x.me.username}", true) || m.text.contains("@${x.me.name}", true) })
    val sending = m.mine && stepOf(m, c) == Step.SENDING
    Column(Modifier.fillMaxWidth().padding(top = if (first) (if (compact) 6.dp else 11.dp) else 0.dp).background(if (forMe) Color(0xFF1B1300) else if (m.pinned) Color(0xFF12100A) else Color.Transparent).drawBehind { if (forMe) drawRect(Color(0xFFEFB233), size = Size(2.dp.toPx(), size.height)) }.then(hold).padding(start = 10.dp, end = 14.dp, top = if (compact) 0.dp else 1.5.dp, bottom = if (compact) 0.dp else 1.5.dp).alpha(if (sending) .55f else 1f)) {
        if (m.reply != null) Row(Modifier.padding(start = if (compact) 4.dp else 19.dp, bottom = 2.dp).fillMaxWidth().clickable { u.jumpTo?.invoke(m.reply.id) }, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(27.dp, 10.dp)) { val r = 5.dp.toPx(); drawPath(Path().apply { moveTo(0f, size.height + 3.dp.toPx()); lineTo(0f, size.height / 2 + r); quadraticTo(0f, size.height / 2, r, size.height / 2); lineTo(size.width, size.height / 2) }, Color(0xFF45464D), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)) }
            Avatar(x.wearer(m.reply.sender), 15.dp, deco = false); Txt(x.name(m.reply.sender), size = 12.5f, color = s.soft, weight = FontWeight.SemiBold, lines = 1); Txt(m.reply.text, Modifier.weight(1f, false), 12.5f, s.muted, lines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!compact) { if (first) Box(Modifier.padding(top = 2.dp).clickable(null, null, onClickLabel = "Profile") { u.profile(m.sender) }) { Avatar(sender, 40.dp, ring = s.chat) } else Spacer(Modifier.width(40.dp)) }
            Column(Modifier.weight(1f)) {
                if (first) Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    val tap = Modifier.weight(1f, false).clickable { u.profile(m.sender) }
                    if (sender != null) Name(sender, tap, 15f, weight = FontWeight.SemiBold, animate = false) else Txt("Former friend", tap, 15f, s.muted, FontWeight.SemiBold)
                    Txt(Clock.stamp(m.ts, x.now), size = 11.5f, color = s.muted, lines = 1); if (m.pinned) Icon(Ic.pin, "Pinned", Modifier.size(11.dp), s.muted)
                }
                Body(m, c, Color.Unspecified)
                Reactions(m)
            }
        }
    }
}

@Composable
private fun BubbleMessage(m: Message, c: Chat, first: Boolean, last: Boolean, compact: Boolean, hold: Modifier) {
    val s = skin; val u = ui; val x = snap; val mine = m.mine; val group = c is Group; val signal = s.id == "signal"
    val sticker = m.media?.type == Media.STICKER
    val big = m.media == null && !m.deleted && remember(m.text) { Emoji.onlyCount(m.text) in 1..8 }
    val loose = !m.deleted && m.media?.type in setOf(Media.DICE, Media.ROUND)
    val bare = sticker || big || loose
    val pic = m.isPicture && !sticker
    val bg = if (mine) s.me else s.them
    val fg = if (mine) s.onMe else s.onThem
    val shape = remember(s.id, mine, first, last) { BubbleShape(s.id, mine, first, last) }
    val motion = LocalMotion.current
    val arrive = remember { Animatable(if (motion && System.currentTimeMillis() - m.ts < 1500) .86f else 1f) }
    LaunchedEffect(Unit) { arrive.animateTo(1f, spring(.7f, 520f)) }
    val face = if (signal) 28.dp else 34.dp
    Row(Modifier.fillMaxWidth().then(hold).padding(start = if (signal) 12.dp else 9.dp, end = if (signal) 12.dp else 9.dp, top = if (first) (if (compact) 4.dp else 7.dp) else 1.dp, bottom = 1.dp), if (mine) Arrangement.End else Arrangement.Start) {
        if (group && !mine) { if (last) Box(Modifier.align(Alignment.Bottom).clip(CircleShape).clickable(onClickLabel = "Profile") { u.profile(m.sender) }) { Avatar(x.wearer(m.sender), face, deco = false) } else Spacer(Modifier.width(face)); Spacer(Modifier.width(if (signal) 8.dp else 9.dp)) }
        Column(Modifier.weight(1f, false).padding(start = if (mine) 52.dp else 0.dp, end = if (mine) 0.dp else 44.dp).graphicsLayer { scaleX = arrive.value; scaleY = arrive.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (mine) 1f else 0f, 1f) }, horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            val named = group && !mine && first
            val nameTag: @Composable () -> Unit = { Txt(x.name(m.sender), Modifier.padding(bottom = 1.dp), 13f, hue(x.wearer(m.sender)?.hue ?: 1).let { lerp(it, Color.White, .35f) }, FontWeight.SemiBold, 1) }
            if (named && bare) Box(Modifier.padding(start = 4.dp)) { nameTag() }
            Column((if (bare) Modifier else Modifier.background(bg, shape)).padding(if (bare) PaddingValues(0.dp) else if (pic) PaddingValues(3.dp) else if (compact) PaddingValues(10.dp, 4.dp) else if (signal) PaddingValues(12.dp, 7.dp) else PaddingValues(11.dp, 6.dp))) {
                if (named && !bare) Box(Modifier.padding(horizontal = if (pic) 7.dp else 0.dp)) { nameTag() }
                if (m.reply != null) Quote(m.reply, mine, fg)
                val stamp: @Composable () -> Unit = {
                    val tone = if (bare) s.muted else if (mine) Color.White.copy(alpha = if (signal) .8f else .62f) else s.muted
                    // Signal prints the time once, under the last message of a run.
                    if (!signal || last || m.edited || m.pinned || m.lasts > 0) Row(Modifier.padding(end = if (pic) 5.dp else 0.dp), Arrangement.spacedBy(3.5.dp), Alignment.CenterVertically) {
                        if (m.effect.isNotEmpty()) Twemoji(m.effect, Modifier.size(13.dp).clickable(onClickLabel = "Play the effect again") { u.fly(m.effect) })
                        if (m.lasts > 0) TimeLeft(m, tone)
                        if (m.pinned) Icon(Ic.pin, "Pinned", Modifier.size(11.dp), tone)
                        if (m.edited) Text(if (signal) "Edited" else "edited", Modifier.alignByBaseline(), color = tone.copy(alpha = tone.alpha * .72f), fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1, style = TextStyle(fontFamily = s.font))
                        // A call says when it was itself.
                        if (m.media?.type != Media.CALL) Text(Clock.time(m.ts), Modifier.alignByBaseline(), color = tone, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, style = TextStyle(fontFamily = s.font))
                        if (mine && m.media?.type != Media.CALL) Ticks(m, c, Modifier.padding(start = 1.dp), if (bare) s.muted else if (signal) Color.White.copy(alpha = .85f) else Color(0xFFA9D8FF), if (bare) s.chat else s.me)
                    } else Box(Modifier)
                }
                val textOnly = m.media == null && !big
                if (textOnly || pic && m.text.isNotEmpty()) {
                    if (pic) Picture(m.media!!)
                    val lines = remember { TextLines() }
                    Box(if (pic) Modifier.padding(start = 7.dp, end = 3.dp, top = 5.dp, bottom = 2.dp) else Modifier) { TimeAfterText(lines, stamp) { MessageText(m, fg, lines) } }
                } else Column(horizontalAlignment = Alignment.End) { Column { Body(m, c, fg) }; Box(Modifier.padding(top = 3.dp)) { stamp() } }
            }
            Box(Modifier.offset(y = if (m.reactions.isEmpty()) 0.dp else (-6).dp).padding(horizontal = 6.dp)) { Reactions(m) }
        }
    }
}

/** The message somebody answers, inside their bubble. */
@Composable
private fun Quote(r: app.nookdm.chat.data.Reply, mine: Boolean, fg: Color) {
    val s = skin; val u = ui; val x = snap; val signal = s.id == "signal"
    val tint = if (mine) Color.White else if (signal) s.link else lerp(hue(x.wearer(r.sender)?.hue ?: 1), Color.White, .35f)
    Row(Modifier.padding(top = 2.dp, bottom = 5.dp).clip(RoundedCornerShape(if (signal) 10.dp else 6.dp)).background(if (signal) Color.Black.copy(alpha = .22f) else tint.copy(alpha = .13f)).clickable(onClickLabel = "Go to that message") { u.jumpTo?.invoke(r.id) }.drawBehind { drawRect(tint, size = Size((if (signal) 4 else 3).dp.toPx(), size.height)) }.padding(start = if (signal) 13.dp else 10.dp, end = 11.dp, top = 4.dp, bottom = 5.dp)) {
        Column { Txt(if (!r.id.startsWith(Story.REF)) x.name(r.sender) else if (r.sender == ME) "Your story" else "${x.name(r.sender)} • Story", size = 13f, color = tint, weight = FontWeight.SemiBold, lines = 1); Txt(r.text, size = 13.5f, color = fg.copy(alpha = .85f), lines = 2) }
    }
}

@Composable
private fun MessageText(m: Message, color: Color, lines: TextLines? = null) {
    val s = skin; val k = snap.settings.scale / 100f
    if (m.deleted) { Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { val tone = if (color == Color.Unspecified) s.muted else color.copy(alpha = .6f); Icon(Ic.ban, null, Modifier.size(14.dp), tone); Text(if (s.id == "signal") "This message was deleted." else "message deleted", color = tone, fontSize = (15 * k).sp, style = TextStyle(fontFamily = s.font, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) }; return }
    // A corrected message settles in softly instead of jumping.
    val fade = remember(m.id) { Animatable(1f) }; var shown by remember(m.id) { mutableStateOf(m.text) }
    LaunchedEffect(m.text) { if (shown != m.text) { fade.snapTo(.15f); shown = m.text; fade.animateTo(1f, tween(420)) } }
    val big = Emoji.onlyCount(m.text)
    val base = if (s.flat) 15f else if (s.id == "signal") 16f else 15.8f
    val c = if (color == Color.Unspecified) s.text else color
    if (big in 1..8) { EmojiText(m.text, fontSize = (if (big <= 3) 42 else 32).times(k).sp, lineHeight = (if (big <= 3) 50 else 40).times(k).sp, emojiSize = 1.1f); return }
    val link = if (m.mine && !s.flat) c else s.link
    EmojiText(m.text, Modifier.graphicsLayer { alpha = fade.value }, color = c, fontSize = (base * k).sp, lineHeight = (base * 1.34f * k).sp, rich = true, linkColor = link, tail = if (m.edited && s.flat) " (edited)" else "", onLayout = { lines?.layout = it })
}

@Composable
private fun Body(m: Message, c: Chat, color: Color) {
    val med = m.media
    val fg = if (color == Color.Unspecified) skin.text else color
    if (med != null && !m.deleted) Box(Modifier.padding(vertical = if (skin.flat) 4.dp else 0.dp)) {
        when (med.type) { Media.VOICE -> Voice(m, med, fg); Media.GIFT -> Gift(med, c, fg); Media.MUSIC -> Music(m, med, c, fg); Media.LINK -> LinkCard(m, med, fg); Media.POLL -> PollCard(m, med, fg); Media.DICE -> Dice(m, med); Media.PRESENT -> PresentCard(m, med, c); Media.ROUND -> RoundVideo(m, med); Media.CALL -> CallBubble(m, med, fg); else -> if (med.once > 0) OnceRow(m, med, fg) else Picture(med) }
    }
    if (m.text.isNotEmpty() || m.deleted) MessageText(m, color)
}

private val SERVICE = mapOf("YouTube" to 0xFFFF0033, "TikTok" to 0xFF25F4EE, "SoundCloud" to 0xFFFF5500, "Reddit" to 0xFFFF4500, "Pinterest" to 0xFFE60023)

/** Something a friend came across. The clip is made up, so the card has nowhere to go and says so when you tap it. */
@Composable
private fun LinkCard(m: Message, med: Media, fg: Color) {
    val s = skin; val u = ui; val brand = Color(SERVICE[med.kind] ?: 0xFF8899A6)
    val video = med.kind == "YouTube" || med.kind == "TikTok"; val tall = med.kind == "TikTok" || med.kind == "Pinterest"
    val tap = Modifier.clickable { u.say("This one only exists in Nook, so there's nothing to open") }
    @Composable fun Art(modifier: Modifier) = Box(modifier, Alignment.Center) {
        Cover(med.title + med.by, Modifier.fillMaxSize())
        if (video || med.kind == "SoundCloud") Box(Modifier.size(46.dp).background(Color.Black.copy(alpha = .55f), CircleShape), Alignment.Center) { Icon(Ic.play, null, Modifier.size(23.dp), Color.White) }
        if (med.w > 0) Txt(mmss(med.w), Modifier.align(Alignment.BottomEnd).padding(7.dp).background(Color.Black.copy(alpha = .72f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp), 11.5f, Color.White, FontWeight.SemiBold)
    }
    val art = Modifier.fillMaxWidth().aspectRatio(if (tall) 1.05f else 1.78f)
    when (s.id) {
        "discord" -> Column(Modifier.widthIn(max = 286.dp).clip(RoundedCornerShape(8.dp)).background(s.card).drawBehind { drawRect(brand, size = Size(3.dp.toPx(), size.height)) }.then(tap).padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 12.dp), Arrangement.spacedBy(5.dp)) {
            Txt(med.kind, size = 12f, color = s.soft); Txt(med.by, size = 13f, color = s.bright, weight = FontWeight.SemiBold, lines = 1); Txt(med.title, size = 14.5f, color = s.link, weight = FontWeight.SemiBold, lines = 2); Art(art.padding(top = 4.dp).clip(RoundedCornerShape(6.dp)))
        }
        "telegram" -> Column(Modifier.width(262.dp).clip(RoundedCornerShape(7.dp)).background(s.link.copy(alpha = .1f)).drawBehind { drawRect(s.link, size = Size(3.dp.toPx(), size.height)) }.then(tap).padding(start = 11.dp, end = 9.dp, top = 6.dp, bottom = 9.dp), Arrangement.spacedBy(3.dp)) {
            Txt(med.kind, size = 14f, color = s.link, weight = FontWeight.Medium); Txt(med.title, size = 14.5f, color = fg, weight = FontWeight.Medium, lines = 2); Txt(med.by, size = 13.5f, color = fg.copy(alpha = .75f), lines = 1); Art(art.padding(top = 4.dp).clip(RoundedCornerShape(6.dp)))
        }
        else -> Column(Modifier.width(248.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .22f)).then(tap)) { Art(art); Column(Modifier.padding(11.dp), Arrangement.spacedBy(2.dp)) { Txt(med.title, size = 14.5f, color = fg, weight = FontWeight.SemiBold, lines = 2); Txt("${med.by} • ${med.kind}", size = 12.5f, color = fg.copy(alpha = .7f), lines = 1) } }
    }
}

@Composable
private fun Picture(med: Media) {
    val s = skin; val u = ui
    var failed by remember(med.url) { mutableStateOf(false) }
    val sticker = med.type == Media.STICKER
    val ratio = if (med.w > 0 && med.h > 0) (med.w.toFloat() / med.h).coerceIn(.45f, 2.4f) else 1.2f
    val wide = if (sticker) min(150f, 150f * ratio) else min(264f, 320f * ratio)
    Box(Modifier.width(wide.dp).aspectRatio(ratio).clip(RoundedCornerShape(if (sticker) 6.dp else (s.radius - 4.dp).coerceIn(6.dp, 15.dp))).background(if (sticker) Color.Transparent else Color.Black.copy(alpha = .2f)).combinedClickable(onLongClick = {}) { u.show(Sheet.Picture(med.url)) }, Alignment.Center) {
        if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Ic.img, null, Modifier.size(26.dp), s.muted); Txt("Couldn't load this", size = 12.5f, color = s.muted) }
        else AsyncImage(picture(med.url), med.title.ifEmpty { med.type }, Modifier.fillMaxSize(), contentScale = if (sticker) ContentScale.Fit else ContentScale.Crop, onError = { failed = true })
    }
}

private fun mmss(s: Int) = "%d:%02d".format(s / 60, s % 60)

/** A voice note. Gemini reads it out the first time you press play, so until then its length and waveform are a guess. */
@Composable
private fun Voice(m: Message, med: Media, fg: Color) {
    val s = skin; val u = ui; val voices = u.graph.voices
    val now by remember(m.id) { voices.now.map { p -> p?.takeIf { it.id == m.id } }.distinctUntilChanged() }.collectAsState(voices.now.value?.takeIf { it.id == m.id })
    val clip by remember(m.id) { voices.clips.map { it[m.id] }.distinctUntilChanged() }.collectAsState(voices.clips.value[m.id])
    val speed by voices.speed.collectAsState()
    val length = clip?.length ?: med.w.coerceAtLeast(1) * 1000
    val at = now?.let { it.at / length.toFloat() }?.coerceIn(0f, 1f) ?: 0f; val playing = now?.phase == Playback.PLAYING; val loading = now?.phase == Playback.LOADING
    var open by rememberSaveable(m.id) { mutableStateOf(false) }
    val guess = remember(m.id) { FloatArray(VoiceNotes.BARS) { .18f + (hash(m.id + it) * .82).toFloat() } }; val bars = clip?.bars ?: guess
    val on = if (s.flat) s.link else if (!m.mine) s.link else fg
    Column(Modifier.widthIn(max = 262.dp).animateContentSize()) {
        Row((if (s.flat) Modifier.background(s.card, RoundedCornerShape(24.dp)).padding(8.dp) else Modifier.padding(top = 2.dp)), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(if (s.flat) s.accent else fg.copy(alpha = .17f)).clickable { u.graph.playVoice(m, u::say) }, Alignment.Center) {
                val tone = if (s.flat) Color.White else fg
                if (loading) CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = "Loading" }, tone, 2.dp) else Icon(if (playing) Ic.pause else Ic.play, if (playing) "Pause" else "Play voice message", Modifier.size(20.dp), tone)
            }
            Canvas(Modifier.width(134.dp).height(30.dp)) { val step = size.width / bars.size; for ((i, b) in bars.withIndex()) drawLine(if ((i + .5f) / bars.size <= at) on else fg.copy(alpha = .36f), Offset(step * (i + .5f), size.height * (.5f - b / 2)), Offset(step * (i + .5f), size.height * (.5f + b / 2)), step * .5f, StrokeCap.Round) }
            // Signal and Telegram let you speed one up while it plays.
            if (now != null && !loading && !s.flat) Txt(if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x", Modifier.clip(CircleShape).background(fg.copy(alpha = .17f)).clickable(onClickLabel = "Change speed") { voices.faster() }.padding(horizontal = 8.dp, vertical = 4.dp), 12f, fg, FontWeight.SemiBold, 1)
            else Txt(mmss((if (now != null) (at * length).toInt() else length) / 1000), Modifier.padding(end = 6.dp), 12.5f, fg.copy(alpha = .8f), lines = 1)
        }
        Txt(if (open) "Hide transcript" else "View transcript", Modifier.clickable { open = !open }.padding(top = 5.dp, bottom = 2.dp), 12.5f, if (s.flat) s.link else fg.copy(alpha = .8f), FontWeight.SemiBold)
        if (open) Txt(med.title, size = 14.5f, color = fg)
    }
}

/** The song somebody has on. Tell them what you think of it and they have an opinion back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Music(m: Message, med: Media, c: Chat, fg: Color) {
    val s = skin; val u = ui; val x = snap
    val secs = remember(med.title) { World.trackSeconds(Track(med.title, med.by)) }
    val at = ((x.now - m.ts) / 1000 + secs * .3).toInt().coerceIn(0, secs)
    val later = x.lasts[m.chatId]?.id != m.id
    Column(Modifier.widthIn(max = 268.dp).then(if (s.flat) Modifier.background(s.card, RoundedCornerShape(12.dp)).padding(12.dp) else Modifier), Arrangement.spacedBy(9.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.sound, null, Modifier.size(14.dp), if (s.flat) Online else fg.copy(alpha = .8f)); Txt(if (at < secs) "Now playing" else "Was playing", size = 12f, color = if (s.flat) s.soft else fg.copy(alpha = .8f), weight = FontWeight.SemiBold) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(med.title, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.weight(1f)) { Txt(med.title, size = 15.5f, color = if (s.flat) s.bright else fg, weight = FontWeight.Bold, lines = 2); Txt(med.by, size = 13.5f, color = fg.copy(alpha = .75f), lines = 1) }
        }
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(fg.copy(alpha = .2f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(at / secs.toFloat()).background(if (s.flat) Online else fg)) }
        Row { Txt(mmss(at), Modifier.weight(1f), 11.5f, fg.copy(alpha = .7f)); Txt(mmss(secs), size = 11.5f, color = fg.copy(alpha = .7f)) }
        if (!m.mine && !later) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, say) in listOf("Know it" to "i know this song", "Love it" to "i love this song", "Hate it" to "i hate this song")) Box(Modifier.clip(CircleShape).background(fg.copy(alpha = .14f)).clickable { u.graph.engine.send(m.chatId, say) }.padding(horizontal = 12.dp, vertical = 8.dp)) { Txt(label, size = 13f, color = if (s.flat) s.bright else fg, weight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun Gift(med: Media, c: Chat, fg: Color) {
    val item = Catalog.find(med.kind, med.title) ?: return
    val r = Color(item.rarity.color); val u = ui
    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Brush.horizontalGradient(listOf(r.copy(alpha = .32f), Color.Black.copy(alpha = .16f)))).border(1.dp, r.copy(alpha = .6f), RoundedCornerShape(12.dp)).clickable { u.show(Sheet.Inspect(item)) }.padding(10.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
        ItemPreview(item, Modifier.size(54.dp).clip(RoundedCornerShape(9.dp)), false, "Nook")
        Column { Txt(item.name, size = 15f, color = if (skin.flat) skin.bright else fg, weight = FontWeight.Bold); Txt("${item.rarity.label} gift for ${c.title}", size = 12.5f, color = fg.copy(alpha = .8f)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Reactions(m: Message) {
    val s = skin; val u = ui
    // A super reaction bursts out of its chip when it is new. Only Discord has them, elsewhere they look like any other.
    val spots = remember(m.id) { HashMap<String, Offset>() }; val supers = m.reactions.sumOf { it.burst.size }; var known by remember(m.id) { mutableIntStateOf(supers) }; var before by remember(m.id) { mutableStateOf(m.reactions) }
    if (burstsIn(s.id)) LaunchedEffect(supers) { val old = before; before = m.reactions; if (supers > known) { delay(120); m.reactions.find { r -> r.burst.size > (old.find { it.emoji == r.emoji }?.burst?.size ?: 0) }?.let { r -> spots[r.emoji]?.let { u.fly(r.emoji, it) } } }; known = supers }
    if (m.reactions.isEmpty() || m.deleted) return
    FlowRow(Modifier.padding(top = if (s.flat) 4.dp else 0.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(5.dp)) {
        for (r in m.reactions) {
            val me = ME in r.by; val shape = if (s.flat) RoundedCornerShape(8.dp) else CircleShape
            val hot = r.burst.isNotEmpty() && burstsIn(s.id)
            Row(Modifier.onGloballyPositioned { spots[r.emoji] = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }.clip(shape).then(if (hot) Modifier.background(SUPER, alpha = .34f).border(1.5.dp, SUPER, shape) else Modifier).then(if (s.flat) Modifier else Modifier.background(s.chat).padding(1.5.dp).clip(shape)).background(if (hot) Color.Transparent else if (me) lerp(s.card, s.accent, if (s.flat) .25f else .55f) else if (s.id == "telegram") s.header else s.hover).border(1.dp, if (me && s.flat && !hot) s.accent else Color.Transparent, shape).clickable { u.react(m.id, r.emoji); u.buzz(8) }.semantics { contentDescription = "${r.emoji} ${r.by.size}" }.padding(horizontal = 7.dp, vertical = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (hot) Glowing(r.emoji) else Twemoji(r.emoji, 17.dp); if (r.by.size > 1 || s.flat) Txt("${r.by.size}", size = 13f, color = if (me) s.bright else s.soft, weight = FontWeight.SemiBold) }
        }
        if (s.flat) Box(Modifier.clip(RoundedCornerShape(8.dp)).background(s.hover).clickable(onClickLabel = "Add a reaction") { u.show(Sheet.MoreEmoji(m.id)) }.padding(horizontal = 7.dp, vertical = 4.dp)) { Icon(Ic.smileFill, "Add a reaction", Modifier.size(17.dp), s.muted) }
    }
}

/** The emoji of a super reaction never sits quite still. */
@Composable
private fun Glowing(emoji: String) {
    if (!LocalMotion.current) { Twemoji(emoji, 19.dp); return }
    val t by rememberInfiniteTransition(label = "super").animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "super")
    Twemoji(emoji, Modifier.size(19.dp).graphicsLayer { scaleX = .92f + t * .2f; scaleY = scaleX; rotationZ = (t - .5f) * 14 })
}

// ============================================================ writing
@Composable
private fun Composer(c: Chat, vm: ChatModel, frost: Frost?) {
    val s = skin; val u = ui; val x = snap; val keys = LocalSoftwareKeyboardController.current; val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    var menu by remember { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.attach(uri) { u.say(it) } }
    val ready = vm.draft.text.isNotBlank() || vm.attached != null
    LaunchedEffect(vm.reply) { if (vm.reply != null) { runCatching { field.requestFocus() }; keys?.show() } }
    val plus = { menu = !menu }
    val smile = { if (vm.picker.isNotEmpty()) { vm.picker = "" } else { focus.clearFocus(); vm.picker = if (x.keys.klipy.isBlank()) "emoji" else "gifs" } }
    // Holding the button is how Telegram adds an effect. It works for words, not for pictures.
    val fx = effectsIn(s.id, c is Group) && vm.attached == null; var effects by remember { mutableStateOf(false) }
    val send = { if (ready) { if (!fx) vm.effect = ""; vm.send(); effects = false; u.tick() } }
    val hint = if (s.flat) "Message ${if (c is Group) "" else "@"}${c.title}" else "Message"
    val plusTurn by animateFloatAsState(if (menu) 45f else 0f, label = "plus")

    @Composable fun Input(modifier: Modifier, height: Int = 42) = BasicTextField(
        vm.draft, { vm.draft = if (it.text.length <= 4000) it else it.copy(it.text.take(4000)) }, modifier.focusRequester(field).onFocusChanged { if (it.isFocused) vm.picker = "" }.semantics { contentDescription = "Message ${c.title}" },
        textStyle = TextStyle(s.bright, if (s.flat) 15.sp else 16.sp, fontFamily = s.font, lineHeight = 21.sp), cursorBrush = SolidColor(s.link), maxLines = 6, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    ) { inner -> Box(Modifier.heightIn(min = height.dp).padding(vertical = ((height - 21) / 2).dp), Alignment.CenterStart) { if (vm.draft.text.isEmpty()) Txt(hint, size = if (s.flat) 15f else 16f, color = s.muted, lines = 1); inner() } }
    @Composable fun Smile(tint: Color = s.muted, icon: androidx.compose.ui.graphics.vector.ImageVector = Ic.smile, box: Int = 42) = IconBtn(if (vm.picker.isNotEmpty()) Ic.text else icon, if (vm.picker.isNotEmpty()) "Keyboard" else "GIFs, stickers and emoji", tint = tint, size = 23.dp, box = box.dp) { if (vm.picker.isNotEmpty()) { vm.picker = ""; runCatching { field.requestFocus() }; keys?.show() } else smile() }
    @Composable fun Send(size: Int, icon: Int) = Box(Modifier.size(size.dp).clip(CircleShape).background(s.accent).combinedClickable(onClickLabel = "Send", onLongClickLabel = if (fx) "Add an effect" else null, onLongClick = if (fx) ({ u.buzz(12); effects = !effects }) else null, onClick = send), Alignment.Center) { Icon(s.send, "Send", Modifier.size(icon.dp), s.onAccent); if (vm.effect.isNotEmpty() && fx) Twemoji(vm.effect, Modifier.align(Alignment.BottomEnd).padding(3.dp).size(17.dp)) }

    Column(Modifier.fillMaxWidth().then(if (frost == null) Modifier.background(s.chat) else Modifier).then(if (vm.picker.isEmpty()) Modifier.navigationBarsPadding().imePadding() else Modifier.navigationBarsPadding())) {
        AnimatedVisibility(menu) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(9.dp)) {
                for ((icon, label, go) in listOf(Triple(Ic.img, "Photo") { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Triple(Ic.link, "Image link") { u.show(Sheet.Link("Send a picture") { vm.attached = Media(Media.IMAGE, it) }) }, Triple(Ic.smile, "GIF or sticker") { focus.clearFocus(); vm.picker = "gifs" }) + (if (pollsIn(s.id, c is Group)) listOf(Triple(Ic.poll, "Poll") { u.show(Sheet.NewPoll { vm.send(it); u.tick() }) }) else emptyList()) + (if (playIn(s.id) && c is Person) listOf(Triple(Ic.gift, "Gift") { u.show(Sheet.Presents(c.id)) }) else emptyList()))
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(s.card).clickable { menu = false; go() }.padding(vertical = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Icon(icon, null, Modifier.size(23.dp), if (s.flat) s.bright else s.link); Txt(label, size = 13f, color = s.soft, weight = FontWeight.Medium, lines = 1) }
            }
        }
        AnimatedVisibility(effects && fx && ready, enter = fadeIn() + scaleIn(transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)), exit = fadeOut()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.End) { Row(Modifier.background(s.sheet, CircleShape).border(1.dp, s.hover, CircleShape).padding(horizontal = 6.dp, vertical = 4.dp)) { for (e in EFFECTS) Box(Modifier.size(43.dp).clip(CircleShape).background(if (vm.effect == e) s.link.copy(alpha = .3f) else Color.Transparent).clickable(onClickLabel = "Send with this effect") { vm.effect = if (vm.effect == e) "" else e; u.tick(); if (vm.effect.isNotEmpty()) effects = false }, Alignment.Center) { Twemoji(e, 28.dp) } } }
        }
        // What you're about to send with your text: the message you answer, and a picture.
        val extra: @Composable () -> Unit = {
            vm.reply?.let { r ->
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 2.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
                    if (s.id == "telegram") Icon(Ic.reply, null, Modifier.size(21.dp), s.link)
                    Column(Modifier.weight(1f).padding(vertical = 6.dp).drawBehind { if (!s.flat) drawRoundRect(s.link, size = Size(2.5.dp.toPx(), size.height), cornerRadius = CornerRadius(2.dp.toPx())) }.padding(start = if (s.flat) 0.dp else 9.dp)) {
                        if (s.flat) Txt("Replying to **${x.name(r.sender)}**", size = 13f, color = s.soft, lines = 1, rich = true) else { Txt(if (s.id == "telegram") "Reply to ${x.name(r.sender)}" else x.name(r.sender), size = 13.5f, color = s.link, weight = FontWeight.Medium, lines = 1); Txt(r.text, size = 13.5f, color = s.soft, lines = 1) }
                    }
                    IconBtn(Ic.x, "Cancel reply", size = 18.dp, tint = s.muted, box = 40.dp) { vm.reply = null }
                }
            }
            vm.attached?.let { a -> Box(Modifier.padding(12.dp)) { AsyncImage(picture(a.url), "Attached picture", Modifier.size(92.dp).clip(RoundedCornerShape(12.dp)).background(s.card), contentScale = ContentScale.Crop); IconBtn(Ic.x, "Remove picture", Modifier.align(Alignment.TopEnd).background(Color.Black.copy(alpha = .6f), CircleShape), Color.White, 15.dp, 28.dp) { vm.attached = null; vm.once = false }
                if (onceIn(s.id) && a.type == Media.IMAGE) Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(CircleShape).background(if (vm.once) s.accent else Color.Black.copy(alpha = .6f)).clickable(role = Role.Switch) { vm.once = !vm.once; u.tick(); if (vm.once) u.say("They can look at this photo once") }.semantics { contentDescription = "View once" }.padding(4.dp)) { OnceMark(vm.once, Color.White, 22.dp) } } }
        }
        when (s.id) {
            "signal" -> Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(9.dp), Alignment.Bottom) {
                Column(Modifier.weight(1f).background(s.input, RoundedCornerShape(22.dp))) { extra(); Row(Modifier.padding(start = 2.dp, end = 12.dp), verticalAlignment = Alignment.Bottom) { Smile(s.soft, box = 44); Input(Modifier.weight(1f), 44) } }
                if (ready) Send(44, 23) else Box(Modifier.size(44.dp).clip(CircleShape).background(s.input).clickable(onClickLabel = "Add a picture", onClick = plus), Alignment.Center) { Icon(Ic.plus, "Add a picture", Modifier.size(24.dp).graphicsLayer { rotationZ = plusTurn }, s.bright) }
            }
            "telegram" -> Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), Arrangement.spacedBy(7.dp), Alignment.Bottom) {
                Box(Modifier.glass(frost!!, CircleShape).size(46.dp), Alignment.Center) { IconBtn(Ic.clip, "Add a picture", tint = s.bright, size = 23.dp, box = 46.dp, onClick = plus) }
                Column(Modifier.weight(1f).glass(frost, RoundedCornerShape(23.dp))) { extra(); Row(Modifier.padding(start = 15.dp, end = 2.dp), verticalAlignment = Alignment.Bottom) { Input(Modifier.weight(1f), 46); Smile(s.soft, box = 46) } }
                AnimatedVisibility(ready, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) { Send(46, 25) }
            }
            else -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().background(s.input, RoundedCornerShape(19.dp)).border(1.dp, Color(0xFF222225), RoundedCornerShape(19.dp))) {
                extra(); if (vm.reply != null) Box(Modifier.fillMaxWidth().height(1.dp).background(s.hover))
                Row(Modifier.padding(horizontal = 5.dp), verticalAlignment = Alignment.Bottom) {
                    IconBtn(Ic.plus, "Add a picture", Modifier.padding(vertical = 5.dp).graphicsLayer { rotationZ = plusTurn }, tint = s.soft, size = 23.dp, box = 42.dp, onClick = plus); Input(Modifier.weight(1f).padding(start = 3.dp), 52)
                    if (c is Person && !ready) IconBtn(Ic.giftFill, "Send a gift", Modifier.padding(vertical = 5.dp), tint = s.soft, size = 21.dp, box = 40.dp) { u.giftFor = c.id; u.go(Ui.STORE); u.say("Pick something for ${c.shown}") }
                    Box(Modifier.padding(vertical = 6.dp)) { Smile(s.soft, Ic.smileFill, 40) }
                    if (ready) Box(Modifier.padding(horizontal = 4.dp, vertical = 9.dp)) { Send(34, 17) }
                }
            }
        }
        if (vm.picker.isNotEmpty()) Box(Modifier.background(if (frost != null) s.deep else s.chat)) { PickerPanel(vm.picker, { vm.picker = it }, Modifier.height(330.dp), { vm.insert(it); u.used(it) }) { item, sticker -> vm.picker = ""; vm.send(Media(if (sticker) Media.STICKER else Media.GIF, item.url, item.title, w = item.w, h = item.h)) } }
    }
    // Reply lines live deep inside the list, so they jump through this.
    DisposableEffect(vm) { u.jumpTo = { if (it.startsWith(Story.REF)) u.storyRef(it) else vm.jump(it) }; onDispose { u.jumpTo = null } }
}
