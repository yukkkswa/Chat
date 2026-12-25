package app.nookdm.chat.ui

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.Item
import coil3.compose.AsyncImage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Seconds since this appeared. Read it only while drawing, so nothing recomposes. Stands still with effects off. */
@Composable
fun rememberClock(running: Boolean = true): State<Float> {
    val on = running && LocalMotion.current
    val t = remember { mutableFloatStateOf(1.4f) }
    if (on) LaunchedEffect(Unit) { val first = withFrameNanos { it }; val from = t.floatValue; while (true) withFrameNanos { t.floatValue = from + (it - first) / 1e9f } }
    return t
}

private val paths = HashMap<String, Path>()
private fun path(d: String): Path = paths.getOrPut(d) { PathParser().parsePathString(d).toPath() }
private fun h(hex: Long) = Color(0xFF000000 or hex)
private fun tau(x: Float) = sin(x * 2 * PI.toFloat())
private fun linear(vararg c: Long, from: Offset = Offset.Zero, to: Offset = Offset(120f, 120f)) = Brush.linearGradient(c.map { h(it) }, from, to)
private val Gold = linear(0xFFF1B0, 0xF2B632, 0xB87908)
private val Blurple = linear(0x8EA1FF, 0x5865F2, 0xC084FC)
private val Night = linear(0x3B4A9E, 0x8B7BD8)
private val Fire = linear(0x5B1A00, 0xFF8A1F, to = Offset(0f, 120f))
private val Liquid = linear(0xFF2BD6, 0x7A5CFF, 0x19E3FF)
private val mid = Offset(60f, 60f)

// ============================================================ avatar decorations
// Every decoration is drawn in a 120 by 120 box around a picture with a radius of 50.
private const val STAR = "M0,-7 C1,-1.5 1.5,-1 7,0 C1.5,1 1,1.5 0,7 C-1,1.5 -1.5,1 -7,0 C-1.5,-1 -1,-1.5 0,-7Z"
private const val PETAL = "M0,0 C-7,-5 -6,-13 0,-15 L1.5,-12.5 L3,-15 C8,-12 7,-4 0,0Z"
private const val FLAME = "M0,0 C-8,-3 -7,-12 -1,-20 C0,-14 5,-13 5,-7 C5,-3 3,-1 0,0Z"

private fun DrawScope.ring(r: Float, c: Brush, w: Float, dash: FloatArray? = null, turn: Float = 0f, alpha: Float = 1f, cap: StrokeCap = StrokeCap.Butt) =
    rotate(turn, mid) { drawCircle(c, r, mid, alpha, Stroke(w, cap = cap, pathEffect = dash?.let { PathEffect.dashPathEffect(it) })) }
private fun DrawScope.ring(r: Float, c: Color, w: Float, dash: FloatArray? = null, turn: Float = 0f, alpha: Float = 1f, cap: StrokeCap = StrokeCap.Butt) = ring(r, Brush.linearGradient(listOf(c, c)), w, dash, turn, alpha, cap)
private inline fun DrawScope.around(n: Int, crossinline f: DrawScope.(Int) -> Unit) { for (i in 0 until n) rotate(i * 360f / n, mid) { f(i) } }
private inline fun DrawScope.at(x: Float, y: Float, turn: Float = 0f, k: Float = 1f, kx: Float = k, crossinline f: DrawScope.() -> Unit) = withTransform({ translate(x, y); rotate(turn, Offset.Zero); scale(kx, k, Offset.Zero) }) { f() }
private fun DrawScope.fill(d: String, c: Color, alpha: Float = 1f) = drawPath(path(d), c, alpha)
private fun DrawScope.line(d: String, c: Color, w: Float, alpha: Float = 1f) = drawPath(path(d), c, alpha, Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))

private val waveRing = Path().apply { for (i in 0..32) { val a = i * PI.toFloat() / 16; val r = if (i % 2 == 1) 57f else 50f; if (i == 0) moveTo(60 + r * cos(a), 60 + r * sin(a)) else lineTo(60 + r * cos(a), 60 + r * sin(a)) }; close() }

private fun DrawScope.deco(id: String, t: Float) {
    fun wave(speed: Float, shift: Float = 0f) = .5f + .5f * tau(t * speed + shift)
    fun flicker(shift: Float) = when (((t + shift) % 1.1f) / 1.1f) { in 0f..<.12f -> 1f; in .12f..<.2f -> .15f; in .2f..<.44f -> 1f; in .44f..<.78f -> 0f; in .78f..<.86f -> .8f; else -> 0f }
    when (id) {
        "glow" -> { ring(53f, h(0x5865F2), 7f, alpha = .25f + .35f * wave(.4f)); ring(52f, Blurple, 3.5f) }
        "pixel" -> rotate(floor(t * 2) * 15, mid) { around(12) { i -> val s = if (i % 3 == 0) 8f else 5f; drawRect(listOf(h(0xFFD23F), h(0xFF5D8F), h(0x4DE1FF))[i % 3], Offset(57f, (if (i % 2 == 1) 5f else 8f) - 3), Size(s, s)) } }
        "stars" -> { ring(53f, h(0xC9D4FF), 1.5f, alpha = .35f); rotate(t * 9, mid) { around(8) { i -> val odd = i % 2 == 1; at(60f, 7f, k = (if (odd) .65f else 1.05f)) { fill(STAR, if (odd) Color.White else h(0xFFE9A8), .35f + .65f * wave(.5f, i * .2f)) } } } }
        "neon" -> { ring(53f, h(0x00F0FF), 3.5f, floatArrayOf(70f, 41f, 12f, 210f), t * 60, cap = StrokeCap.Round); ring(57f, h(0xFF2BD6), 3.5f, floatArrayOf(50f, 30f, 8f, 270f), -t * 48, cap = StrokeCap.Round); ring(53f, h(0x00F0FF), 1.5f, floatArrayOf(3f, 8f), t * 9, .4f) }
        "sakura" -> {
            line("M14 88 Q-2 46 34 14", h(0x7A4B3A), 3.5f)
            listOf(floatArrayOf(14f, 78f, 20f), floatArrayOf(8f, 56f, -30f), floatArrayOf(13f, 36f, 40f), floatArrayOf(30f, 17f, 10f)).forEachIndexed { j, (x, y, r) -> at(x, y, r + 4 * tau(t * .2f + j * .3f), if (j % 2 == 1) .62f else .8f) { for (i in 0..4) rotate(i * 72f, Offset.Zero) { fill(PETAL, if (j % 2 == 1) h(0xFFC4DC) else h(0xFF9EC4)) }; drawCircle(h(0xFFE08A), 2.5f, Offset.Zero) } }
            listOf(70f, 90f, 104f).forEachIndexed { i, x -> val k = ((t + i * 1.7f) % 5f) / 5f; at(x + 8 * tau(k + i * .3f), 14 + 95 * k, k * 320, .5f) { fill(PETAL, h(0xFFB7D5), min(1f, 4 * k) * min(1f, 5 * (1 - k))) } }
        }
        "ember" -> { ring(52f, Fire, 4f); for (i in 0..8) rotate(100f + i * 20, mid) { val f = wave(1.3f, i * .23f); at(60f, 9f, 6 * tau(t * .9f + i * .4f), (.7f + i % 3 * .22f) * (.8f + .35f * f)) { fill(FLAME, if (i % 2 == 1) h(0xFF7A1A) else h(0xFFB02E), .75f + .25f * f) } } }
        "glitch" -> {
            val j = floor(t * 9).toInt(); val r = Random(j); val dx = if (r.nextFloat() < .4f) r.nextFloat() * 6 - 3 else 1.2f; val dy = if (r.nextFloat() < .3f) r.nextFloat() * 4 - 2 else 0f
            translate(-dx, dy) { ring(53f, h(0xFF2E63), 3.5f) }; translate(dx, -dy) { ring(53f, h(0x08F7FE), 3.5f) }; ring(53f, Color.White, 2f, floatArrayOf(60f, 6f, 22f, 4f, 90f, 8f), j % 5 * 3f)
            if (r.nextFloat() < .6f) { drawRect(h(0x08F7FE), Offset(2f, 42f), Size(20f, 4f)); drawRect(h(0xFF2E63), Offset(98f, 74f), Size(19f, 4f)); drawRect(h(0x08F7FE), Offset(94f, 34f), Size(12f, 3f)) }
        }
        "mono" -> { ring(53f, Color.White, 1.6f); ring(57f, h(0x949BA4), 1.6f, floatArrayOf(1f, 8f), t * 9, cap = StrokeCap.Round); drawCircle(Color.White, 3.2f, Offset(60f, 7f)) }
        "cat" -> {
            val twitch = if (t % 4 > 3.7f) 9 * tau((t % 4 - 3.7f) / .3f) else 0f
            rotate(twitch, Offset(28f, 30f)) { fill("M14 40 L16 2 Q17 -1 20 1 L48 15 Q28 21 14 40Z", h(0x2F2B36)); fill("M20 28 L21 9 L36 17 Q27 21 20 28Z", h(0xFF9FC0)) }
            rotate(-twitch * .6f, Offset(92f, 30f)) { fill("M106 40 L104 2 Q103 -1 100 1 L72 15 Q92 21 106 40Z", h(0x2F2B36)); fill("M100 28 L99 9 L84 17 Q93 21 100 28Z", h(0xFF9FC0)) }
            ring(52f, h(0x2F2B36), 3.5f)
        }
        "crown" -> { ring(52f, Gold, 3.5f); translate(0f, 1.6f * tau(t * .35f)) { drawPath(path("M36 20 L31 -3 L47 8 L60 -8 L73 8 L89 -3 L84 20 Q60 12 36 20Z"), Gold); line("M36 20 L31 -3 L47 8 L60 -8 L73 8 L89 -3 L84 20 Q60 12 36 20Z", h(0x9A6400), 1.2f); drawCircle(h(0xFF4D6D), 3.2f, Offset(60f, 8f)); drawCircle(h(0x4DE1FF), 2.2f, Offset(45f, 12f)); drawCircle(h(0x4DE1FF), 2.2f, Offset(75f, 12f)) } }
        "phones" -> {
            line("M9 62 A51 51 0 0 1 111 62", h(0x3B3F4A), 8f); line("M9 62 A51 51 0 0 1 111 62", h(0x8EA0FF), 2f)
            for (x in listOf(0f, 104f)) drawRoundRect(h(0x5865F2), Offset(x, 50f), Size(16f, 32f), CornerRadius(8f))
            val k = (t % 2.6f) / 2.6f; translate(6 * tau(k), 14 - 26 * k) { fill("M98 20 v-14 l9 -3 v13 a4 3.2 0 1 1 -2 -3 v-6 l-5 1.7 v11 a4 3.2 0 1 1 -2 -2.7z", h(0xB9C3FF), min(1f, 5 * k) * min(1f, 3 * (1 - k))) }
        }
        "moon" -> { ring(52f, Night, 4f); fill("M98 4 a17 17 0 1 0 15 26 a14 14 0 1 1 -15 -26z", h(0xFFE9A8)); translate(4 * tau(t * .12f), 0f) { fill("M10 104 a9 9 0 0 1 4 -17 a12 12 0 0 1 22 -2 a9.5 9.5 0 0 1 8 19z", h(0xE8ECFF)); fill("M70 112 a7 7 0 0 1 3 -13 a9 9 0 0 1 17 -1 a7.5 7.5 0 0 1 6 14z", h(0xE8ECFF), .85f) } }
        "wave" -> { rotate(t * 9, mid) { drawPath(waveRing, h(0x4DFF9D), style = Stroke(3f, join = StrokeJoin.Round)) }; rotate(t * 60, mid) { fill("M60 0 l7 11 h-14z", Color.White); line("M60 0 l7 11 h-14z", h(0x00CC33), 1.5f) } }
        "arc" -> { ring(52f, h(0x2B6BFF), 2f, alpha = .6f); around(3) { i -> line("M60 7 l6 -5 l3 8 l8 -4 l1 9 l9 -1 l-2 8 l8 3 l-5 6", h(0xBFE3FF), 2.6f, flicker(i * .37f)); line("M34 14 l-4 -7 l-3 9 l-8 -2 l1 8 l-8 2 l4 6", h(0x58A6FF), 2f, flicker(i * .37f + .5f)) } }
        "liquid" -> { rotate(t * 50, mid) { drawPath(path("M60 5 C95 3 116 30 113 61 C116 92 90 116 60 114 C28 117 3 90 7 60 C3 28 30 6 60 5Z"), Liquid, style = Stroke(5f)) }; rotate(-t * 42, mid) { drawPath(path("M60 7 C90 8 112 33 114 60 C112 94 86 112 60 113 C32 111 9 88 6 60 C8 30 31 9 60 7Z"), Liquid, .7f, Stroke(2.5f)) } }
        "aura" -> { for (i in 0..2) { val k = ((t + i) % 3f) / 3f; ring(51f * (1 + .22f * k), h(0xB77BFF), 3f, alpha = .75f * (1 - k)) }; ring(51f, h(0xD9B8FF), 2.5f) }
        "frost" -> { ring(52f, h(0xCFEAFF), 3f, floatArrayOf(14f, 5f, 3f, 5f)); rotate(t * 9, mid) { around(6) { i -> at(60f, 7f) { for (b in 0..2) rotate(b * 60f, Offset.Zero) { line("M0-7V7M-2.5-5L0-2.8 2.5-5M-2.5 5L0 2.8 2.5 5", Color.White, 1.4f, .4f + .6f * wave(.45f, i * .17f)) } } } } }
        "prism" -> { ring(53f, Brush.sweepGradient((0..12).map { Color.hsl(it * 30f % 360, .95f, .66f) }, mid), 6f, turn = t * 50); ring(53f, Color.White, 3f, floatArrayOf(26f, 307f), -t * 70, cap = StrokeCap.Round) }
        "cosmic" -> {
            rotate(t * 9, mid) { drawOval(Night, Offset(1f, 8f), Size(118f, 104f), style = Stroke(3f)); drawOval(h(0x7DE2FF), Offset(8f, 1f), Size(104f, 118f), style = Stroke(1.3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 7f)))) }
            rotate(t * 50, mid) { drawCircle(h(0xF2B632), 6f, Offset(60f, 3f)); rotate(-20f, Offset(60f, 3f)) { drawOval(h(0xFFE9A8), Offset(49f, 0f), Size(22f, 6f), style = Stroke(1.5f)) } }
            rotate(-t * 36, mid) { drawCircle(h(0x8BD3FF), 4f, Offset(60f, 115f)); drawCircle(h(0xFF9FF3), 2.5f, Offset(8f, 50f)) }
        }
        "seraph" -> {
            ring(52f, h(0xFFE9B0), 5f, alpha = .25f + .4f * wave(.35f)); ring(51.5f, Gold, 3f)
            for (side in 0..1) scale(if (side == 1) -1f else 1f, 1f, mid) { rotate(4.5f - 4.5f * cos(t * 2.2f), Offset(14f, 70f)) { for (i in 0..3) { val d = "M14 ${84 - i * 13} C-4 ${78 - i * 15} -14 ${58 - i * 17} -12 ${38 - i * 15} C-4 ${50 - i * 14} 4 ${54 - i * 13} 16 ${68 - i * 12}Z"; fill(d, listOf(h(0xFFFFFF), h(0xFFF6DC), h(0xFFE9B0), h(0xFFD67A))[i]); line(d, h(0xD99A2B), .8f) } } }
            translate(0f, 1.5f * tau(t * .35f)) { drawOval(h(0xFFE08A), Offset(41f, -8f), Size(38f, 10f), style = Stroke(3f)) }
        }
        "eclipse" -> { rotate(t * 9, mid) { around(20) { i -> fill("M57.5 9 L60 ${if (i % 2 == 1) -6 else 1} L62.5 9Z", if (i % 3 != 0) h(0xFF5A3C) else h(0xFFC24B), .4f + .6f * wave(.6f, i * .21f)) } }; ring(52f, h(0x120608), 5f); ring(52f, h(0xFFF2D0), 3.5f, floatArrayOf(34f, 293f), t * 55, cap = StrokeCap.Round) }
    }
}

/** Draw this over a picture. The box is 1.2 times as big as the picture. */
@Composable
fun Decoration(id: String, modifier: Modifier, animate: Boolean = true) {
    val t = rememberClock(animate)
    Canvas(modifier) { scale(size.width / 120f, size.height / 120f, Offset.Zero) { deco(id, t.value) } }
}

// ============================================================ banners
private fun DrawScope.banner(id: String, t: Float) {
    val w = size.width; val hh = size.height; val all = Rect(Offset.Zero, size)
    fun lin(vararg c: Long, deg: Float = 120f) { val a = (deg - 90) * PI.toFloat() / 180; val d = abs(w * cos(a)) + abs(hh * sin(a)); val o = Offset(cos(a), sin(a)) * (d / 2); drawRect(Brush.linearGradient(c.map { h(it) }, all.center - o, all.center + o)) }
    fun blob(x: Float, y: Float, c: Long, r: Float) = drawRect(Brush.radialGradient(listOf(h(c), h(c).copy(alpha = 0f)), Offset(w * x, hh * y), max(w, hh) * r))
    fun drift(vararg c: Long) { val span = w * 2.2f; val o = (t * w * .12f) % span; drawRect(Brush.linearGradient(c.map { h(it) }, Offset(-o, 0f), Offset(span / 2 - o, hh), TileMode.Mirror)) }
    when (id) {
        "blurple" -> lin(0x5865F2, 0x8B5CF6, 0xEB459E); "dusk" -> lin(0x1B1740, 0x6B3B78, 0xF08A5D, deg = 180f); "mint" -> lin(0x0F766E, 0x34D399, 0xD9F99D, deg = 135f); "peach" -> lin(0xFF9A8B, 0xFF6A88, 0xFF99AC, deg = 135f)
        "deepsea" -> { drawRect(h(0x081A2E)); blob(.85f, .8f, 0x123F73, .6f); blob(.2f, .2f, 0x1D6FA5, .5f) }
        "mesh" -> { drawRect(h(0x6D6875)); blob(.6f, .9f, 0xCDB4DB, .5f); blob(.8f, .1f, 0xA0C4FF, .5f); blob(.15f, .2f, 0xFFB3C6, .5f) }
        "dots" -> { drawRect(h(0x1E1F3A)); val s = 22.dp.toPx(); var y = 0f; var row = 0; while (y < hh + s) { var x = if (row % 2 == 1) s / 2 else 0f; while (x < w + s) { drawCircle(if (row % 2 == 1) h(0x3C45A5) else h(0x5865F2), s * .15f, Offset(x, y)); x += s }; y += s / 2; row++ } }
        "stripes" -> { drawRect(h(0xFFD1E3)); val s = 20.dp.toPx(); clipRect { var x = -hh; while (x < w) { drawLine(h(0xFFB3D1), Offset(x, hh), Offset(x + hh, 0f), s / 1.42f); x += s * 2 } } }
        "grid" -> { lin(0x12042B, 0x41105E, deg = 180f); val move = (t * 8.dp.toPx()) % 20.dp.toPx(); var y = move; while (y < hh) { drawLine(h(0xFF2BD6), Offset(0f, y), Offset(w, y), 1.5f, alpha = .3f + .7f * y / hh); y += 20.dp.toPx() }; for (i in -8..8) drawLine(h(0xFF2BD6), Offset(w / 2 + i * w * .055f, 0f), Offset(w / 2 + i * w * .16f, hh), 1.5f, alpha = .6f) }
        "paper" -> { drawRect(h(0xF3EFE4)); var y = 21.dp.toPx(); while (y < hh) { drawLine(h(0xB8C4D6), Offset(0f, y), Offset(w, y), 1.dp.toPx()); y += 22.dp.toPx() } }
        "aura" -> { drift(0x0B0B12, 0x2A0F4A, 0x0B0B12, 0x4A0F2F, 0x0B0B12); blob(.5f + .3f * tau(t * .07f), .5f, 0x6D1F8F, .35f) }
        "aurora" -> { drawRect(h(0x04111D)); for (k in 0..2) { val p = Path().apply { moveTo(0f, hh); for (i in 0..24) { val x = w * i / 24; lineTo(x, hh * (.25f + .16f * k) + hh * .16f * tau(i / 24f * (1.2f + k * .4f) + t * (.08f + k * .03f))) }; lineTo(w, hh); close() }; drawPath(p, Brush.verticalGradient(listOf(listOf(h(0x39FFB0), h(0x0D7A6B), h(0x3B6FE0))[k].copy(alpha = .75f), Color.Transparent), hh * .1f, hh * (.8f + .1f * k))) } }
        "snowfall" -> { lin(0x16263F, 0x3F6186, 0xA9C4DD, deg = 180f); effect("snow", t) }
        "petals" -> { lin(0x4A1F3D, 0xB0567F, 0xF3B0C4, deg = 160f); effect("sakura", t) }
        "starfield" -> { drawRect(h(0x05060F)); blob(.5f, .5f, 0x1B2350, .55f); effect("stars", t) }
        "matrix" -> { lin(0x020A05, 0x04180C, deg = 180f); effect("matrix", t) }
        "foil" -> { drift(0xFF9FF3, 0x7EFFF5, 0xFFFA9E, 0xA29BFE, 0xFF9FF3, 0x7EFFF5); val x = ((t * .35f) % 1.6f - .3f) * w; drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .75f), Color.Transparent), Offset(x - w * .2f, 0f), Offset(x + w * .2f, hh * .6f))) }
        "forge" -> { drawRect(h(0x140504)); drawRect(Brush.radialGradient(listOf(h(0xFF7A1A), h(0x7A1B08), h(0x7A1B08).copy(alpha = 0f)), Offset(w / 2, hh * 1.2f), w * (.55f + .02f * tau(t * .8f)))); effect("embers", t) }
        "storm" -> { lin(0x0A0D1C, 0x1F2A52, 0x38427A, deg = 180f); effect("arcs", t) }
        else -> drawRect(h(0x5865F2))
    }
}

@Composable
fun Banner(id: String, url: String, modifier: Modifier, animate: Boolean = true) {
    if (url.isNotEmpty()) { AsyncImage(picture(url), null, modifier, contentScale = ContentScale.Crop); return }
    val t = rememberClock(animate)
    Canvas(modifier.clipToBounds()) { banner(id, t.value) }
}

// ============================================================ profile effects
private class Mote(val x: Float, val y: Float, val z: Float, val a: Float, val s: Float)
private val motes = Random(7).let { r -> List(70) { Mote(r.nextFloat(), r.nextFloat(), .3f + r.nextFloat() * .7f, r.nextFloat() * 6.3f, r.nextFloat()) } }
private const val HEART = "M0,1 C-1,0 -.7,-1 0,-.7 C.7,-1 1,0 0,1Z"
private val rainPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
private val confetti = listOf(h(0xFFD23F), h(0xFF5D8F), h(0x4DE1FF), h(0x7CFF9B))

/** Every particle's place follows from the time alone, so there is no state to keep and nothing to allocate per frame. */
private fun DrawScope.effect(id: String, t: Float) {
    val w = size.width; val hh = size.height; val dp = density
    fun count(n: Int) = max(6, (n * min(1f, w * hh / dp / dp / 90000)).roundToInt())
    fun fall(o: Mote, v: Float): Float { val span = hh + 24 * dp; return ((o.y * span + t * v * dp * (.5f + o.z)).mod(span)) - 12 * dp }
    when (id) {
        "snow" -> for (o in motes.take(count(46))) drawCircle(Color.White, (.8f + o.z * 2.2f) * dp, Offset(o.x * w + 9 * dp * sin(o.a + t * (.6f + o.s)), fall(o, 26f)), .3f + o.z * .6f)
        "embers" -> for (o in motes.take(count(40))) {
            val y = hh - fall(o, 38f); val p = Offset(o.x * w + 14 * dp * sin(o.a + t * (.6f + o.s * 1.8f)), y); val c = if (o.s > .5f) h(0xFFB347) else h(0xFF5A1F); val a = (y / hh).coerceIn(0f, 1f) * (.6f + .3f * sin((o.a + t) * 5))
            drawCircle(c, (4 + o.z * 5) * dp, p, a * .22f); drawCircle(c, (.8f + o.z * 1.9f) * dp, p, a)
        }
        "stars" -> for (o in motes) { val z = 1f - ((o.z + t * .16f) % .96f); val f = .56f / z; val p = Offset(w / 2 + (o.x - .5f) * w * f, hh / 2 + (o.y - .5f) * hh * f); if (p.x in 0f..w && p.y in 0f..hh) drawCircle(if (o.s > .8f) h(0xFFD9A0) else if (o.s > .6f) h(0xA9C8FF) else Color.White, min(2.4f, .35f / z) * dp, p, min(1f, 1.15f - z).coerceAtLeast(0f)) }
        "sakura", "confetti" -> for (o in motes.take(count(if (id == "sakura") 26 else 34))) {
            val turn = o.a + t * (.6f + o.s * 1.8f); val x = (o.x * w + (if (id == "sakura") t * 10 * dp else 0f)).mod(w + 20 * dp) - 10 * dp + 16 * dp * sin(turn)
            withTransform({ translate(x, fall(o, if (id == "sakura") 38f else 62f)); rotate(turn * 57.3f, Offset.Zero); scale(1f, max(.15f, abs(cos(turn * 1.3f))), Offset.Zero) }) {
                if (id == "sakura") { val q = (4 + o.z * 5) * dp; scale(q, q, Offset.Zero) { fill(HEART, if (o.s > .5f) h(0xFFC4DC) else h(0xFF9EC4), .9f) } } else drawRect(confetti[(o.s * 4).toInt().coerceAtMost(3)], Offset(-3 * dp, -4 * dp), Size(6 * dp, 8 * dp), .9f)
            }
        }
        "matrix" -> drawIntoCanvas { cv ->
            rainPaint.textSize = 12 * dp; val step = 13 * dp; val line = 14 * dp
            for (i in 0..(w / step).toInt()) {
                val r = Random(i * 31); val v = (45 + r.nextFloat() * 90) * dp; val span = hh + 16 * line + r.nextFloat() * hh; val head = (r.nextFloat() * span + t * v) % span
                for (j in 0..15) { val y = head - j * line; if (y < -line || y > hh + line) continue; val g = Random(i * 977 + j * 13 + (t * (1 + i % 4)).toInt()).nextInt(90); rainPaint.color = (if (j == 0) h(0xD8FFE4) else h(0x27E069)).copy(alpha = (1 - j / 16f) * .85f).let { android.graphics.Color.argb(it.alpha, it.red, it.green, it.blue) }; cv.nativeCanvas.drawText((0x30A0 + g).toChar().toString(), i * step, y, rainPaint) }
            }
        }
        "arcs" -> for (k in 0..2) {
            val period = 1.6f + k * .55f; val n = floor((t + k * .8f) / period).toInt(); val age = (t + k * .8f) % period; val life = 1 - age / .55f; if (life <= 0) continue
            val r = Random(n * 53 + k); val p = Path(); var x = r.nextFloat() * w; var y = 0f; p.moveTo(x, y); while (y < hh) { x += (r.nextFloat() - .5f) * 34 * dp; y += (8 + r.nextFloat() * 15) * dp; p.lineTo(x, y) }
            val blink = if (Random((t * 30).toInt() + k).nextFloat() < .2f) .3f else 1f
            drawPath(p, h(0x5AA2FF), .22f * life * blink, Stroke(7 * dp, join = StrokeJoin.Round)); drawPath(p, h(0xE9F4FF), .95f * life * blink, Stroke(1.8f * dp, join = StrokeJoin.Round)); if (life > .88f) drawRect(h(0xCFE2FF), alpha = .1f)
        }
        "prism" -> { val x = ((t * .22f) % 1.7f - .35f) * w; drawRect(Brush.linearGradient(listOf(Color.Transparent, h(0xFF5D8F).copy(alpha = .2f), h(0xFFFA9E).copy(alpha = .28f), h(0x7EFFF5).copy(alpha = .28f), h(0xA29BFE).copy(alpha = .2f), Color.Transparent), Offset(x - w * .35f, 0f), Offset(x + w * .35f, w * .5f)), blendMode = BlendMode.Screen) }
    }
}

@Composable
fun ProfileEffect(id: String, modifier: Modifier = Modifier, animate: Boolean = true) {
    if (id.isEmpty()) return
    val t = rememberClock(animate)
    Canvas(modifier.clipToBounds()) { effect(id, t.value) }
}

// ============================================================ nameplates
/** A name in its nameplate colors. Plain text when [plate] is empty. */
@Composable
fun PlateText(text: String, plate: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null, maxLines: Int = 1, animate: Boolean = true, textAlign: TextAlign? = null) {
    val item = if (plate.isEmpty()) null else Catalog.find(Catalog.PLATE, plate)
    if (item == null) { EmojiText(text, modifier, color, fontSize, fontWeight, maxLines, textAlign, style = style); return }
    val t = rememberClock(animate)
    val colors = remember(plate) { item.colors.map { Color(it) } }
    val slice = plate == "slice"
    val glow = if (plate == "corona") Shadow(h(0xFF5A3C), Offset.Zero, 18f) else if (slice) Shadow(h(0xFF2E63), Offset(-3f, 0f), .1f) else null
    Text(
        text,
        modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            if (slice) { // the top and bottom of the letters slip apart now and then
                val j = Random((t.value * 7).toInt()).nextFloat(); val o = if (j < .3f) (j - .15f) * 16 * density else 0f
                drawRect(Brush.verticalGradient(0f to Color.White, .45f to Color.White, .46f to h(0x08D9FF), 1f to h(0xE8F7FF)), Offset(o, 0f), blendMode = BlendMode.SrcAtop)
            } else { val span = max(size.width, 60 * density); val x = (t.value * span * .3f) % (span * 2); drawRect(Brush.linearGradient(colors, Offset(-x, 0f), Offset(span - x, size.height), TileMode.Mirror), blendMode = if (plate == "corona") BlendMode.SrcAtop else BlendMode.SrcIn) }
        },
        fontSize = fontSize, fontWeight = fontWeight, maxLines = maxLines, overflow = TextOverflow.Ellipsis, color = Color.White, textAlign = textAlign, style = if (glow != null) style.copy(shadow = glow) else style,
    )
}

// ============================================================ badges
private fun DrawScope.badge(id: String) {
    val item = Catalog.find(Catalog.BADGE, id) ?: return
    val bg = Color(item.colors.first())
    drawRoundRect(bg, size = Size(24f, 24f), cornerRadius = CornerRadius(8f))
    val w = Color.White
    when (id) {
        "boost" -> { fill("M12 4l6 8-6 8-6-8z", w); fill("M12 7.5l3.3 4.5L12 16.5 8.7 12z", bg) }
        "dev" -> line("M9 8l-4 4 4 4M15 8l4 4-4 4", w, 2.2f)
        "early" -> fill("M12 18.5S5 14.5 5 9.8C5 7.5 6.7 6 8.6 6c1.5 0 2.7.8 3.4 2 .7-1.2 1.9-2 3.4-2C17.3 6 19 7.5 19 9.8c0 4.7-7 8.7-7 8.7z", w)
        "verified" -> line("M7 12.5l3.3 3.3L17.5 8.6", w, 2.6f)
        "star" -> fill("M12 5l2.1 4.5 4.9.6-3.6 3.4.9 4.9L12 16l-4.3 2.4.9-4.9L5 10.1l4.9-.6z", w)
        "music" -> { line("M9.5 16.5V7l8-1.5V15", w, 2f); drawCircle(w, 2.2f, Offset(7.7f, 16.5f)); drawCircle(w, 2.2f, Offset(15.7f, 15f)) }
        "game" -> { fill("M7.5 8h9c2 0 3 5 3 7.2 0 2-2.5 2-3.7 0L15 14H9l-.8 1.2c-1.2 2-3.7 2-3.7 0C4.5 13 5.5 8 7.5 8z", w); drawCircle(bg, 1.1f, Offset(15.5f, 11f)); line("M8.5 9.8v2.6M7.2 11.1h2.6", bg, 1.2f) }
        "owl" -> fill("M14.5 5.2a7 7 0 1 0 4.3 9.6 6 6 0 0 1-4.3-9.6z", h(0xFFE9A8))
        "cat" -> { fill("M6 6l3.2 2.4h5.6L18 6v7c0 3-2.6 5-6 5s-6-2-6-5z", w); drawCircle(bg, 1f, Offset(9.7f, 12.5f)); drawCircle(bg, 1f, Offset(14.3f, 12.5f)) }
        "bug" -> { drawOval(w, Offset(8.2f, 8.2f), Size(7.6f, 9.6f)); line("M5 9l3 2M19 9l-3 2M4.5 13.5H8M19.5 13.5H16M5.5 18l3-2M18.5 18l-3-2M10 7L8.8 5M14 7l1.2-2", w, 1.5f) }
        "coffee" -> { fill("M6 9h10v4.5A4.5 4.5 0 0 1 11.5 18h-1A4.5 4.5 0 0 1 6 13.5z", w); line("M16 10.5h1a2 2 0 0 1 0 4h-1.5M9 7V5M13 7V5", w, 1.5f) }
        "wave" -> line("M4 15l4-6 4 6 4-6 4 6", h(0x4DFF9D), 2.2f)
        "bolt" -> fill("M13.5 4L6.5 13.5H11l-1 6.5 7.5-10H13z", w)
        "flame" -> fill("M12 4c.5 3 4.5 4.5 4.5 9A4.5 4.5 0 0 1 12 18.5 4.5 4.5 0 0 1 7.5 14c0-2 1-3 1.5-4.5.8.5 1.3 1 1.5 2C11.5 9.5 11 6.5 12 4z", h(0xFFB02E))
        "gem" -> { fill("M8 6h8l3.5 4.5L12 19 4.5 10.5z", h(0x67E8F9)); line("M4.5 10.5h15M8 6l2 4.5L12 19l2-8.5L16 6", h(0x0E7490), 1f) }
        "sun" -> { drawCircle(h(0xFFD76B), 3.6f, Offset(12f, 12f)); line("M12 4.5v2M12 17.5v2M4.5 12h2M17.5 12h2M6.7 6.7l1.4 1.4M15.9 15.9l1.4 1.4M17.3 6.7l-1.4 1.4M8.1 15.9l-1.4 1.4", h(0xFF8A3C), 1.8f) }
    }
}

@Composable
fun Badge(id: String, size: Dp = 22.dp) = Canvas(Modifier.size(size)) { scale(this.size.width / 24f, this.size.height / 24f, Offset.Zero) { badge(id) } }

@Composable
fun Badges(ids: List<String>, modifier: Modifier = Modifier, size: Dp = 22.dp) { if (ids.isNotEmpty()) Row(modifier, Arrangement.spacedBy(4.dp)) { for (b in ids) Badge(b, size) } }

/** What a store item looks like on its own. */
@Composable
fun ItemPreview(item: Item, modifier: Modifier, animate: Boolean, name: String = "Nook") {
    when (item.kind) {
        Catalog.DECO -> Box(modifier, androidx.compose.ui.Alignment.Center) { DefaultPicture(0, Modifier.fillMaxHeight(.72f).aspectRatio(1f)); Decoration(item.id, Modifier.fillMaxHeight(.864f).aspectRatio(1f), animate) }
        Catalog.BANNER -> Banner(item.id, "", modifier, animate)
        Catalog.FX -> { val t = rememberClock(animate); Canvas(modifier.clipToBounds()) { drawRect(Brush.verticalGradient(listOf(h(0x23263A), h(0x12131C)))); effect(item.id, t.value) } }
        Catalog.PLATE -> Box(modifier, androidx.compose.ui.Alignment.Center) { PlateText(name, item.id, fontSize = MaterialSizes.plate, fontWeight = FontWeight.ExtraBold, animate = animate) }
        Catalog.THEME -> Canvas(modifier) { drawRect(Brush.verticalGradient(item.colors.map { Color(it) })); val u = this.size; drawCircle(Color.White.copy(alpha = .16f), u.height * .16f, Offset(u.width * .24f, u.height * .36f)); for (i in 0..2) drawRoundRect(Color.White.copy(alpha = .13f), Offset(u.width * .12f, u.height * (.6f + i * .12f)), Size(u.width * (.7f - i * .16f), u.height * .06f), CornerRadius(u.height * .03f)) }
        else -> Box(modifier, androidx.compose.ui.Alignment.Center) { Canvas(Modifier.fillMaxSize(.52f)) { val s = min(this.size.width, this.size.height); translate((this.size.width - s) / 2, (this.size.height - s) / 2) { scale(s / 24f, s / 24f, Offset.Zero) { badge(item.id) } } } }
    }
}
private object MaterialSizes { val plate = androidx.compose.ui.unit.TextUnit(19f, androidx.compose.ui.unit.TextUnitType.Sp) }
