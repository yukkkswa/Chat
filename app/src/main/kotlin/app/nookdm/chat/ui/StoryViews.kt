package app.nookdm.chat.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.Reply
import app.nookdm.chat.data.Story
import app.nookdm.chat.engine.like
import app.nookdm.chat.engine.storyLine
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

// Discord has no stories, so nothing in this file is ever on screen with that look.

private val DIM = Color(0xFF55616D)

/** The ring around somebody who has a story up: bright when there is something new. */
@Composable
fun StoryRing(id: String, size: Dp, content: @Composable (Dp) -> Unit) {
    val s = skin; val u = ui; val ring = snap.ring(id)
    if (ring == 0) { content(size); return }
    val on = if (s.id == "telegram") Brush.linearGradient(listOf(Color(0xFF4FD866), Color(0xFF2FA8F0))) else SolidColor(s.link)
    Box(Modifier.size(size).clickable(null, null, onClickLabel = "Open story") { u.story(id) }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val w = (if (ring == 1) 2.2f else 1.5f).dp.toPx(); drawCircle(if (ring == 1) on else SolidColor(DIM), (this.size.minDimension - w) / 2, style = Stroke(w)) }
        content(size - 8.dp)
    }
}

@Composable
private fun AddDot(modifier: Modifier) = Box(modifier.background(skin.deep, CircleShape).padding(2.dp).size(19.dp).background(skin.accent, CircleShape), Alignment.Center) { Icon(Ic.plus, null, Modifier.size(13.dp), Color.White) }

/** Telegram's row of faces above the chats. */
@Composable
fun StoryRow() {
    val s = skin; val u = ui; val x = snap
    val who = x.storytellers
    LazyRow(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        item("me") { Cell("My Story", { if (x.ring(ME) == 0) u.show(Sheet.NewStory) else u.story(ME) }) { StoryRing(ME, 62.dp) { MeAvatar(it, deco = false) }; if (x.ring(ME) == 0) AddDot(Modifier.align(Alignment.BottomEnd)) } }
        items(who, { it.id }) { p -> Cell(p.shown, { u.story(p.id) }) { StoryRing(p.id, 62.dp) { Avatar(p, it, deco = false, ring = s.deep) } } }
    }
}

@Composable
private fun Cell(name: String, go: () -> Unit, face: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) = Column(Modifier.width(74.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = go).padding(vertical = 5.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Box(Modifier.size(62.dp), Alignment.Center, content = face); Txt(name, size = 12f, color = skin.text, lines = 1) }

/** Signal's Stories tab. */
@Composable
fun StoriesTab() {
    val s = skin; val u = ui; val x = snap; val state = rememberLazyListState()
    LaunchedEffect(state.canScrollBackward) { u.lifted = state.canScrollBackward }
    val mine = x.storiesOf(ME); val (new, old) = x.storytellers.partition { x.ring(it.id) == 1 }
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = endSpace) {
        item("me") {
            Row(Modifier.fillMaxWidth().clickable { if (mine.isEmpty()) u.show(Sheet.NewStory) else u.story(ME) }.padding(start = 23.dp, end = 19.dp).heightIn(min = 88.dp), Arrangement.spacedBy(17.dp), Alignment.CenterVertically) {
                Box { StoryRing(ME, 52.dp) { MeAvatar(it, deco = false) }; if (mine.isEmpty()) AddDot(Modifier.align(Alignment.BottomEnd)) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt("My story", size = 16.5f, color = s.bright); Txt(if (mine.isEmpty()) "Tap to add" else "${count(mine.flatMap { it.views }.distinct().size, "view")} • ${Clock.ago(mine.last().ts, x.now)}", size = 14.5f, color = s.muted) }
                mine.lastOrNull()?.let { Thumb(it) }
            }
        }
        for ((label, list) in listOf("Recent updates" to new, "Viewed" to old)) if (list.isNotEmpty()) {
            item(label) { Txt(label, Modifier.padding(start = 23.dp, top = 12.dp, bottom = 6.dp), 14.5f, s.bright, FontWeight.Medium) }
            items(list, { it.id }) { p ->
                val last = x.storiesOf(p.id).last()
                Row(Modifier.fillMaxWidth().clickable { u.story(p.id) }.padding(start = 23.dp, end = 19.dp).heightIn(min = 88.dp), Arrangement.spacedBy(17.dp), Alignment.CenterVertically) {
                    StoryRing(p.id, 52.dp) { Avatar(p, it, deco = false, ring = s.deep) }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(p.shown, size = 16.5f, color = s.bright, lines = 1); Txt(Clock.ago(last.ts, x.now), size = 14.5f, color = s.muted) }
                    Thumb(last)
                }
            }
        }
        if (x.storytellers.isEmpty()) item("none") { Empty("No recent updates", "When friends post a story, it shows up here for a day.") }
    }
}

@Composable private fun Thumb(s: Story) = StoryFace(s, Modifier.size(46.dp, 70.dp).clip(RoundedCornerShape(10.dp)), true)

private fun paper(n: Int) = hue(n).let { Brush.linearGradient(listOf(lerp(it, Color.Black, .1f), lerp(it, Color(0xFF101018), .58f))) }

/** What a story looks like, on the whole screen or as a thumbnail. */
@Composable
private fun StoryFace(s: Story, modifier: Modifier, small: Boolean = false) = Box(modifier.background(paper(s.hue)), Alignment.Center) {
    var failed by remember(s.url) { mutableStateOf(false) }
    when {
        s.kind == Story.PHOTO && !failed -> {
            AsyncImage(picture(s.url), if (small) null else s.text.ifEmpty { "Photo" }, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { failed = true })
            if (!small && s.text.isNotEmpty()) Txt(s.text, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .75f)))).padding(start = 22.dp, end = 22.dp, top = 50.dp, bottom = 34.dp), 18f, Color.White, align = TextAlign.Center)
        }
        s.kind == Story.SONG -> if (small) Cover(s.text, Modifier.fillMaxSize()) else Column(Modifier.width(230.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = .4f)).padding(16.dp), Arrangement.spacedBy(3.dp)) {
            Cover(s.text, Modifier.fillMaxWidth().height(198.dp).clip(RoundedCornerShape(12.dp))); Spacer(Modifier.height(8.dp)); Txt(s.text, size = 18f, color = Color.White, weight = FontWeight.Bold, lines = 2); Txt(s.by, size = 15f, color = Color.White.copy(alpha = .75f), lines = 1)
        }
        else -> Txt(s.text.ifEmpty { "Photo" }, Modifier.padding(if (small) 4.dp else 34.dp), if (small) 7.5f else if (s.text.length < 60) 30f else 21f, Color.White, FontWeight.SemiBold, if (small) 5 else Int.MAX_VALUE, TextAlign.Center)
    }
}

/** Stories on the whole screen. Tap the sides to move, hold to pause, pull down to leave. */
@Composable
fun StoryViewer(first: String, only: String, close: () -> Unit) {
    val s = skin; val u = ui; val x = snap; val focus = LocalFocusManager.current; val telegram = s.id == "telegram"
    // The order stays as it was when this opened, though watching moves people around in the lists.
    val order = remember { if (first == ME || only.isNotEmpty()) listOf(first) else x.storytellers.map { it.id }.let { l -> l.filter { x.ring(it) == x.ring(first) }.let { same -> if (first in same) same.drop(same.indexOf(first)) else listOf(first) } } }
    var person by remember { mutableIntStateOf(0) }
    val who = order[person]; val list = x.storiesOf(who)
    var at by remember(who) { mutableIntStateOf(list.indexOfFirst { if (only.isNotEmpty()) it.id == only else !it.seen }.coerceAtLeast(0)) }
    val story = list.getOrNull(at.coerceAtMost(list.lastIndex))
    var held by remember { mutableStateOf(false) }; var typing by remember { mutableStateOf(false) }; var viewers by remember { mutableStateOf(false) }
    var text by remember(who) { mutableStateOf("") }
    var again by remember { mutableIntStateOf(0) }; val run = remember(story?.id, again) { Animatable(0f) }
    fun next() { if (at < list.lastIndex) at++ else if (person < order.lastIndex) person++ else close() }
    fun prev() { if (at > 0) at-- else if (person > 0) person-- else again++ }
    BackHandler(onBack = { if (typing) focus.clearFocus() else if (viewers) viewers = false else close() })
    if (story == null) { LaunchedEffect(Unit) { close() }; return }
    LaunchedEffect(story.id) { if (!story.seen) u.model.run { u.graph.repo.editStory(story.id) { it.copy(seen = true) } } }
    // Sheets on top, for example the question before deleting, stop the clock too.
    val busy = held || typing || viewers || u.sheets.lastOrNull() !is Sheet.StoryView
    LaunchedEffect(run, busy) { if (!busy) { run.animateTo(1f, tween(((1 - run.value) * 5500).toInt(), easing = LinearEasing)); next() } }
    fun answer(t: String) { u.graph.engine.send(who, t, reply = Reply(Story.REF + story.id, who, storyLine(story))) }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(if (telegram) 10.dp else 18.dp))) {
            StoryFace(story, Modifier.fillMaxSize())
            Row(Modifier.fillMaxSize()
                .pointerInput(story.id) { detectTapGestures(onPress = { val t = System.currentTimeMillis(); held = true; val up = tryAwaitRelease(); held = false; if (up && System.currentTimeMillis() - t < 260) { if (typing) focus.clearFocus() else if (it.x < size.width * .3f) prev() else next() } }) }
                .pointerInput(Unit) { var sum = 0f; detectVerticalDragGestures(onDragStart = { sum = 0f; held = true }, onDragEnd = { held = false; if (sum > 140) close() }, onDragCancel = { held = false }) { _, d -> sum += d } }
                .semantics { contentDescription = "Story"; onClick("Next") { next(); true } }) {}
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .5f), Color.Transparent))).padding(start = 10.dp, end = 4.dp, top = 9.dp, bottom = 26.dp), Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth().padding(end = 6.dp), Arrangement.spacedBy(3.dp)) { for (i in list.indices) Box(Modifier.weight(1f).height(2.5.dp).clip(CircleShape).background(Color.White.copy(alpha = .35f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(if (i < at) 1f else if (i == at) run.value else 0f).background(Color.White)) } }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.weight(1f).clickable(enabled = who != ME, onClickLabel = "Profile") { close(); u.profile(who) }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Avatar(x.wearer(who), 36.dp, deco = false)
                        Column { Txt(if (who == ME) (if (telegram) "Your story" else "My story") else x.name(who), size = 15f, color = Color.White, weight = FontWeight.SemiBold, lines = 1); Txt(Clock.ago(story.ts, x.now) + if (story.credit.isEmpty()) "" else " • ${story.credit}", size = 12f, color = Color.White.copy(alpha = .75f), lines = 1) }
                    }
                    if (who == ME) IconBtn(Ic.plus, "Add to your story", tint = Color.White, size = 21.dp) { close(); u.show(Sheet.NewStory) }
                    if (who == ME) IconBtn(Ic.trash, "Delete story", tint = Color.White, size = 20.dp) { u.show(Sheet.Ask("Delete this story?", "Friends who haven't seen it yet won't see it any more.", "Delete", true) { u.model.run { u.graph.repo.deleteStory(story.id) } }) }
                    IconBtn(Ic.x, "Close", tint = Color.White, onClick = close)
                }
            }
        }
        if (who == ME) Bottom(story, telegram, { viewers = it }, viewers)
        else Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            val send = { if (text.isNotBlank()) { answer(text.trim()); text = ""; focus.clearFocus(); u.tick(); u.say("Sent to ${x.name(who)}") } }
            BasicTextField(text, { text = it.take(1000) }, Modifier.weight(1f).onFocusChanged { typing = it.isFocused }.semantics { contentDescription = "Reply" }, textStyle = TextStyle(Color.White, 16.sp, fontFamily = s.font), cursorBrush = SolidColor(s.link), maxLines = 4, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() })) { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).then(if (telegram) Modifier.background(Color(0xFF1B1D20), CircleShape) else Modifier.border(1.5.dp, Color.White.copy(alpha = .35f), CircleShape)).padding(horizontal = 17.dp, vertical = 10.dp), Alignment.CenterStart) { if (text.isEmpty()) Txt(if (telegram) "Reply privately..." else "Reply to ${x.name(who)}", size = 16f, color = Color.White.copy(alpha = .6f), lines = 1); inner() }
            }
            if (text.isNotBlank()) Box(Modifier.size(44.dp).clip(CircleShape).background(s.accent).clickable(onClickLabel = "Send", onClick = send), Alignment.Center) { Icon(s.send, "Send", Modifier.size(22.dp), Color.White) }
            else {
                val on = story.likes.any { ME in it.by }
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = if (on) "Unlike" else "Like") {
                    u.model.run { u.graph.repo.editStory(story.id) { it.like(ME, "❤️") } }; u.buzz(12)
                    // Signal sends a reaction to the chat. Telegram only leaves it on the story.
                    if (!telegram && !on) { answer("❤️"); u.say("Reacted to ${x.name(who)}'s story") }
                }, Alignment.Center) { if (on) Twemoji("❤️", 25.dp) else Icon(Ic.heart, "Like", Modifier.size(26.dp), Color.White) }
            }
        }
    }
}

/** Under your own story: who has seen it. */
@Composable
private fun Bottom(story: Story, telegram: Boolean, open: (Boolean) -> Unit, on: Boolean) {
    val x = snap; val seen = story.views.mapNotNull { x.friend(it) }; val likes = story.likes.sumOf { it.by.size }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(enabled = seen.isNotEmpty(), onClickLabel = "Who saw it") { open(!on) }.padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 32.dp), Arrangement.spacedBy(10.dp, if (telegram) Alignment.Start else Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (seen.isNotEmpty() && telegram) Stack(seen, 26) else Icon(Ic.eye, null, Modifier.size(20.dp), Color.White.copy(alpha = .8f))
            Txt(if (seen.isEmpty()) "No views yet" else count(seen.size, "view"), size = 15f, color = Color.White)
            if (likes > 0 && telegram) { Twemoji("❤️", 16.dp); Txt("$likes", size = 15f, color = Color.White) }
        }
        if (on) LazyColumn(Modifier.heightIn(max = 330.dp).fillMaxWidth().background(skin.sheet, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).padding(vertical = 8.dp)) {
            items(seen, { it.id }) { p -> Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Avatar(p, 38.dp, deco = false, ring = skin.sheet); Txt(p.shown, Modifier.weight(1f), 16f, skin.bright, lines = 1); story.likes.find { p.id in it.by }?.let { Twemoji(it.emoji, 21.dp) } } }
        }
    }
}

/** Making a story: words on a color, or a photo with a caption. */
@Composable
fun NewStory(close: () -> Unit) {
    val s = skin; val u = ui; val scope = rememberCoroutineScope(); val telegram = s.id == "telegram"
    var text by remember { mutableStateOf("") }; var hue by remember { mutableIntStateOf(0) }; var url by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) scope.launch { runCatching { u.graph.files.import(uri, 1440, false).url }.onSuccess { url = it }.onFailure { u.say("This phone can't open that picture") } } }
    val ready = text.isNotBlank() || url.isNotEmpty()
    BackHandler(onBack = close)
    @Composable fun Words(modifier: Modifier, size: Int, hint: String, max: Int) = BasicTextField(text, { text = it.take(max) }, modifier.semantics { contentDescription = "Story text" }, textStyle = TextStyle(Color.White, size.sp, fontWeight = FontWeight.SemiBold, fontFamily = s.font, textAlign = TextAlign.Center, lineHeight = (size * 1.3f).sp), cursorBrush = SolidColor(Color.White), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences)) { inner -> Box(contentAlignment = Alignment.Center) { if (text.isEmpty()) Txt(hint, Modifier.fillMaxWidth(), size.toFloat(), Color.White.copy(alpha = .6f), FontWeight.SemiBold, align = TextAlign.Center); inner() } }
    Column(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }.statusBarsPadding().navigationBarsPadding().imePadding()) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(if (telegram) 10.dp else 18.dp)).background(paper(hue)), Alignment.Center) {
            if (url.isNotEmpty()) { AsyncImage(picture(url), "Your photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop); Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .5f)).padding(18.dp)) { Words(Modifier.fillMaxWidth(), 18, if (telegram) "Add a caption..." else "Add a message", 200) } }
            else Words(Modifier.fillMaxWidth().padding(34.dp), if (text.length < 60) 30 else 21, if (telegram) "Type something" else "Tap to add text", 200)
            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(6.dp)) { IconBtn(Ic.x, "Close", tint = Color.White, onClick = close); Spacer(Modifier.weight(1f)); if (url.isNotEmpty()) IconBtn(Ic.trash, "Remove photo", tint = Color.White) { url = "" } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (url.isEmpty()) Box(Modifier.size(42.dp).clip(CircleShape).background(paper(hue + 1)).border(2.dp, Color.White, CircleShape).clickable(onClickLabel = "Change color") { hue = (hue + 1) % 6; u.tick() }.semantics { contentDescription = "Change color" })
            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF24262B)), Alignment.Center) { IconBtn(Ic.img, "Photo", tint = Color.White, size = 21.dp, box = 42.dp) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
            Txt("Your friends see it for a day", Modifier.weight(1f), 13f, Color.White.copy(alpha = .65f))
            Btn(if (telegram) "Post" else "Share", small = true, enabled = ready) { close(); u.model.run { u.graph.stories.postMine(text, url, hue) }; u.say("Your story is up") }
        }
    }
}
