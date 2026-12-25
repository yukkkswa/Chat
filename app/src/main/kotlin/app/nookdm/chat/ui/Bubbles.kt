package app.nookdm.chat.ui

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.max

/** The outline of one bubble, tail included. Tails reach past the edge, which backgrounds may do. */
class BubbleShape(private val theme: String, private val mine: Boolean, private val first: Boolean, private val last: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        fun r(v: Int) = v.dp.toPx().coerceAtMost(size.height / 2)
        // Corners on the outer side: the one you write from.
        var top = 0f; var bottom = 0f; val inner: Float
        when (theme) {
            "whatsapp" -> { inner = r(10); top = if (first) 0f else inner; bottom = inner }
            "telegram" -> { inner = r(15); top = if (first) inner else r(6); bottom = if (last) r(4) else r(6) }
            "signal" -> { inner = r(18); top = if (first) inner else r(5); bottom = if (last) inner else r(5) }
            "imessage" -> { inner = r(19); top = inner; bottom = inner }
            else -> { inner = r(20); top = inner; bottom = if (last) r(5) else inner }
        }
        val w = size.width; val h = size.height
        fun c(v: Float) = CornerRadius(v)
        val body = Path().apply { addRoundRect(if (mine) RoundRect(0f, 0f, w, h, c(inner), c(top), c(bottom), c(inner)) else RoundRect(0f, 0f, w, h, c(top), c(inner), c(inner), c(bottom))) }
        fun x(v: Float) = if (mine) w + v.dp.toPx() else -v.dp.toPx()
        val tail = Path()
        when {
            theme == "whatsapp" && first -> { tail.moveTo(x(-8f), 0f); tail.lineTo(x(7f), 0f); tail.quadraticTo(x(9.5f), 1.dp.toPx(), x(7.5f), 3.5.dp.toPx()); tail.lineTo(x(-1f), 13.dp.toPx()); tail.lineTo(x(-8f), 13.dp.toPx()); tail.close() }
            theme == "telegram" && last -> { tail.moveTo(x(-7f), h); tail.lineTo(x(6f), h); tail.quadraticTo(x(.5f), h - 4.dp.toPx(), x(0f), h - 12.dp.toPx()); tail.lineTo(x(-7f), h - 12.dp.toPx()); tail.close() }
            theme == "imessage" && last -> {
                fun y(v: Float) = h - v.dp.toPx()
                tail.moveTo(x(-1f), y(15f)); tail.cubicTo(x(-.6f), y(8f), x(1f), y(2.6f), x(6f), y(.2f)); tail.cubicTo(x(6.4f), y(0f), x(6f), y(-.3f), x(5.4f), y(-.2f)); tail.cubicTo(x(.5f), y(0f), x(-3.5f), y(1.5f), x(-6.5f), y(4.5f)); tail.lineTo(x(-14f), y(12f)); tail.close()
            }
            else -> return Outline.Generic(body)
        }
        Outline.Generic(Path().apply { op(body, tail, PathOperation.Union) })
    }
    override fun equals(other: Any?) = other is BubbleShape && other.theme == theme && other.mine == mine && other.first == first && other.last == last
    override fun hashCode() = theme.hashCode() * 8 + (if (mine) 4 else 0) + (if (first) 2 else 0) + if (last) 1 else 0
}

/** Holds the last text layout without causing a recomposition. */
class TextLines { var layout: TextLayoutResult? = null }

/** Puts the time after the last word when it fits there, and on its own line when it doesn't. */
@Composable
fun TimeAfterText(lines: TextLines, time: @Composable () -> Unit, text: @Composable () -> Unit) = Layout(contents = listOf(text, time)) { (t, m), c ->
    val stamp = m.first().measure(c.copy(minWidth = 0, minHeight = 0))
    val body = t.first().measure(c.copy(minWidth = 0, minHeight = 0))
    val gap = 9.dp.roundToPx()
    val l = lines.layout
    val end = if (l == null || l.lineCount == 0) body.width else ceil(l.getLineRight(l.lineCount - 1)).toInt()
    val fits = end + gap + stamp.width <= c.maxWidth
    val w = max(body.width, if (fits) end + gap + stamp.width else stamp.width).coerceIn(c.minWidth, c.maxWidth)
    val h = if (fits) max(body.height, stamp.height) else body.height + stamp.height
    layout(w, h) { body.place(0, 0); stamp.place(w - stamp.width, h - stamp.height + if (fits) 2.dp.roundToPx() else 0) }
}

private const val DOODLES = "M20 24h22a7 7 0 0 1 7 7v9a7 7 0 0 1-7 7H31l-8 7v-7h-3a7 7 0 0 1-7-7v-9a7 7 0 0 1 7-7zM92 18l5 11 12 1-9 8 3 12-11-6-10 6 2-12-9-8 12-1zM140 30c8-9 22 0 14 11l-14 13-14-13c-8-11 6-20 14-11zM30 92a14 14 0 1 0 14 14c-10 2-16-5-14-14zM80 84h28v15a14 14 0 0 1-28 0zM108 88h5a5 5 0 0 1 0 10h-5M136 82l24 14-24 14zM22 142l10 22 10-22M26 150h12M78 146h34v20H78zM78 156h34M95 146v20M150 140v18a7 7 0 1 1-4-6v-18l16-4v18a7 7 0 1 1-4-6"

/** The chat background of the theme. */
@Composable
fun Modifier.wallpaper(on: Boolean): Modifier {
    val s = skin
    val base = background(s.chat)
    if (!on) return base
    return when (s.id) {
        "whatsapp", "telegram" -> base.drawWithCache {
            val art = PathParser().parsePathString(DOODLES).toPath()
            val k = if (s.id == "telegram") 1.22.dp.toPx() else 1.dp.toPx(); val step = 180 * k
            val line = if (s.id == "telegram") Color(0xFF6AB2F2).copy(alpha = .075f) else Color.White.copy(alpha = .05f)
            onDrawBehind {
                if (s.id == "telegram") drawRect(Brush.linearGradient(listOf(Color(0xFF0E1621), Color(0xFF13202D), Color(0xFF0E1621))))
                var y = 0f; while (y < size.height) { var x = 0f; while (x < size.width) { translate(x, y) { scale(k, k, Offset.Zero) { drawPath(art, line, style = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }; x += step }; y += step }
            }
        }
        "lantern" -> base.drawBehind { drawRect(Brush.radialGradient(listOf(Color(0xFF7A3C12).copy(alpha = .34f), Color.Transparent), Offset(size.width / 2, size.height * 1.05f), size.width * .95f)) }
        else -> base
    }
}

/** Lets bars blur whatever scrolls behind them. Needs Android 12. Older phones get a nearly solid bar. */
@Stable
class Frost(internal val source: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
    val real = Build.VERSION.SDK_INT >= 31
}

@Composable
fun rememberFrost(): Frost { val l = rememberGraphicsLayer(); return remember(l) { Frost(l) } }

fun Modifier.frostSource(f: Frost): Modifier = if (!f.real) this else onGloballyPositioned { f.origin = it.positionInRoot() }.drawWithContent { f.source.record { this@drawWithContent.drawContent() }; drawLayer(f.source) }

@Composable
fun Modifier.frosted(f: Frost, tint: Color): Modifier {
    if (!f.real) return background(tint.copy(alpha = .96f))
    val blur = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.clipToBounds().drawBehind {
        if (Build.VERSION.SDK_INT >= 31) blur.renderEffect = RenderEffect.createBlurEffect(24.dp.toPx(), 24.dp.toPx(), Shader.TileMode.CLAMP).asComposeRenderEffect()
        blur.record { translate(f.origin.x - at.x, f.origin.y - at.y) { drawLayer(f.source) } }
        drawLayer(blur); drawRect(tint.copy(alpha = .72f))
    }
}

/** Lamp light around something, fading to nothing before it ends. */
fun Modifier.glow(strength: Float): Modifier = if (strength < .01f) this else drawBehind {
    val rx = size.width * .5f + 46.dp.toPx(); val ry = size.height * .5f + 34.dp.toPx(); val c = Color(0xFFFF9A3C)
    scale(1f, ry / rx) { drawCircle(Brush.radialGradient(0f to c.copy(alpha = strength), .6f to c.copy(alpha = strength * .55f), 1f to Color.Transparent, center = center, radius = rx), rx) }
}
