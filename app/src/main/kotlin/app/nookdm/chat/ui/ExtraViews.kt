package app.nookdm.chat.ui

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nookdm.chat.audio.Playback
import app.nookdm.chat.data.Chat
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Message
import app.nookdm.chat.engine.PRESENTS
import app.nookdm.chat.engine.Present
import app.nookdm.chat.engine.TIMERS
import app.nookdm.chat.engine.hash
import app.nookdm.chat.engine.outcome
import app.nookdm.chat.engine.presentOf
import app.nookdm.chat.engine.reels
import app.nookdm.chat.engine.sides
import app.nookdm.chat.engine.timerName
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// ============================================================ emoji that fly over everything
/** An emoji on its way across the screen. With a place in [at] it bursts from there, without one it fills the screen. */
class Flight(val emoji: String, val at: Offset?)

/** Lies over the whole app and lets every touch through. */
@Composable
fun EffectHost() { val u = ui; for (f in u.flights.toList()) key(f) { if (f.at != null) Burst(f, f.at) else Rain(f) } }

/** Discord: a super reaction throws its emoji out in all directions. */
@Composable
private fun Burst(f: Flight, at: Offset) {
    val u = ui; val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(1100, easing = LinearEasing)); u.flights -= f }
    Box(Modifier.fillMaxSize()) {
        for (i in 0 until 16) {
            val turn = (i / 16f + hash("${f.emoji}$i").toFloat() * .05f) * 2 * PI.toFloat(); val far = 70 + hash("$i${f.emoji}f").toFloat() * 110; val big = 16 + (hash("$i${f.emoji}s") * 16).toInt()
            Twemoji(f.emoji, Modifier.size(big.dp).graphicsLayer {
                val v = t.value; val out = 1 - (1 - v) * (1 - v) * (1 - v); val d = density
                translationX = at.x - size.width / 2 + cos(turn) * far * d * out; translationY = at.y - size.height / 2 + sin(turn) * far * d * out + 90 * d * v * v
                alpha = min(1f, (1 - v) * 2.4f); rotationZ = (i % 5 - 2) * 40 * v; scaleX = .5f + out * .6f; scaleY = scaleX
            })
        }
        Twemoji(f.emoji, Modifier.size(64.dp).graphicsLayer { val v = t.value; translationX = at.x - size.width / 2; translationY = at.y - size.height / 2 - 30 * density * v; alpha = (1 - v * 1.5f).coerceIn(0f, 1f); scaleX = .4f + min(1f, v * 3) * .9f; scaleY = scaleX }, true)
    }
}

/** Telegram: a message effect. One big emoji swells up and small ones fly past it. */
@Composable
private fun Rain(f: Flight) {
    val u = ui; val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(2400, easing = LinearEasing)); u.flights -= f }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        for (i in 0 until 24) {
            val x = hash("${f.emoji}x$i").toFloat(); val late = hash("${f.emoji}t$i").toFloat() * .38f; val big = 20 + (hash("${f.emoji}s$i") * 26).toInt()
            Twemoji(f.emoji, Modifier.size(big.dp).graphicsLayer {
                val v = ((t.value - late) / .62f).coerceIn(0f, 1f)
                translationX = x * (w - size.width) + sin(v * 5 + i) * 18 * density; translationY = h - v * (h + size.height * 2) + size.height
                alpha = if (v <= 0f || v >= 1f) 0f else min(1f, (1 - v) * 3); rotationZ = sin(v * 4 + i) * 24
            })
        }
        Twemoji(f.emoji, Modifier.align(Alignment.Center).size(190.dp).graphicsLayer {
            val v = t.value; val k = if (v < .16f) v / .16f * 1.14f else if (v < .24f) 1.14f - (v - .16f) / .08f * .14f else 1f
            scaleX = k; scaleY = k; alpha = ((1 - v) * 4).coerceIn(0f, 1f); rotationZ = sin(v * 22) * 7 * (1 - v)
        }, true)
    }
}

// ============================================================ dice and the other games
private val WHEELS = listOf("BAR", "🍇", "🍋", "7")

/** A throw. It rolls once when it is new and lies still from then on. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Dice(m: Message, med: Media) {
    val u = ui; val motion = LocalMotion.current; val e = med.title; val n = med.w
    val t = remember(m.id) { Animatable(if (motion && System.currentTimeMillis() - m.ts < 4000 && u.first("dice${m.id}")) 0f else 1f) }
    LaunchedEffect(m.id) { if (t.value < 1f) { t.animateTo(1f, tween(if (e == "🎰") 2600 else 1900, easing = FastOutSlowInEasing)); if (n == sides(e) && motion) u.fly("🎉") } }
    Box(Modifier.size(132.dp).combinedClickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onLongClick = { u.show(Sheet.MessageMenu(m) {}) }) { u.say("Send $e to try your luck") }.semantics { contentDescription = "$e ${outcome(e, n)}" }, Alignment.Center) {
        when (e) {
            "🎰" -> Slots(n) { t.value }
            "🎲" -> Canvas(Modifier.size(104.dp).graphicsLayer { val v = t.value; rotationZ = (1 - v) * 620; translationY = -kotlin.math.abs(sin(v * 9)) * (1 - v) * 40 * density }) { die(if (t.value > .82f) n else (t.value * 23).toInt() % 6 + 1) }
            else -> {
                Canvas(Modifier.fillMaxSize()) { when (e) { "🎯" -> board(n, t.value); "🏀" -> hoop(); "⚽" -> goal(); else -> pins(n, t.value) } }
                if (e != "🎯") Ball(e, n) { t.value }
            }
        }
    }
}

private fun DrawScope.die(n: Int) {
    val s = size.width; val r = CornerRadius(s * .2f)
    drawRoundRect(Color(0xFFC9CDD6), Offset(0f, s * .05f), Size(s, s * .95f), r); drawRoundRect(Color(0xFFF7F8FB), size = Size(s, s * .95f), cornerRadius = r)
    val a = .25f; val b = .475f; val c = .7f
    val dots = buildList { if (n % 2 == 1) add(b to b); if (n > 1) { add(a to a); add(c to c) }; if (n > 3) { add(c to a); add(a to c) }; if (n == 6) { add(a to b); add(c to b) } }
    for ((x, y) in dots) drawCircle(if (n == 1) Color(0xFFE0393E) else Color(0xFF23262D), s * if (n == 1) .13f else .083f, Offset(x * s + s * .025f, y * s))
}

private fun DrawScope.board(n: Int, t: Float) {
    val mid = Offset(size.width * .47f, size.height * .52f); val r = size.width * .44f
    for ((i, c) in listOf(0xFFD8343B, 0xFFF6F1E8, 0xFFD8343B, 0xFFF6F1E8, 0xFFD8343B).withIndex()) drawCircle(Color(c), r * (1 - i * .2f), mid)
    // The bullseye is 6 and every ring further out one less. A 1 lands next to the board.
    val away = r * floatArrayOf(1.12f, .9f, .7f, .5f, .3f, 0f)[(n - 1).coerceIn(0, 5)]; val turn = -.7f
    val hit = mid + Offset(cos(turn) * away, sin(turn) * away); val from = Offset(size.width * 1.25f, size.height * 1.2f)
    val v = ((t - .25f) / .5f).coerceIn(0f, 1f); if (v <= 0f) return
    val tip = from + (hit - from) * v; val shake = if (t in .75f..1f) sin(t * 90) * (1 - t) * 14 else 0f
    rotate(shake, tip) {
        val l = size.width * .32f; val back = tip + Offset(l * .74f, l * .67f)
        drawLine(Color(0xFFB9BEC8), tip, tip + (back - tip) * .4f, 3.5.dp.toPx(), StrokeCap.Round); drawLine(Color(0xFF2E6BD6), tip + (back - tip) * .35f, back, 6.dp.toPx(), StrokeCap.Round)
        drawLine(Color(0xFF8EB6FF), back - Offset(l * .16f, -l * .02f), back + Offset(l * .1f, l * .02f), 5.dp.toPx(), StrokeCap.Round); drawLine(Color(0xFF8EB6FF), back - Offset(-l * .02f, l * .16f), back + Offset(l * .02f, l * .1f), 5.dp.toPx(), StrokeCap.Round)
    }
}

private fun DrawScope.hoop() {
    val w = size.width; val h = size.height
    drawRoundRect(Color(0xFFF2F4F8), Offset(w * .14f, h * .08f), Size(w * .72f, h * .5f), CornerRadius(w * .05f)); drawRoundRect(Color(0xFFD9482B), Offset(w * .36f, h * .26f), Size(w * .28f, h * .2f), CornerRadius(w * .02f), Stroke(3.dp.toPx()))
    drawLine(Color(0xFFE8562F), Offset(w * .32f, h * .5f), Offset(w * .68f, h * .5f), 5.dp.toPx(), StrokeCap.Round)
    for (i in 0..4) { val x = w * (.34f + i * .08f); drawLine(Color.White.copy(alpha = .75f), Offset(x, h * .52f), Offset(w * (.4f + i * .05f), h * .74f), 1.6.dp.toPx()) }
    drawLine(Color.White.copy(alpha = .75f), Offset(w * .36f, h * .62f), Offset(w * .64f, h * .62f), 1.6.dp.toPx())
}

private fun DrawScope.goal() {
    val w = size.width; val h = size.height; val net = Color.White.copy(alpha = .3f)
    for (i in 1..8) drawLine(net, Offset(w * (.08f + i * .093f), h * .2f), Offset(w * (.08f + i * .093f), h * .72f), 1.2.dp.toPx()); for (i in 1..5) drawLine(net, Offset(w * .08f, h * (.2f + i * .09f)), Offset(w * .92f, h * (.2f + i * .09f)), 1.2.dp.toPx())
    for ((a, b) in listOf(Offset(w * .08f, h * .74f) to Offset(w * .08f, h * .2f), Offset(w * .08f, h * .2f) to Offset(w * .92f, h * .2f), Offset(w * .92f, h * .2f) to Offset(w * .92f, h * .74f))) drawLine(Color(0xFFF7F8FB), a, b, 5.dp.toPx(), StrokeCap.Round)
}

private fun DrawScope.pins(n: Int, t: Float) {
    val w = size.width; val h = size.height; val down = when (n) { 1 -> 0; 2 -> 1; 6 -> 6; else -> n }; val fall = ((t - .55f) / .3f).coerceIn(0f, 1f)
    // Three at the back, two in the middle and one in front.
    val at = listOf(.2f to .2f, .5f to .2f, .8f to .2f, .35f to .34f, .65f to .34f, .5f to .48f); val order = listOf(5, 4, 3, 1, 2, 0)
    for ((i, p) in at.withIndex()) {
        val gone = order.indexOf(i) < down; val f = if (gone) fall else 0f; val x = p.first * w; val y = p.second * h; val a = 1 - f * .45f
        rotate(f * (if (i % 2 == 0) -96f else 96f), Offset(x, y + h * .34f)) {
            drawOval(Color(0xFFF7F8FB).copy(alpha = a), Offset(x - w * .07f, y + h * .12f), Size(w * .14f, h * .25f)); drawOval(Color(0xFFF7F8FB).copy(alpha = a), Offset(x - w * .045f, y), Size(w * .09f, h * .16f))
            drawLine(Color(0xFFD8343B).copy(alpha = a), Offset(x - w * .03f, y + h * .135f), Offset(x + w * .03f, y + h * .135f), 2.5.dp.toPx())
        }
    }
}

/** The ball of a game, from your hand to where it ends up. */
@Composable
private fun Ball(e: String, n: Int, t: () -> Float) = Twemoji(e, Modifier.size(if (e == "🏀") 42.dp else 34.dp).graphicsLayer {
    val v = t(); val d = 132 * density; val a = (v / .6f).coerceIn(0f, 1f); val b = ((v - .6f) / .4f).coerceIn(0f, 1f)
    // Positions are parts of the picture, counted from its middle.
    val (x, y) = when (e) {
        "🏀" -> { val end = if (n > 3) 0f to .29f else if (n == 3) 0f to -.06f else (if (n == 1) -.42f else .42f) to .3f; val top = if (n >= 3) 0f to -.12f else end.first * .7f to -.08f; if (a < 1) top.first * a to .5f - .62f * a - sin(a * PI.toFloat()) * .26f else top.first + (end.first - top.first) * b to top.second + (end.second - top.second) * b * b }
        "⚽" -> { val end = when (n) { 1 -> -.5f to -.42f; 2 -> .42f to .1f; 3 -> 0f to .02f; 4 -> -.26f to -.12f; else -> .28f to -.16f }; val out = if (n == 2) b * .2f else 0f; end.first * a + out * .1f to .44f + (end.second - .44f) * a + out }
        else -> { val side = if (n == 1) .46f else 0f; side * a to .46f - (if (n == 1) .5f else .42f) * a - b * .1f }
    }
    translationX = x * d; translationY = y * d; rotationZ = v * 540; val k = if (e == "🎳" || e == "⚽") 1 - a * .3f else 1f; scaleX = k; scaleY = k; alpha = if (e == "🎳" && n != 1) 1 - b else 1f
})

@Composable
private fun Slots(n: Int, t: () -> Float) {
    val stop = reels(n)
    Box(Modifier.size(128.dp, 100.dp).background(Brush.verticalGradient(listOf(Color(0xFFE8483F), Color(0xFF9A1F2B))), RoundedCornerShape(18.dp)).border(2.dp, Color(0xFFF5C24B), RoundedCornerShape(18.dp)), Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0..2) {
                val v = t(); val done = v > .45f + i * .22f; val face = WHEELS[if (done) stop[i] else ((v * 34).toInt() + i * 2) % 4]
                Box(Modifier.size(34.dp, 58.dp).background(Color(0xFFFBF7EE), RoundedCornerShape(7.dp)).graphicsLayer { translationY = if (done) 0f else ((v * 34) % 1 - .5f) * 14 * density }, Alignment.Center) {
                    when (face) { "BAR" -> Txt("BAR", size = 13f, color = Color(0xFF23262D), weight = FontWeight.ExtraBold); "7" -> Txt("7", size = 30f, color = Color(0xFFD8343B), weight = FontWeight.ExtraBold); else -> Twemoji(face, 25.dp) }
                }
            }
        }
    }
}

// ============================================================ gifts
@Composable
fun PresentArt(p: Present, size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).background(Brush.radialGradient(listOf(Color(p.from), Color(p.to))), RoundedCornerShape(size * .24f)), Alignment.Center) { Twemoji(p.emoji, size * .6f, true) }

/** Telegram puts a gift in the middle of the chat, between the messages. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PresentCard(m: Message, med: Media, c: Chat) {
    val p = presentOf(med.title) ?: return; val x = snap; val u = ui
    val swell = remember(m.id) { Animatable(if (System.currentTimeMillis() - m.ts < 3000 && u.first("gift${m.id}")) .4f else 1f) }
    LaunchedEffect(m.id) { swell.animateTo(1f, androidx.compose.animation.core.spring(.45f, 260f)) }
    Column(Modifier.widthIn(max = 226.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF0B141D).copy(alpha = .62f)).combinedClickable(onLongClick = { u.show(Sheet.MessageMenu(m) {}) }) { if (x.settings.theme == "telegram") u.profile(if (m.mine) c.id else ME) }.padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        PresentArt(p, 104.dp, Modifier.graphicsLayer { scaleX = swell.value; scaleY = swell.value }); Spacer(Modifier.height(6.dp))
        Txt(if (m.mine) "Gift for ${c.title}" else "Gift from ${x.name(m.sender)}", size = 15f, color = Color.White, weight = FontWeight.SemiBold, align = TextAlign.Center)
        Txt(med.by.ifEmpty { p.name }, size = 14f, color = Color.White.copy(alpha = .84f), align = TextAlign.Center)
    }
}

@Composable
fun PresentSheet(id: String, close: () -> Unit) {
    val s = skin; val u = ui; val f = snap.friend(id) ?: return
    var pick by remember { mutableStateOf(PRESENTS[0]) }; var words by remember { mutableStateOf("") }
    Title("Send ${f.shown} a gift")
    Column(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp)) {
        for (row in PRESENTS.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0..3) {
                val p = row.getOrNull(i)
                if (p == null) Spacer(Modifier.weight(1f)) else {
                    val on = p == pick
                    Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(if (on) s.link.copy(alpha = .18f) else s.card).border(2.dp, if (on) s.link else Color.Transparent, RoundedCornerShape(16.dp)).clickable { pick = p; u.tick() }.semantics { contentDescription = p.name }, Alignment.Center) { Twemoji(p.emoji, 42.dp, true) }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Field(words, { words = it }, hint = "Add a message", note = "It stays on their profile. It costs nothing.", max = 120, lines = 2)
        Btn("Send ${pick.name.lowercase()}", Modifier.fillMaxWidth()) { close(); u.graph.engine.send(id, given = Media(Media.PRESENT, title = pick.id, by = words.trim())); u.open(id) }
    }
    Item(Ic.shop, "Something for their profile", "Picture frames, name plates and more from the store", onClick = { close(); u.giftFor = id; u.go(Ui.STORE) }) { Next() }
}

/** The gifts somebody got, on their Telegram profile. */
@Composable
fun PresentShelf(id: String, title: @Composable (@Composable () -> Unit) -> Unit) {
    val u = ui; val x = snap; val me = id == ME
    val list by remember(id, x.device.session) { u.graph.repo.db.messages().run { if (me) myPresents(x.device.session.orEmpty()) else presents(id) } }.collectAsStateWithLifecycle(emptyList())
    val got = list.filter { me || it.mine }.take(16)
    if (got.isNotEmpty()) title {
        for (row in got.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0..3) { val m = row.getOrNull(i); val p = m?.media?.let { presentOf(it.title) }; if (p == null) Spacer(Modifier.weight(1f)) else BoxWithConstraints(Modifier.weight(1f).clickable { u.open(m.chatId, m.id) }) { PresentArt(p, maxWidth); Box(Modifier.align(Alignment.TopStart).padding(5.dp)) { Avatar(x.wearer(m.sender), 19.dp, deco = false) } } }
        }
    }
}

// ============================================================ round video messages
/** Telegram: a clip in a circle. It moves without sound, and a tap plays it with their voice. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RoundVideo(m: Message, med: Media) {
    val s = skin; val u = ui; val voices = u.graph.voices; val motion = LocalMotion.current
    val now by remember(m.id) { voices.now.map { p -> p?.takeIf { it.id == m.id } }.distinctUntilChanged() }.collectAsState(voices.now.value?.takeIf { it.id == m.id })
    val clip by remember(m.id) { voices.clips.map { it[m.id] }.distinctUntilChanged() }.collectAsState(voices.clips.value[m.id])
    val file by produceState<File?>(null, med.url) { value = u.graph.reels.get(med.url) }
    // No clip keeps running while Nook is in the background.
    var here by remember { mutableStateOf(false) }; LifecycleResumeEffect(Unit) { here = true; onPauseOrDispose { here = false } }
    val on = now?.phase == Playback.PLAYING; val loading = now?.phase == Playback.LOADING
    val length = clip?.length ?: med.w.coerceAtLeast(1) * 1000; val at = now?.let { it.at / length.toFloat() }?.coerceIn(0f, 1f) ?: 0f
    val side by androidx.compose.animation.core.animateDpAsState(if (now == null) 200.dp else 240.dp, label = "round")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(side).semantics { contentDescription = if (on) "Pause video message" else "Play video message" }) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(s.them).combinedClickable(onLongClick = { u.show(Sheet.MessageMenu(m) {}) }) { u.graph.playVoice(m, u::say) }) {
                if (med.thumb.isNotEmpty()) AsyncImage(med.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                file?.let { f -> if (here && (motion || on)) Film(f, Modifier.fillMaxSize()) }
            }
            if (now != null) Canvas(Modifier.fillMaxSize()) { val w = 3.5.dp.toPx(); drawArc(Color.White.copy(alpha = .9f), -90f, 360 * at, false, Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w), style = Stroke(w, cap = StrokeCap.Round)) }
            if (loading) Box(Modifier.align(Alignment.Center).size(50.dp).background(Color.Black.copy(alpha = .5f), CircleShape), Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), Color.White, 2.5.dp) }
            Row(Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 4.dp).background(Color(0xFF0B141D).copy(alpha = .62f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { val sec = (if (now != null) length - (at * length).toInt() else length) / 1000; Txt("%d:%02d".format(sec / 60, sec % 60), size = 12f, color = Color.White); if (!on) Icon(Ic.mute, "No sound", Modifier.size(12.dp), Color.White) }
        }
    }
}

/** Loops a clip without sound and fills its box with it. */
@Composable
private fun Film(file: File, modifier: Modifier) = AndroidView({ context ->
    TextureView(context).apply {
        var player: MediaPlayer? = null
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
                val p = MediaPlayer(); player = p
                try {
                    p.setDataSource(file.path); p.setSurface(Surface(t)); p.setVolume(0f, 0f); p.isLooping = true
                    p.setOnVideoSizeChangedListener { _, vw, vh -> crop(vw, vh) }
                    p.setOnPreparedListener { it.start() }; p.setOnErrorListener { _, _, _ -> true }
                    p.prepareAsync()
                } catch (e: Exception) { p.release(); player = null }
            }
            override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) { player?.let { p -> runCatching { crop(p.videoWidth, p.videoHeight) } } }
            override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { player?.release(); player = null; return true }
            override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
        }
    }
}, modifier)

/** A texture stretches a video to its own shape. This undoes that and cuts off what doesn't fit. */
private fun TextureView.crop(w: Int, h: Int) {
    if (w <= 0 || h <= 0 || width == 0 || height == 0) return
    val k = max(width / w.toFloat(), height / h.toFloat())
    setTransform(android.graphics.Matrix().apply { setScale(w * k / width, h * k / height, width / 2f, height / 2f) })
}

// ============================================================ view-once photos
/** The row a view-once photo is until somebody opens it, and after. */
@Composable
fun OnceRow(m: Message, med: Media, fg: Color) {
    val u = ui; val sealed = med.once == Media.SEALED; val tone = if (sealed) fg else fg.copy(alpha = .6f)
    Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable { if (!sealed) u.say(if (m.mine) "They've seen this photo, so it's gone" else "You've already opened this photo") else if (m.mine) u.say("You can't open a view-once photo you sent") else u.show(Sheet.Once(m)) }.padding(vertical = 4.dp, horizontal = 2.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        OnceMark(sealed, tone, 24.dp); Txt(if (sealed) (if (m.mine) "Photo" else "View photo") else "Viewed", size = 16f, color = tone, weight = if (sealed) FontWeight.Medium else null)
    }
}

/** A 1 in a circle. The circle breaks open once the photo was seen. */
@Composable
fun OnceMark(sealed: Boolean, tint: Color, size: Dp) = Box(Modifier.size(size), Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) { val w = this.size.width * .08f; val inside = Size(this.size.width - 2 * w, this.size.height - 2 * w); if (sealed) drawArc(tint, 0f, 360f, false, Offset(w, w), inside, style = Stroke(w)) else for (i in 0..7) drawArc(tint, i * 45f, 26f, false, Offset(w, w), inside, style = Stroke(w, cap = StrokeCap.Round)) }
    if (sealed) Txt("1", size = size.value * .54f, color = tint, weight = FontWeight.Bold)
}

/** Shows it one time. As soon as it is on the screen the message lets go of it. */
@Composable
fun OnceView(m: Message, close: () -> Unit) {
    BackHandler(onBack = close)
    val u = ui; val x = snap; val med = m.media ?: return; val context = LocalContext.current; val source = picture(med.url)
    var seen by remember { mutableStateOf(false) }; var failed by remember { mutableStateOf(false) }
    // Nothing of it is kept, neither in memory nor on disk.
    val request = remember(med.url) { ImageRequest.Builder(context).data(source).memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build() }
    LaunchedEffect(seen) { if (seen) u.model.run { u.graph.engine.opened(m.id) } }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = {}), Alignment.Center) {
        if (failed) Txt("This photo couldn't load. You can try again later.", Modifier.padding(30.dp), color = Color.White, align = TextAlign.Center)
        else { if (!seen) CircularProgressIndicator(Modifier.size(34.dp), Color.White, 3.dp); AsyncImage(request, "View-once photo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit, onSuccess = { seen = true }, onError = { failed = true }) }
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            IconBtn(Ic.back, "Close", tint = Color.White, onClick = close); Column(Modifier.weight(1f)) { Txt(x.name(m.sender), size = 16f, color = Color.White, weight = FontWeight.SemiBold, lines = 1); if (med.credit.isNotEmpty()) Txt(med.credit, size = 12f, color = Color.White.copy(alpha = .7f), lines = 1) }; Box(Modifier.padding(end = 10.dp)) { OnceMark(true, Color.White, 26.dp) }
        }
        Txt("It's gone when you close this", Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp), 13f, Color.White.copy(alpha = .7f))
    }
}

// ============================================================ disappearing messages
/** A little clock that empties while the time runs. */
@Composable
fun TimeLeft(m: Message, tint: Color, modifier: Modifier = Modifier) {
    val now = snap.now; val left = if (m.goneAt == 0L) 1f else ((m.goneAt - now) / m.lasts.toFloat()).coerceIn(0f, 1f)
    Canvas(modifier.size(11.dp).semantics { contentDescription = "Disappears" }) { val w = 1.2.dp.toPx(); drawCircle(tint, size.width / 2 - w / 2, style = Stroke(w)); val i = 2.6.dp.toPx(); drawArc(tint, -90f, -360 * left, true, Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i)) }
}

@Composable
fun TimerSheet(id: String, close: () -> Unit) {
    val s = skin; val u = ui; val c = snap.chat(id) ?: return
    Title("Disappearing messages")
    Txt("New messages in this chat are deleted from this phone after you have sent or read them. ${if (c is app.nookdm.chat.data.Person) c.shown else "Your friends"} can still remember what you said.", Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp), 14f, s.soft)
    for (t in listOf(0L) + TIMERS) Item(null, timerName(t), onClick = { close(); u.graph.engine.setTimer(id, t) }) { Box(Modifier.size(20.dp).border(2.dp, if (t == c.timer) s.link else s.muted, CircleShape), Alignment.Center) { if (t == c.timer) Box(Modifier.size(10.dp).background(s.link, CircleShape)) } }
}
