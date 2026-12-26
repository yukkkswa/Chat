package app.nookdm.chat.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import app.nookdm.chat.engine.burstsIn
import app.nookdm.chat.engine.timerName
import app.nookdm.chat.engine.timersIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.nookdm.chat.CHANGELOG
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.SYS
import app.nookdm.chat.data.newId
import app.nookdm.chat.engine.previewOf
import app.nookdm.chat.net.okImage
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val QUICK = listOf("❤️", "😂", "😭", "👍", "💀", "🔥")

/**
 * Android measures a dialog of its own default width twice, narrow and wide. An emoji at the end of a line then moves
 * back and forth, and the dialog is laid out again in every frame for as long as it is open. So dialogs set their width.
 */
private val STEADY = DialogProperties(usePlatformDefaultWidth = false)
private val OWN_WIDTH = Modifier.padding(horizontal = 30.dp)

/** Draws every open sheet, the newest on top. */
@Composable
fun SheetHost() {
    val u = ui
    for (sheet in u.sheets.toList()) androidx.compose.runtime.key(sheet) {
        val close = { u.close(sheet) }
        when (sheet) {
            is Sheet.MessageMenu -> Bottom(sheet) { MessageMenu(sheet, close) }
            is Sheet.MoreEmoji -> Bottom(sheet, scroll = false) { EmojiPane(Modifier.fillMaxWidth().height(430.dp)) { u.react(sheet.message, it, sheet.burst); u.closeAll() } }
            is Sheet.Timer -> Bottom(sheet) { TimerSheet(sheet.chat, close) }
            is Sheet.Presents -> Bottom(sheet) { PresentSheet(sheet.friend, close) }
            is Sheet.Once -> OnceView(sheet.message, close)
            is Sheet.Pins -> Bottom(sheet, scroll = false) { Pins(sheet.chat) }
            is Sheet.GroupEdit -> Bottom(sheet, scroll = false) { GroupEdit(sheet.id, close) }
            is Sheet.GroupInfo -> Bottom(sheet) { GroupInfo(sheet.id, close) }
            Sheet.EditMe -> Bottom(sheet) { EditMe(close) }
            is Sheet.Nick -> Bottom(sheet) { Nick(sheet.id, close) }
            is Sheet.Profile -> Bottom(sheet, bare = true) { ProfileSheet(sheet.id) }
            is Sheet.Inspect -> { BackHandler(onBack = close); InspectScreen(sheet.item, close) }
            is Sheet.Spin -> { BackHandler(onBack = close); CaseScreen(sheet.case, close) }
            is Sheet.Gift -> Bottom(sheet, scroll = false) { val friends = snap.friends; Title("Gift to a friend"); LazyColumn { items(friends, { it.id }) { f -> Row(Modifier.fillMaxWidth().clickable { u.giveTo(sheet.item, f.id) }.padding(horizontal = 18.dp, vertical = 9.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Avatar(f, 40.dp, deco = false, ring = skin.card); Column { Txt(f.shown, size = 16f, color = skin.bright, weight = FontWeight.SemiBold, lines = 1); Txt(f.username, size = 13.5f, color = skin.muted, lines = 1) } } } } }
            is Sheet.Link -> Bottom(sheet) { LinkSheet(sheet, close) }
            is Sheet.Picture -> PictureView(sheet.url, close)
            is Sheet.Ask -> AlertDialog(close, { Btn(sheet.yes, tone = if (sheet.danger) Tone.DANGER else Tone.MAIN, small = true) { close(); sheet.onYes() } }, dismissButton = { Btn("Cancel", tone = Tone.SOFT, small = true, onClick = close) }, title = { Txt(sheet.title, size = 20f, color = skin.bright, weight = FontWeight.Bold) }, text = { Txt(sheet.text, color = skin.soft) }, containerColor = skin.sheet, modifier = OWN_WIDTH, properties = STEADY)
            is Sheet.Menu -> Bottom(sheet) { if (sheet.title.isNotEmpty()) Title(sheet.title); for (o in sheet.options) Item(o.icon, o.label, danger = o.danger, onClick = { close(); o.go() }) { Count(o.count) } }
            is Sheet.Recap -> RecapScreen(sheet.year, close)
            Sheet.WhatsNew -> WhatsNew(close)
            Sheet.Accounts -> Bottom(sheet) { Accounts(close) }
            Sheet.NewPassword -> Bottom(sheet) { NewPassword(close) }
            Sheet.DeleteAccount -> Bottom(sheet) { DeleteAccount(close) }
            is Sheet.DevCall -> Bottom(sheet) { DevCallView(sheet.call) }
            is Sheet.NewPoll -> Bottom(sheet) { NewPoll(sheet, close) }
            is Sheet.Votes -> Bottom(sheet) { VotesSheet(sheet.message, close) }
            Sheet.NewStory -> NewStory(close)
            is Sheet.StoryView -> StoryViewer(sheet.who, sheet.only, close)
            is Sheet.TestCall -> Bottom(sheet) { TestCallView(sheet.id, close) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Bottom(sheet: Sheet, bare: Boolean = false, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val u = ui; val s = skin
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val shape = RoundedCornerShape(topStart = s.corner.coerceIn(10.dp, 22.dp), topEnd = s.corner.coerceIn(10.dp, 22.dp))
    ModalBottomSheet({ u.close(sheet) }, sheetState = state, shape = shape, containerColor = s.sheet, contentColor = s.text, scrimColor = Color.Black.copy(alpha = .6f), dragHandle = if (bare) null else ({ Box(Modifier.padding(vertical = 10.dp).size(38.dp, 4.dp).background(s.button, CircleShape)) }), contentWindowInsets = { WindowInsets.ime }) {
        if (bare) content() else Column((if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp), content = content)
    }
}

@Composable fun Title(text: String) = Txt(text, Modifier.padding(horizontal = 18.dp, vertical = 9.dp), 20f, skin.bright, FontWeight.Bold)

/** The colors of a super reaction. */
val SUPER = Brush.linearGradient(listOf(Color(0xFF7B61FF), Color(0xFFE24BC2), Color(0xFFFF8A4C)))

@Composable
private fun MessageMenu(sheet: Sheet.MessageMenu, close: () -> Unit) {
    val u = ui; val s = skin; val m = sheet.message; val clip = LocalClipboard.current; val scope = rememberCoroutineScope()
    var burst by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), Arrangement.SpaceBetween) {
        for (e in QUICK) Box(Modifier.size(45.dp).clip(CircleShape).background(s.hover).then(if (burst) Modifier.border(1.5.dp, SUPER, CircleShape) else Modifier).clickable { close(); u.react(m.id, e, burst) }, Alignment.Center) { Twemoji(e, 25.dp) }
        Box(Modifier.size(45.dp).clip(CircleShape).background(s.hover).clickable(onClickLabel = "More emoji") { u.show(Sheet.MoreEmoji(m.id, burst)) }, Alignment.Center) { Icon(Ic.plus, "More emoji", Modifier.size(22.dp), s.bright) }
    }
    if (burstsIn(s.id)) Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).clip(CircleShape).background(if (burst) SUPER else SolidColor(s.hover)).clickable { burst = !burst; u.tick() }.semantics { selected = burst }.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { Icon(Ic.spark, null, Modifier.size(17.dp), if (burst) Color.White else s.soft); Txt("Super Reaction", size = 14f, color = if (burst) Color.White else s.soft, weight = FontWeight.SemiBold) }
    Spacer(Modifier.height(7.dp))
    if (m.edited && m.was.isNotEmpty() && m.was != m.text) Txt("First sent as: ${m.was}", Modifier.padding(horizontal = 18.dp, vertical = 5.dp), 13f, s.muted, lines = 3)
    if (m.media?.credit?.isNotEmpty() == true && !m.deleted) Txt(m.media.credit, Modifier.padding(horizontal = 18.dp, vertical = 5.dp), 13f, s.muted, lines = 1)
    Item(Ic.reply, "Reply", onClick = { close(); sheet.onReply() })
    if (m.text.isNotEmpty()) Item(Ic.copy, "Copy text", onClick = { scope.launch { clip.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("Message", m.text))); close(); if (android.os.Build.VERSION.SDK_INT < 33) u.say("Copied") } })
    Item(Ic.pin, if (m.pinned) "Unpin" else "Pin", onClick = { close(); u.pin(m) })
    Item(Ic.trash, "Delete message", danger = true, onClick = { close(); u.delete(m) })
}

@Composable
private fun Pins(chat: String) {
    val u = ui; val x = snap
    val list by remember(chat) { u.graph.repo.db.messages().pinned(chat) }.collectAsState(emptyList())
    Title("Pinned messages")
    if (list.isEmpty()) Empty("", "Hold a message to pin it.")
    LazyColumn(Modifier.heightIn(max = 520.dp)) { items(list, { it.id }) { m -> Row(Modifier.fillMaxWidth().clickable { u.open(chat, m.id) }.padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) { Avatar(x.wearer(m.sender), 36.dp, deco = false, ring = skin.card); Column(Modifier.weight(1f)) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Txt(x.name(m.sender), size = 15.5f, color = skin.bright, weight = FontWeight.SemiBold, lines = 1); Txt(Clock.stamp(m.ts, x.now), size = 12f, color = skin.muted) }; Txt(previewOf(m), color = skin.text, lines = 3) }; IconBtn(Ic.x, "Unpin", size = 17.dp, tint = skin.muted, box = 38.dp) { u.pin(m) } } } }
}

@Composable
private fun ColumnScope.GroupEdit(id: String, close: () -> Unit) {
    val u = ui; val x = snap; val g = x.groups[id]; val repo = u.graph.repo
    var name by remember { mutableStateOf(g?.name ?: "") }
    var ids by remember { mutableStateOf(g?.members ?: emptyList()) }
    fun save() {
        if (ids.size < if (g == null) 2 else 1) { u.say(if (g == null) "Pick at least two friends" else "A group needs someone in it"); return }
        val n = name.trim().ifEmpty { ids.take(3).joinToString(", ") { x.name(it) }.take(32) }
        close()
        if (g == null) { u.model.run { val made = u.graph.social.newGroup(n, ids, ""); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { u.open(made.id) } }; return }
        u.model.run {
            suspend fun note(t: String) = repo.addMessage(Message(newId(), g.id, SYS, t, System.currentTimeMillis()))
            repo.editGroup(g.id) { it.copy(name = n, members = ids) }; repo.link(ids)
            if (n != g.name) note("You renamed the group to $n.")
            for (i in ids - g.members.toSet()) note("You added ${x.name(i)}.")
            for (i in g.members - ids.toSet()) note("You removed ${x.name(i)}.")
        }
    }
    Title(if (g == null) "New group" else "Edit group")
    Field(name, { name = it }, Modifier.padding(horizontal = 18.dp, vertical = 5.dp), "Group name", "Give it a name", max = 32)
    LazyColumn(Modifier.weight(1f, false).padding(vertical = 8.dp)) { items(x.friends, { it.id }) { f -> val on = f.id in ids; Row(Modifier.fillMaxWidth().clickable { ids = if (on) ids - f.id else ids + f.id }.padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Avatar(f, 38.dp, deco = false, ring = skin.card); Column(Modifier.weight(1f)) { Txt(f.shown, size = 16f, color = skin.bright, lines = 1); Txt(f.username, size = 13f, color = skin.muted, lines = 1) }; Box(Modifier.size(24.dp).background(if (on) skin.accent else skin.hover, CircleShape), Alignment.Center) { if (on) Icon(Ic.check, "Picked", Modifier.size(16.dp), skin.onAccent) } } } }
    Btn(if (g == null) "Create group" else "Save group", Modifier.fillMaxWidth().padding(horizontal = 18.dp)) { save() }
}

@Composable
private fun GroupInfo(id: String, close: () -> Unit) {
    val u = ui; val x = snap; val g = x.groups[id] ?: return
    Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) { ChatAvatar(g, 76.dp, ring = skin.card); Txt(g.name, size = 22f, color = skin.bright, weight = FontWeight.Bold, align = TextAlign.Center) }
    for (f in x.members(g)) Row(Modifier.fillMaxWidth().clickable { u.profile(f.id) }.padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Avatar(f, 38.dp, status = x.presence(f).status, deco = false, ring = skin.card); Column { Name(f); Txt(x.line(f), size = 13f, color = skin.muted, lines = 1) } }
    Line(Modifier.padding(vertical = 8.dp))
    if (timersIn(skin.id)) Item(Ic.clock, "Disappearing messages", timerName(g.timer), onClick = { u.show(Sheet.Timer(id)) })
    Item(Ic.edit, "Edit name and members", onClick = { u.show(Sheet.GroupEdit(id)) }); Item(Ic.pin, "Pinned messages", onClick = { u.show(Sheet.Pins(id)) }); Item(if (g.muted) Ic.bell else Ic.mute, if (g.muted) "Unmute" else "Mute", onClick = { close(); u.toggleMute(g) }); Item(Ic.trash, "Leave group", danger = true, onClick = { u.leave(g) })
}

@Composable
private fun EditMe(close: () -> Unit) {
    val u = ui; val me = snap.me; val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(me.name) }; var user by remember { mutableStateOf(me.username) }; var pro by remember { mutableStateOf(me.pronouns) }; var bio by remember { mutableStateOf(me.bio) }; var pic by remember { mutableStateOf(me.avatar) }; var banner by remember { mutableStateOf(me.bannerUrl) }
    val pickPic = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) scope.launch { runCatching { u.graph.files.import(uri, 512, true).url }.onSuccess { pic = it }.onFailure { u.say("This phone can't open that picture") } } }
    val pickBanner = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) scope.launch { runCatching { u.graph.files.import(uri, 1280, false).url }.onSuccess { banner = it }.onFailure { u.say("This phone can't open that picture") } } }
    val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    val now = me.copy(name = name, avatar = pic, bannerUrl = banner)
    val x = snap; val taken = x.accounts.any { it.id != x.device.session && it.username == user }
    Title("Edit profile")
    Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(150.dp)) { BannerOf(now, Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Change banner") { pickBanner.launch(images) }); Box(Modifier.align(Alignment.BottomStart).padding(start = 14.dp).clip(CircleShape).background(skin.card).clickable(onClickLabel = "Change picture") { pickPic.launch(images) }.padding(4.dp)) { Avatar(now, 74.dp, deco = false, ring = skin.card) } }
    Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) { Chip("Picture", icon = Ic.img) { pickPic.launch(images) }; Chip("Banner", icon = Ic.img) { pickBanner.launch(images) }; if (pic.isNotEmpty()) Chip("Remove picture") { pic = "" } }
    if (banner.isNotEmpty()) Row(Modifier.padding(horizontal = 18.dp)) { Chip("Remove banner") { banner = "" } }
    Column(Modifier.padding(18.dp), Arrangement.spacedBy(15.dp)) {
        Field(name, { name = it }, label = "Display name", hint = "What friends call you", max = 32)
        Field(user, { user = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' } }, label = "Username", note = if (taken) "Another account on this phone has that name" else "", noteColor = Danger, bad = taken, plain = true, max = 32)
        Field(pro, { pro = it }, label = "Pronouns", hint = "Optional", plain = true, max = 24)
        Field(bio, { bio = it }, label = "About me", hint = "Friends can read this", max = 190, lines = 3)
        Btn("Save", Modifier.fillMaxWidth(), enabled = name.isNotBlank() && user.isNotBlank() && !taken) { close(); u.model.run { u.graph.repo.editMe { it.copy(name = name.trim(), username = user, pronouns = pro.trim(), bio = bio.trim(), avatar = pic, bannerUrl = banner) } } }
    }
}

@Composable
private fun Nick(id: String, close: () -> Unit) {
    val u = ui; val f = snap.people[id] ?: return
    var v by remember { mutableStateOf(f.nick) }
    val save = { close(); u.model.run { u.graph.repo.editPerson(id) { it.copy(nick = v.trim()) } } }
    Title("Nickname for ${f.name}")
    Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp), Arrangement.spacedBy(15.dp)) { Field(v, { v = it }, label = "Nickname", hint = f.name, note = "Only you see it.", max = 32, onDone = save); Btn("Save", Modifier.fillMaxWidth(), onClick = save) }
}

@Composable
private fun LinkSheet(sheet: Sheet.Link, close: () -> Unit) {
    var v by remember { mutableStateOf("") }; var bad by remember { mutableStateOf(false) }
    val go = { if (okImage(v.trim())) { close(); sheet.onDone(v.trim()) } else bad = true }
    Title(sheet.title)
    Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp), Arrangement.spacedBy(15.dp)) { Field(v, { v = it; bad = false }, label = "Image link", hint = "https://", note = if (bad) "Use a link that starts with https://" else "", noteColor = Danger, plain = true, max = 2000, onDone = go); Btn("Add", Modifier.fillMaxWidth(), enabled = v.isNotBlank(), onClick = go) }
}

@Composable
private fun PictureView(url: String, close: () -> Unit) {
    BackHandler(onBack = close)
    var zoom by remember { mutableFloatStateOf(1f) }; var at by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .94f)).pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (zoom > 1f) { zoom = 1f; at = Offset.Zero } else zoom = 2.5f }, onTap = { if (zoom == 1f) close() }) }.pointerInput(Unit) { detectTransformGestures { _, pan, z, _ -> zoom = (zoom * z).coerceIn(1f, 5f); at = if (zoom == 1f) Offset.Zero else Offset((at.x + pan.x).coerceIn(-size.width * (zoom - 1) / 2, size.width * (zoom - 1) / 2), (at.y + pan.y).coerceIn(-size.height * (zoom - 1) / 2, size.height * (zoom - 1) / 2)) } }) {
        AsyncImage(picture(url), "Picture", Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = at.x; translationY = at.y }, contentScale = ContentScale.Fit)
        IconBtn(Ic.x, "Close", Modifier.statusBarsPadding().padding(6.dp).background(Color.Black.copy(alpha = .5f), CircleShape), Color.White, onClick = close)
    }
}

@Composable
private fun WhatsNew(close: () -> Unit) {
    val s = skin
    AlertDialog(close, { Btn("Got it", Modifier.fillMaxWidth(), onClick = close) }, OWN_WIDTH, properties = STEADY, title = { Txt("What's new in ${CHANGELOG.first().first}", size = 22f, color = s.bright, weight = FontWeight.ExtraBold) }, containerColor = s.sheet, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            for ((n, entry) in CHANGELOG.withIndex()) { if (n > 0) Txt(entry.first, Modifier.padding(top = 12.dp), 17f, s.bright, FontWeight.Bold); for (t in entry.second) Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) { Box(Modifier.padding(top = 8.dp).size(5.dp).background(s.link, CircleShape)); Txt("$t.", size = 15f) } }
        }
    })
}
