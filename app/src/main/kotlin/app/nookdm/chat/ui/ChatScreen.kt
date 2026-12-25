package app.nookdm.chat.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.nookdm.chat.data.Chat
import app.nookdm.chat.data.Group
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.SYS
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.Emoji
import app.nookdm.chat.engine.STATUS_NAME
import app.nookdm.chat.engine.World
import app.nookdm.chat.engine.Track
import app.nookdm.chat.engine.hash
import coil3.compose.AsyncImage
import kotlin.math.min
import kotlin.math.roundToInt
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
    data class Seen(val text: String) : Entry { override val key = "seen" }
    data object Start : Entry { override val key = "start" }
}

private fun breaks(old: Message?, new: Message?, newest: String) = old == null || new == null || old.sender != new.sender || new.ts - old.ts > 7 * MINUTE || new.reply != null || new.id == newest || Clock.day(old.ts) != Clock.day(new.ts)

private fun entries(list: List<Message>, c: Chat, whole: Boolean, newest: String, typing: Boolean, failed: Boolean, theme: String): List<Entry> = buildList {
    if (failed) add(Entry.Failed)
    if (typing) add(Entry.Typing)
    val top = list.firstOrNull()
    if (top?.mine == true && !failed) { val read = c.seenTs >= top.ts; if (theme == "imessage") add(Entry.Seen(if (read) "Read ${Clock.time(c.seenTs)}" else "Delivered")) else if (read && theme in setOf("discord", "slack", "lantern")) add(Entry.Seen("Seen")) }
    for ((i, m) in list.withIndex()) {
        val older = list.getOrNull(i + 1)
        add(if (m.sender == SYS) Entry.Sys(m) else Entry.Msg(m, breaks(older, m, newest), breaks(m, list.getOrNull(i - 1), newest)))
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
    val messages by vm.messages.collectAsStateWithLifecycle()
    val total by vm.total.collectAsStateWithLifecycle()
    val pinned by vm.pinned.collectAsStateWithLifecycle()
    val typing = x.typing(id); val error = x.live[id]?.error
    val list = messages.orEmpty()
    val rows = remember(messages, c.seenTs, c.title, total, vm.newest, typing.isNotEmpty(), error != null, s.id) { if (messages == null) emptyList() else entries(list, c, list.size >= total, vm.newest, typing.isNotEmpty() && !s.flat, error != null, s.id) }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var flash by remember { mutableStateOf("") }
    val target = vm.target
    var height by remember { mutableIntStateOf(0) }
    LaunchedEffect(target, rows) {
        if (target.isEmpty()) return@LaunchedEffect
        val i = rows.indexOfFirst { it.key == target }
        if (i >= 0) { state.scrollToItem(i, -height / 2); flash = target; vm.target = "" }
    }
    // Stay at the bottom when something new arrives, unless you scrolled up to read.
    val newestKey = list.firstOrNull()?.id
    LaunchedEffect(newestKey, typing, error) { if (target.isEmpty() && (state.firstVisibleItemIndex <= 2 || list.firstOrNull()?.mine == true && newestKey != null && System.currentTimeMillis() - list.first().ts < 1500)) state.animateScrollToItem(0) }
    LaunchedEffect(state) { snapshotFlow { state.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) > totalItemsCount - 25 } }.collect { if (it) vm.older() } }
    val away by remember { derivedStateOf { state.firstVisibleItemIndex > 6 } }
    BackHandler(vm.picker.isNotEmpty() || vm.finding) { if (vm.picker.isNotEmpty()) vm.picker = "" else vm.find(false) }

    val log: @Composable (Modifier, PaddingValues) -> Unit = { modifier, pad ->
        LazyColumn(modifier.onSizeChanged { height = it.height }, state, contentPadding = pad, reverseLayout = true) {
            items(rows, { it.key }, { it::class }) { e ->
                when (e) {
                    is Entry.Msg -> MessageRow(e.m, c, e.first, e.last, flash == e.m.id, { flash = "" }, vm)
                    is Entry.Sys -> SystemLine(e.m)
                    is Entry.Day -> DayLine(Clock.long(e.ts))
                    Entry.New -> DayLine("New messages", true)
                    Entry.Typing -> TypingBubble(c is Group)
                    is Entry.Seen -> Txt(e.text, Modifier.fillMaxWidth().padding(start = if (s.flat) 72.dp else 16.dp, end = 16.dp, top = 3.dp), 11.5f, s.muted, FontWeight.Medium, align = if (s.flat) TextAlign.Start else TextAlign.End)
                    Entry.Failed -> if (error != null) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).background(Danger.copy(alpha = .14f), RoundedCornerShape(12.dp)).padding(12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                        Txt(error.message ?: "Something went wrong.", Modifier.weight(1f), 14f, s.bright)
                        if (error.code in setOf("nokey", "badkey", "nomodel")) Btn("Settings", tone = Tone.SOFT, small = true) { u.page("keys") }
                        Btn("Retry", small = true) { u.graph.engine.retry(id) }
                    }
                    Entry.Start -> ChatStart(c)
                }
            }
        }
    }
    val jumpButton: @Composable BoxScope.(PaddingValues) -> Unit = { pad ->
        AnimatedVisibility(away, Modifier.align(Alignment.BottomEnd).padding(pad).padding(14.dp), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Box(Modifier.shadow(5.dp, CircleShape).background(s.card).clickable(onClickLabel = "Go to the newest message") { scope.launch { state.animateScrollToItem(0) } }.size(42.dp), Alignment.Center) { Icon(Ic.down2, "Newest", Modifier.size(22.dp), s.bright) }
        }
    }

    if (s.id == "imessage") {
        // Messages run underneath both bars, which blur them.
        val frost = rememberFrost()
        var top by remember { mutableIntStateOf(0) }; var bottom by remember { mutableIntStateOf(0) }
        val pad = with(density) { PaddingValues(top = top.toDp() + 8.dp, bottom = bottom.toDp() + 8.dp) }
        Box(Modifier.fillMaxSize().background(s.chat)) {
            Box(Modifier.fillMaxSize().frostSource(frost).background(s.chat)) { log(Modifier.fillMaxSize(), pad) }
            Column(Modifier.onSizeChanged { top = it.height }.frosted(frost, s.header)) { Header(c, vm, typing, pinned.isNotEmpty()); if (vm.finding) FindBar(vm); Line() }
            jumpButton(pad)
            Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { bottom = it.height }.frosted(frost, Color.Black)) { Composer(c, vm) }
        }
    } else Column(Modifier.fillMaxSize().background(s.chat)) {
        Header(c, vm, typing, pinned.isNotEmpty())
        if (vm.finding) FindBar(vm)
        Box(Modifier.weight(1f).wallpaper(x.settings.wallpaper)) { log(Modifier.fillMaxSize(), PaddingValues(vertical = 8.dp)); jumpButton(PaddingValues()) }
        if (s.flat && typing.isNotEmpty()) Row(Modifier.padding(horizontal = 16.dp, vertical = 3.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Dots(s.soft, 5.dp); Txt("**${x.name(typing)}** is typing...", size = 13f, color = s.soft, lines = 1, rich = true) }
        Composer(c, vm)
    }
}

// ============================================================ the top
@Composable
private fun Header(c: Chat, vm: ChatModel, typing: String, pins: Boolean) {
    val s = skin; val u = ui; val x = snap
    val p = c as? Person
    val presence = p?.let { x.presence(it) }
    val sub = when {
        typing.isNotEmpty() -> if (c is Group) "${x.name(typing)} is typing..." else "typing..."
        c is Group -> (listOf("You") + x.members(c).map { it.shown }).joinToString(", ")
        presence != null && presence.status == "offline" && presence.text.isEmpty() -> "Offline, ${Clock.theirs(p, x.now)} there"
        else -> x.line(p!!)
    }
    val details = { if (p != null) u.profile(p.id) else u.show(Sheet.GroupInfo(c.id)) }
    @Composable fun Actions(tint: Color) {
        if (pins && x.settings.showPins) IconBtn(Ic.pin, "Pinned messages", tint = tint, size = 22.dp, box = 42.dp) { u.show(Sheet.Pins(c.id)) }
        if (x.settings.showSearch) IconBtn(Ic.search, "Search this chat", tint = tint, size = 22.dp, box = 42.dp) { vm.find(!vm.finding) }
    }
    @Composable fun Title(size: Float, w: FontWeight, align: TextAlign? = null) = if (p != null) Name(p, size = size, weight = w, align = align) else Txt(c.title, size = size, color = s.bright, weight = w, lines = 1, align = align)
    val subColor = if (typing.isNotEmpty() || presence?.rich != null && s.id == "discord") Online else if (typing.isNotEmpty()) s.link else s.muted
    if (s.id == "imessage") {
        Box(Modifier.fillMaxWidth().statusBarsPadding().height(80.dp)) {
            Row(Modifier.align(Alignment.CenterStart).padding(start = 6.dp).clip(CircleShape).clickable { u.back() }.padding(8.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { Icon(Ic.back, "Back", Modifier.size(26.dp), s.accent); Count(x.chats.count { it.id != c.id && it.unread > 0 && !it.muted }) }
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).clickable(onClick = details).widthIn(max = 190.dp).padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                ChatAvatar(c, 44.dp, ring = s.header, animate = true)
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f, false)) { Title(12.5f, FontWeight.Medium, TextAlign.Center) }; Icon(Ic.next, null, Modifier.size(11.dp), s.muted) }
            }
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) { Actions(s.accent) }
        }
        return
    }
    Row(Modifier.fillMaxWidth().background(if (s.id == "slack") s.chat else if (s.id == "discord") s.chat else s.header).statusBarsPadding().height(if (s.id == "lantern") 66.dp else 60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Ic.back, "Back", tint = s.bright, box = 42.dp) { u.back() }
        Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Details", onClick = details).padding(horizontal = 5.dp, vertical = 5.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            val ring = if (s.flat) s.chat else s.header
            when (s.id) { "slack" -> ChatAvatar(c, 30.dp, status = true, ring = ring); "telegram", "whatsapp" -> ChatAvatar(c, 40.dp, ring = ring, animate = true); else -> ChatAvatar(c, 36.dp, status = s.id != "signal", ring = ring, animate = true) }
            Column {
                when (s.id) { "lantern" -> Title(19f, FontWeight.ExtraBold); "slack" -> Title(17f, FontWeight.Black); "signal" -> Title(17f, FontWeight.SemiBold); else -> Title(16.5f, FontWeight.SemiBold) }
                if (s.id == "signal") Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { if (typing.isEmpty()) Icon(Ic.lock, null, Modifier.size(11.dp), s.muted); Txt(if (typing.isNotEmpty()) sub else "Saved on this phone", size = 12f, color = s.muted, lines = 1) }
                else if (sub.isNotEmpty()) Txt(sub, size = 12.5f, color = subColor, lines = 1)
            }
        }
        Actions(if (s.id == "whatsapp") Color.White else s.soft)
        IconBtn(Ic.dots, "Details", tint = if (s.id == "whatsapp") Color.White else s.soft, size = 22.dp, box = 42.dp, onClick = details)
    }
    if (s.id in setOf("discord", "slack", "telegram")) Line()
}

@Composable
private fun FindBar(vm: ChatModel) {
    val s = skin
    var q by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.fillMaxWidth().background(if (s.id == "imessage") Color.Transparent else s.header.copy(alpha = if (s.id == "slack") 0f else 1f)).padding(start = 12.dp, end = 2.dp, bottom = 7.dp, top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp), Arrangement.spacedBy(5.dp), if (left) Alignment.Start else Alignment.CenterHorizontally) {
        ChatAvatar(c, 84.dp, ring = s.chat, animate = true); Spacer(Modifier.height(6.dp))
        if (c is Person) { Name(c, size = 25f, weight = FontWeight.ExtraBold); Txt(c.username, size = 16f, color = s.soft) } else Txt(c.title, size = 25f, color = s.bright, weight = FontWeight.ExtraBold)
        Txt(if (c is Group) "Welcome to the beginning of **${c.title}**." else "This is the beginning of your direct messages with **${c.title}**.", size = 14.5f, color = s.muted, rich = true, align = if (left) null else TextAlign.Center)
    }
}

@Composable
private fun SystemLine(m: Message) = Row(Modifier.fillMaxWidth().padding(horizontal = if (skin.flat) 26.dp else 30.dp, vertical = 7.dp), Arrangement.spacedBy(if (skin.flat) 24.dp else 7.dp, if (skin.flat) Alignment.Start else Alignment.CenterHorizontally), Alignment.CenterVertically) {
    Icon(if ("pinned" in m.text) Ic.pin else Ic.users, null, Modifier.size(15.dp), skin.muted); Txt(m.text, Modifier.weight(1f, false), 13.5f, skin.muted, align = if (skin.flat) null else TextAlign.Center)
}

@Composable
private fun DayLine(text: String, new: Boolean = false) {
    val s = skin
    val fg = if (new) (if (s.id == "discord" || s.id == "slack") Danger else s.link) else if (s.id == "slack") s.text else s.muted
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.Center, Alignment.CenterVertically) {
        val line = Modifier.weight(1f).height(1.dp).background(if (new && s.flat) Danger.copy(alpha = .6f) else s.line)
        if (s.flat) Box(line)
        val box = when (s.id) { "slack" -> Modifier.border(1.dp, if (new) Danger else s.line, CircleShape).padding(horizontal = 13.dp, vertical = 5.dp); "whatsapp", "telegram" -> Modifier.background(if (new) s.accent else s.card.copy(alpha = .92f), RoundedCornerShape(if (s.id == "telegram") 14.dp else 9.dp)).padding(horizontal = 12.dp, vertical = 5.dp); else -> Modifier.padding(horizontal = 9.dp) }
        Txt(text, box, if (s.flat) 12f else 12.5f, if (new && s.id in setOf("whatsapp", "telegram")) s.onAccent else fg, FontWeight.SemiBold)
        if (s.flat) Box(line)
    }
}

@Composable
private fun TypingBubble(group: Boolean) = Box(Modifier.padding(start = if (group) 50.dp else 14.dp, top = 8.dp, bottom = 2.dp)) { Box(Modifier.background(skin.them, BubbleShape(skin.id, false, true, true)).padding(horizontal = 14.dp, vertical = 13.dp)) { Dots(skin.soft) } }

// ============================================================ one message
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(m: Message, c: Chat, first: Boolean, last: Boolean, flash: Boolean, flashed: () -> Unit, vm: ChatModel) {
    val s = skin; val u = ui; val x = snap; val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    val far = with(LocalDensity.current) { 64.dp.toPx() }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(flash) { if (flash) { glow.snapTo(1f); glow.animateTo(0f, tween(1500)); flashed() } }
    val sender = x.wearer(m.sender)
    val compact = x.settings.compact
    val reply = { if (!m.deleted) { vm.answer(m); u.buzz(12) } }
    val hold = Modifier.combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = "Message options", onLongClick = { if (!m.deleted) { u.buzz(12); u.show(Sheet.MessageMenu(m, reply)) } }) {}
    Box(
        Modifier.fillMaxWidth().drawBehind { if (glow.value > 0) drawRect(s.accent.copy(alpha = .3f * glow.value)) }
            .draggable(rememberDraggableState { d -> scope.launch { pull.snapTo((pull.value + d * .55f).coerceIn(if (s.id == "discord" || s.id == "imessage") 0f else -far, far)) } }, Orientation.Horizontal, onDragStopped = { if (kotlin.math.abs(pull.value) > far * .7f) reply(); pull.animateTo(0f) }),
    ) {
        if (pull.value != 0f) Icon(Ic.reply, null, Modifier.align(if (pull.value > 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 14.dp).size(22.dp).alpha((kotlin.math.abs(pull.value) / far).coerceIn(0f, 1f)), s.link)
        Box(Modifier.offset { IntOffset(pull.value.roundToInt(), 0) }) {
            if (s.flat) FlatMessage(m, c, sender, first, compact, hold) else BubbleMessage(m, c, first, last, compact, hold)
        }
    }
}

@Composable
private fun FlatMessage(m: Message, c: Chat, sender: app.nookdm.chat.data.Wearer?, first: Boolean, compact: Boolean, hold: Modifier) {
    val s = skin; val u = ui; val x = snap; val slack = s.id == "slack"
    val side = if (slack) 36.dp else 40.dp
    Column(Modifier.fillMaxWidth().background(if (m.pinned) Idle.copy(alpha = .07f) else Color.Transparent).then(hold).padding(start = 14.dp, end = 14.dp, top = if (first) (if (compact) 7.dp else if (slack) 9.dp else 14.dp) else (if (compact) 0.dp else 2.dp), bottom = if (compact) 0.dp else 2.dp)) {
        if (m.reply != null) Row(Modifier.padding(start = if (compact) 6.dp else 20.dp, bottom = 3.dp).clickable { u.jumpTo?.invoke(m.reply.id) }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(28.dp, 10.dp)) { val r = 6.dp.toPx(); drawPath(Path().apply { moveTo(0f, size.height + 3.dp.toPx()); lineTo(0f, size.height / 2 + r); quadraticTo(0f, size.height / 2, r, size.height / 2); lineTo(size.width, size.height / 2) }, s.button, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
            Avatar(x.wearer(m.reply.sender), 17.dp, deco = false); Txt(x.name(m.reply.sender), size = 13f, color = s.soft, weight = FontWeight.SemiBold, lines = 1); Txt(m.reply.text, Modifier.weight(1f, false), 13f, s.muted, lines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!compact) { if (first) Box(Modifier.padding(top = 2.dp).clickable(null, null, onClickLabel = "Profile") { u.profile(m.sender) }) { Avatar(sender, side, ring = s.chat) } else Spacer(Modifier.width(side)) }
            Column(Modifier.weight(1f)) {
                if (first) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val tap = Modifier.weight(1f, false).clickable { u.profile(m.sender) }
                    if (sender != null) Name(sender, tap, if (slack) 15.5f else 16f, weight = if (slack) FontWeight.Black else FontWeight.SemiBold, animate = false) else Txt("Former friend", tap, 16f, s.muted, FontWeight.SemiBold)
                    Txt(Clock.stamp(m.ts, x.now), size = 12f, color = s.muted, lines = 1); if (m.pinned) Icon(Ic.pin, "Pinned", Modifier.size(12.dp), s.muted)
                }
                Body(m, c, Color.Unspecified)
                Reactions(m)
            }
        }
    }
}

@Composable
private fun BubbleMessage(m: Message, c: Chat, first: Boolean, last: Boolean, compact: Boolean, hold: Modifier) {
    val s = skin; val u = ui; val x = snap; val mine = m.mine; val group = c is Group
    val sticker = m.media?.type == Media.STICKER
    val big = m.media == null && !m.deleted && remember(m.text) { Emoji.onlyCount(m.text) in 1..8 }
    val bare = sticker || big
    val pic = m.isPicture && !sticker
    val warm = if (s.id == "lantern") heat(m.ts, x.now, 40 * MINUTE) else 0f
    val bg = when { s.id == "lantern" -> if (mine) lerp(s.me, Color(0xFF97480F), warm) else lerp(s.them, Color(0xFF5A3716), warm); mine -> s.me; else -> s.them }
    val fg = if (mine) s.onMe else s.onThem
    val shape = remember(s.id, mine, first, last) { BubbleShape(s.id, mine, first, last) }
    val arrive = remember { Animatable(if (System.currentTimeMillis() - m.ts < 1500) .86f else 1f) }
    val motion = LocalMotion.current
    LaunchedEffect(Unit) { if (motion) arrive.animateTo(1f, androidx.compose.animation.core.spring(.62f, 500f)) else arrive.snapTo(1f) }
    Row(Modifier.fillMaxWidth().then(hold).padding(start = 12.dp, end = 12.dp, top = if (first) (if (compact) 5.dp else 9.dp) else (if (compact) .5.dp else 1.5.dp), bottom = if (compact) .5.dp else 1.5.dp), if (mine) Arrangement.End else Arrangement.Start) {
        if (group && !mine) { if (last) Box(Modifier.align(Alignment.Bottom).clip(CircleShape).clickable(onClickLabel = "Profile") { u.profile(m.sender) }) { Avatar(x.wearer(m.sender), 30.dp, deco = false) } else Spacer(Modifier.width(30.dp)); Spacer(Modifier.width(9.dp)) }
        Column(Modifier.weight(1f, false).padding(start = if (mine) 48.dp else 0.dp, end = if (mine) 0.dp else 42.dp).graphicsLayer { scaleX = arrive.value; scaleY = arrive.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (mine) 1f else 0f, 1f) }, horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            val nameIn = group && !mine && first && s.id in setOf("whatsapp", "telegram", "signal") && !bare
            val nameTag: @Composable () -> Unit = { Txt(x.name(m.sender), Modifier.padding(bottom = 2.dp), 13f, hue(x.wearer(m.sender)?.hue ?: 1).let { lerp(it, Color.White, .35f) }, FontWeight.SemiBold, 1) }
            if (group && !mine && first && !nameIn) Box(Modifier.padding(start = 12.dp)) { nameTag() }
            val frame = if (bare) Modifier else Modifier.glow(.3f * warm)
                .then(if (s.id == "whatsapp") Modifier.shadow(1.dp, shape, false) else Modifier).background(bg, shape)
            Column(frame.padding(if (bare) PaddingValues(0.dp) else if (pic) PaddingValues(4.dp) else if (compact) PaddingValues(10.dp, 4.dp) else if (s.id == "imessage" || s.id == "signal") PaddingValues(13.dp, 8.dp) else PaddingValues(11.dp, 7.dp))) {
                if (nameIn) Box(Modifier.padding(horizontal = if (pic) 7.dp else 0.dp)) { nameTag() }
                if (m.reply != null) Column(Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(7.dp)).background(Color.Black.copy(alpha = .2f)).clickable { u.jumpTo?.invoke(m.reply.id) }.drawBehind { drawRect(if (mine) s.onMe else s.link, size = Size(3.dp.toPx(), size.height)) }.padding(start = 11.dp, end = 11.dp, top = 5.dp, bottom = 5.dp)) {
                    Txt(x.name(m.reply.sender), size = 13f, color = if (mine) s.onMe else s.link, weight = FontWeight.SemiBold, lines = 1); Txt(m.reply.text, size = 13.5f, color = fg.copy(alpha = .8f), lines = 2)
                }
                val stamp: @Composable () -> Unit = {
                    val tone = if (bare) s.muted else fg.copy(alpha = .68f)
                    if (s.id != "imessage") Row(Modifier.padding(end = if (pic) 5.dp else 0.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        if (m.pinned) Icon(Ic.pin, "Pinned", Modifier.size(11.dp), tone)
                        Text((if (m.edited) "edited " else "") + Clock.time(m.ts), color = tone, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, style = TextStyle(fontFamily = s.font))
                        if (mine) Ticks(m, c, x.now, plain = tone)
                    } else Box(Modifier)
                }
                val textOnly = m.media == null && !big
                if (textOnly || pic && m.text.isNotEmpty()) {
                    if (pic) Picture(m.media!!)
                    val lines = remember { TextLines() }
                    Box(if (pic) Modifier.padding(start = 7.dp, end = 3.dp, top = 5.dp, bottom = 2.dp) else Modifier) { TimeAfterText(lines, stamp) { MessageText(m, fg, lines) } }
                } else Column(horizontalAlignment = Alignment.End) { Body(m, c, fg); Box(Modifier.padding(top = 3.dp)) { stamp() } }
            }
            if (m.edited && s.id == "imessage") Txt("Edited", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), 11f, s.muted)
            Box(Modifier.offset(y = if (m.reactions.isEmpty()) 0.dp else (-5).dp).padding(horizontal = 6.dp)) { Reactions(m) }
        }
    }
}

@Composable
private fun MessageText(m: Message, color: Color, lines: TextLines? = null) {
    val s = skin; val k = snap.settings.scale / 100f
    if (m.deleted) { Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.ban, null, Modifier.size(14.dp), if (color == Color.Unspecified) s.muted else color.copy(alpha = .6f)); Text("message deleted", color = if (color == Color.Unspecified) s.muted else color.copy(alpha = .6f), fontSize = (15 * k).sp, style = TextStyle(fontFamily = s.font, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) }; return }
    val big = Emoji.onlyCount(m.text)
    val base = if (s.id == "slack") 15.5f else 16f
    val c = if (color == Color.Unspecified) s.text else color
    if (big in 1..8) { EmojiText(m.text, fontSize = (if (big <= 3) 42 else 32).times(k).sp, lineHeight = (if (big <= 3) 50 else 40).times(k).sp, emojiSize = 1.1f); return }
    val link = if (m.mine && !s.flat) c else s.link
    EmojiText(m.text, color = c, fontSize = (base * k).sp, lineHeight = (base * 1.36f * k).sp, rich = true, linkColor = link, tail = if (m.edited && s.flat) " (edited)" else "", onLayout = { lines?.layout = it })
}

@Composable
private fun Body(m: Message, c: Chat, color: Color) {
    val med = m.media
    val fg = if (color == Color.Unspecified) skin.text else color
    if (med != null && !m.deleted) Box(Modifier.padding(vertical = if (skin.flat) 4.dp else 0.dp)) {
        when (med.type) { Media.VOICE -> Voice(m, med, fg); Media.GIFT -> Gift(med, c, fg); Media.MUSIC -> Music(m, med, c, fg); else -> Picture(med) }
    }
    if (m.text.isNotEmpty() || m.deleted) MessageText(m, color)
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

/** Voice notes are written, not recorded. Playing one only moves the waveform. */
@Composable
private fun Voice(m: Message, med: Media, fg: Color) {
    val s = skin; val seconds = med.w.coerceAtLeast(1); val scope = rememberCoroutineScope()
    val at = remember { Animatable(0f) }
    var open by rememberSaveable(m.id) { mutableStateOf(false) }
    val bars = remember(m.id) { FloatArray(32) { .18f + (hash(m.id + it) * .82).toFloat() } }
    val on = if (s.id == "whatsapp" && !m.mine) Color(0xFF53BDEB) else if (s.flat) s.link else fg
    Column(Modifier.widthIn(max = 262.dp).animateContentSize()) {
        Row((if (s.flat) Modifier.background(s.card, RoundedCornerShape(if (s.id == "slack") 8.dp else 24.dp)).padding(8.dp) else Modifier.padding(top = 2.dp)), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(if (s.flat) s.accent else fg.copy(alpha = .17f)).clickable { scope.launch { if (at.isRunning) at.stop() else { if (at.value >= 1f) at.snapTo(0f); at.animateTo(1f, tween(((1 - at.value) * seconds * 1000).toInt(), easing = LinearEasing)); at.snapTo(0f) } } }, Alignment.Center) { Icon(if (at.isRunning) Ic.pause else Ic.play, if (at.isRunning) "Pause" else "Play voice message", Modifier.size(20.dp), if (s.flat) Color.White else fg) }
            Canvas(Modifier.width(134.dp).height(30.dp)) { val step = size.width / bars.size; for ((i, b) in bars.withIndex()) drawLine(if ((i + .5f) / bars.size <= at.value) on else fg.copy(alpha = .36f), Offset(step * (i + .5f), size.height * (.5f - b / 2)), Offset(step * (i + .5f), size.height * (.5f + b / 2)), step * .5f, StrokeCap.Round) }
            Txt(mmss(if (at.value > 0) (at.value * seconds).toInt() else seconds), Modifier.padding(end = 6.dp), 12.5f, fg.copy(alpha = .8f), lines = 1)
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
    Column(Modifier.widthIn(max = 268.dp).then(if (s.flat) Modifier.background(s.card, RoundedCornerShape(if (s.id == "slack") 8.dp else 14.dp)).padding(12.dp) else Modifier), Arrangement.spacedBy(9.dp)) {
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
    if (m.reactions.isEmpty() || m.deleted) return
    val s = skin; val u = ui
    FlowRow(Modifier.padding(top = if (s.flat) 4.dp else 0.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(5.dp)) {
        for (r in m.reactions) {
            val me = ME in r.by; val shape = if (s.id == "discord") RoundedCornerShape(8.dp) else CircleShape
            Row(Modifier.clip(shape).then(if (s.flat) Modifier else Modifier.background(s.chat).padding(1.5.dp).clip(shape)).background(if (me) lerp(s.card, s.accent, .38f) else s.card).border(1.dp, if (me) s.accent else Color.Transparent, shape).clickable { u.react(m.id, r.emoji); u.buzz(8) }.semantics { contentDescription = "${r.emoji} ${r.by.size}" }.padding(horizontal = 7.dp, vertical = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Twemoji(r.emoji, 17.dp); if (r.by.size > 1 || s.flat) Txt("${r.by.size}", size = 13f, color = if (me) s.bright else s.soft, weight = FontWeight.SemiBold) }
        }
    }
}

// ============================================================ writing
@Composable
private fun Composer(c: Chat, vm: ChatModel) {
    val s = skin; val u = ui; val x = snap; val keys = LocalSoftwareKeyboardController.current; val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    var menu by remember { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.attach(uri) { u.say(it) } }
    val ready = vm.draft.text.isNotBlank() || vm.attached != null
    LaunchedEffect(vm.reply) { if (vm.reply != null) { runCatching { field.requestFocus() }; keys?.show() } }
    val plus = { menu = !menu }
    val smile = { if (vm.picker.isNotEmpty()) { vm.picker = "" } else { focus.clearFocus(); vm.picker = if (x.keys.klipy.isBlank()) "emoji" else "gifs" } }
    val send = { if (ready) vm.send() }
    val hint = when (s.id) { "discord" -> "Message ${if (c is Group) "" else "@"}${c.title}"; "slack" -> "Message ${c.title}"; "imessage" -> "iMessage"; "signal" -> "Message"; "lantern" -> "Say something"; else -> "Message" }

    @Composable fun Input(modifier: Modifier) = BasicTextField(
        vm.draft, { vm.draft = if (it.text.length <= 4000) it else it.copy(it.text.take(4000)) }, modifier.focusRequester(field).onFocusChanged { if (it.isFocused) vm.picker = "" }.semantics { contentDescription = "Message ${c.title}" },
        textStyle = TextStyle(s.bright, 16.sp, fontFamily = s.font, lineHeight = 21.sp), cursorBrush = SolidColor(s.link), maxLines = 6, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    ) { inner -> Box(Modifier.heightIn(min = 42.dp).padding(vertical = 10.dp), Alignment.CenterStart) { if (vm.draft.text.isEmpty()) Txt(hint, size = 16f, color = s.muted, lines = 1); inner() } }
    @Composable fun Smile(tint: Color = s.muted) = IconBtn(if (vm.picker.isNotEmpty()) Ic.text else Ic.smile, if (vm.picker.isNotEmpty()) "Keyboard" else "GIFs, stickers and emoji", tint = tint, box = 42.dp) { if (vm.picker.isNotEmpty()) { vm.picker = ""; runCatching { field.requestFocus() }; keys?.show() } else smile() }
    @Composable fun Send(size: Int = 44, icon: Int = 22, bg: Color = s.accent, off: Color = s.button, fg: Color = s.onAccent, shape: androidx.compose.ui.graphics.Shape = CircleShape) = Box(Modifier.size(size.dp).clip(shape).background(if (ready) bg else off).clickable(enabled = ready, onClickLabel = "Send", onClick = send), Alignment.Center) { Icon(s.send, "Send", Modifier.size(icon.dp), if (ready) fg else fg.copy(alpha = .45f)) }

    Column(Modifier.fillMaxWidth().background(if (s.id == "telegram") s.header else if (s.id == "imessage" || s.id == "whatsapp") Color.Transparent else s.chat).then(if (vm.picker.isEmpty()) Modifier.navigationBarsPadding().imePadding() else Modifier.navigationBarsPadding())) {
        vm.reply?.let { r ->
            Row(Modifier.fillMaxWidth().background(s.card.copy(alpha = if (s.id == "imessage") .7f else 1f)).padding(start = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Ic.reply, null, Modifier.size(18.dp), s.link); Column(Modifier.weight(1f).padding(vertical = 7.dp)) { Txt("Replying to ${x.name(r.sender)}", size = 13f, color = s.link, weight = FontWeight.SemiBold, lines = 1); Txt(r.text, size = 13f, color = s.soft, lines = 1) }
                IconBtn(Ic.x, "Cancel reply", size = 18.dp, tint = s.muted) { vm.reply = null }
            }
        }
        vm.attached?.let { a -> Box(Modifier.padding(12.dp)) { AsyncImage(picture(a.url), "Attached picture", Modifier.size(92.dp).clip(RoundedCornerShape(12.dp)).background(s.card), contentScale = ContentScale.Crop); IconBtn(Ic.x, "Remove picture", Modifier.align(Alignment.TopEnd).background(Color.Black.copy(alpha = .6f), CircleShape), Color.White, 15.dp, 28.dp) { vm.attached = null } } }
        AnimatedVisibility(menu) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(9.dp)) {
                for ((icon, label, go) in listOf(Triple(Ic.img, "Photo") { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Triple(Ic.link, "Image link") { u.show(Sheet.Link("Send a picture") { vm.attached = Media(Media.IMAGE, it) }) }, Triple(Ic.smile, "GIF or sticker") { focus.clearFocus(); vm.picker = "gifs" }))
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(s.card).clickable { menu = false; go() }.padding(vertical = 12.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Icon(icon, null, Modifier.size(23.dp), s.link); Txt(label, size = 13f, color = s.soft, weight = FontWeight.Medium, lines = 1) }
            }
        }
        when (s.id) {
            "whatsapp" -> Row(Modifier.fillMaxWidth().padding(6.dp), Arrangement.spacedBy(6.dp), Alignment.Bottom) { Row(Modifier.weight(1f).background(s.input, RoundedCornerShape(24.dp)).padding(horizontal = 3.dp), verticalAlignment = Alignment.Bottom) { Smile(); Input(Modifier.weight(1f)); IconBtn(Ic.plus, "Add a picture", tint = s.muted, box = 42.dp, onClick = plus) }; Send(47, off = s.accent) }
            "telegram" -> Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) { Smile(); Input(Modifier.weight(1f).padding(start = 5.dp)); IconBtn(Ic.plus, "Add a picture", tint = s.muted, box = 42.dp, onClick = plus); Send(44, 27, Color.Transparent, Color.Transparent, Color(0xFF5DA8E6)) }
            "signal" -> Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) { Row(Modifier.weight(1f).background(s.input, RoundedCornerShape(22.dp)).padding(horizontal = 2.dp), verticalAlignment = Alignment.Bottom) { Smile(); Input(Modifier.weight(1f)) ; Spacer(Modifier.width(10.dp)) }; if (ready) Send(42) else Box(Modifier.size(42.dp).clip(CircleShape).background(s.input).clickable(onClickLabel = "Add a picture", onClick = plus), Alignment.Center) { Icon(Ic.plus, "Add a picture", Modifier.size(23.dp), s.bright) } }
            "imessage" -> Row(Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                Box(Modifier.padding(bottom = 3.dp).size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = .13f)).clickable(onClickLabel = "Add a picture", onClick = plus), Alignment.Center) { Icon(Ic.plus, "Add a picture", Modifier.size(21.dp), s.soft) }
                Row(Modifier.weight(1f).border(1.dp, Color.White.copy(alpha = .2f), RoundedCornerShape(21.dp)).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.Bottom) { Input(Modifier.weight(1f)); Smile(); if (ready) Box(Modifier.padding(bottom = 5.dp)) { Send(32, 20) } }
            }
            "slack" -> Column(Modifier.fillMaxWidth().padding(10.dp).border(1.dp, Color(0xFF565856), RoundedCornerShape(9.dp)).background(s.card, RoundedCornerShape(9.dp)).padding(horizontal = 4.dp)) { Input(Modifier.fillMaxWidth().padding(horizontal = 10.dp)); Row(verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.plus, "Add a picture", box = 40.dp, onClick = plus); Smile(s.soft); Spacer(Modifier.weight(1f)); Send(38, 17, Color(0xFF007A5A), Color.Transparent, Color.White, RoundedCornerShape(5.dp)); Spacer(Modifier.width(4.dp)) } }
            "lantern" -> Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(9.dp), Alignment.Bottom) {
                Row(Modifier.weight(1f).background(s.input, RoundedCornerShape(21.dp, 21.dp, 21.dp, 6.dp)).padding(start = 2.dp, end = 2.dp), verticalAlignment = Alignment.Bottom) { IconBtn(Ic.plus, "Add a picture", tint = s.muted, box = 42.dp, onClick = plus); Input(Modifier.weight(1f)); Smile() }
                Box(Modifier.drawBehind { if (ready) drawCircle(Brush.radialGradient(listOf(Color(0x80FF9A3C), Color.Transparent), radius = size.width * .95f), size.width * .95f) }) { Send(44, 23) }
            }
            else -> Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(s.input).clickable(onClickLabel = "Add a picture", onClick = plus), Alignment.Center) { Icon(Ic.plus, "Add a picture", Modifier.size(22.dp), s.soft) }
                Row(Modifier.weight(1f).background(s.input, RoundedCornerShape(21.dp)).padding(start = 15.dp, end = 2.dp), verticalAlignment = Alignment.Bottom) { Input(Modifier.weight(1f)); Smile(s.soft) }
                Send(42, 20)
            }
        }
        if (vm.picker.isNotEmpty()) PickerPanel(vm.picker, { vm.picker = it }, Modifier.height(330.dp), { vm.insert(it); u.used(it) }) { item, sticker -> vm.picker = ""; vm.send(Media(if (sticker) Media.STICKER else Media.GIF, item.url, item.title, w = item.w, h = item.h)) }
    }
    // Reply lines live deep inside the list, so they jump through this.
    DisposableEffect(vm) { u.jumpTo = { vm.jump(it) }; onDispose { u.jumpTo = null } }
}
