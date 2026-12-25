package app.nookdm.chat.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nookdm.chat.data.Chat
import app.nookdm.chat.data.DAY
import app.nookdm.chat.data.Group
import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Profile
import app.nookdm.chat.data.Wearer
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.hash
import app.nookdm.chat.engine.local
import app.nookdm.chat.graph
import coil3.compose.AsyncImage
import java.time.Instant
import kotlinx.coroutines.delay
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

// ============================================================ time
object Clock {
    /** Follows the phone's own setting. */
    var use24 = false
    private fun at(ts: Long) = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault())
    private fun f(p: String) = DateTimeFormatter.ofPattern(p, Locale.US)
    private fun days(ts: Long, now: Long) = day(now) - at(ts).toLocalDate().toEpochDay()
    private val hm get() = f(if (use24) "HH:mm" else "h:mm a")
    fun time(ts: Long): String = at(ts).format(hm)
    fun day(ts: Long): Long = at(ts).toLocalDate().toEpochDay()
    fun long(ts: Long): String = at(ts).format(f("MMMM d, yyyy"))
    /** The date between two days of a chat. Discord always spells it out, the others say today and yesterday. */
    fun header(ts: Long, now: Long, theme: String): String {
        val sameYear = at(ts).year == at(now).year
        return when { theme == "discord" -> at(ts).format(f("MMMM d, yyyy")); days(ts, now) == 0L -> "Today"; days(ts, now) == 1L -> "Yesterday"; theme == "signal" -> at(ts).format(f(if (sameYear) "EEE, MMM d" else "MMM d, yyyy")); else -> at(ts).format(f(if (sameYear) "MMMM d" else "MMMM d, yyyy")) }
    }
    fun medium(ts: Long): String = at(ts).format(f("MMM d, yyyy"))
    fun soon(ts: Long): String = at(ts).format(f(if (use24) "EEE HH:mm" else "EEE h:mm a"))
    fun stamp(ts: Long, now: Long = System.currentTimeMillis()): String = when (days(ts, now)) { 0L -> time(ts); 1L -> "Yesterday at ${time(ts)}"; else -> at(ts).format(f("M/d/yyyy")) + " " + time(ts) }
    /** The time in a chat list. Signal says how long ago for a day and then the date. */
    fun row(ts: Long, now: Long, theme: String): String = when { theme == "signal" && now - ts < MINUTE -> "Now"; theme == "signal" && now - ts < HOUR -> "${(now - ts) / MINUTE}m"; days(ts, now) == 0L -> time(ts); days(ts, now) == 1L && theme != "telegram" -> "Yesterday"; days(ts, now) in 1L..5L -> at(ts).format(f("EEE")); at(ts).year == at(now).year -> at(ts).format(f("MMM d")); else -> at(ts).format(f("M/d/yy")) }
    fun ago(ts: Long, now: Long): String { val d = now - ts; return when { d < MINUTE -> "now"; d < HOUR -> "${d / MINUTE}m"; d < DAY -> "${d / HOUR}h"; d < 7 * DAY -> "${d / DAY}d"; else -> at(ts).format(f("MMM d")) } }
    fun theirs(p: Person, now: Long, seconds: Boolean = false): String = p.local(now).format(f((if (use24) "HH:mm" else "h:mm") + (if (seconds) ":ss" else "") + (if (use24) "" else " a")))
    fun date(d: java.time.LocalDate): String = d.format(f("MMM d"))
    fun theirDay(p: Person, now: Long): String = p.local(now).format(f("EEEE"))
}

// ============================================================ text
@Composable
fun Txt(text: String, modifier: Modifier = Modifier, size: Float = 15f, color: Color = skin.text, weight: FontWeight? = null, lines: Int = Int.MAX_VALUE, align: TextAlign? = null, rich: Boolean = false) =
    EmojiText(text, modifier, color, size.sp, weight, lines, align, lineHeight = (size * 1.35f).sp, rich = rich, linkColor = skin.link, masked = rich)

/** Somebody's name with their nameplate on. */
@Composable
fun Name(p: Wearer, modifier: Modifier = Modifier, size: Float = 16f, color: Color = skin.bright, weight: FontWeight = FontWeight.SemiBold, text: String = (p as? Person)?.shown ?: p.name, animate: Boolean = true, align: TextAlign? = null) =
    PlateText(text, p.plate, modifier, color = color, fontSize = size.sp, fontWeight = weight, animate = animate, textAlign = align)

@Composable
fun Label(text: String, modifier: Modifier = Modifier) = Txt(text, modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), 13f, skin.muted, FontWeight.Bold)

// ============================================================ pictures
private val HUES = listOf(0xFF5865F2, 0xFF757E8A, 0xFF3BA55C, 0xFFE08E0B, 0xFFED4245, 0xFFEB459E).map { Color(it) }
fun hue(n: Int) = HUES[Math.floorMod(n, HUES.size)]

/** What Coil should load for an address. Photos you picked live inside the app. */
@Composable
fun picture(url: String): Any { val files = LocalContext.current.graph.files; return remember(url) { files.file(url) ?: url } }

fun initial(name: String): String = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKD).codePoints().toArray().firstOrNull { Character.isLetterOrDigit(it) }?.let { String(Character.toChars(it)).uppercase() } ?: ""

@Composable
fun DefaultPicture(hue: Int, modifier: Modifier, name: String = "", shape: Shape = CircleShape) = androidx.compose.foundation.layout.BoxWithConstraints(modifier.clip(shape).background(hue(hue)), Alignment.Center) {
    val letter = remember(name) { initial(name) }
    if (letter.isEmpty()) Icon(Ic.msg, null, Modifier.fillMaxSize(.5f), Color.White)
    else Text(letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (maxWidth.value * .45f).sp, maxLines = 1, style = TextStyle(fontFamily = skin.font))
}

@Composable
private fun Face(p: Wearer?, modifier: Modifier, shape: Shape) {
    var failed by remember(p?.avatar) { mutableStateOf(false) }
    if (p == null || p.avatar.isEmpty() || failed) DefaultPicture(p?.hue ?: 1, modifier, p?.name ?: "?", shape)
    else AsyncImage(picture(p.avatar), null, modifier.clip(shape).background(hue(p.hue)), contentScale = ContentScale.Crop, onError = { failed = true })
}

/**
 * A profile picture with its decoration and status dot.
 * [status] is online, idle, dnd, offline, or empty for no dot. [ring] is the color behind it.
 */
@Composable
fun Avatar(p: Wearer?, size: Dp, modifier: Modifier = Modifier, status: String = "", typing: Boolean = false, deco: Boolean = true, ring: Color = skin.deep, animate: Boolean = false) {
    val worn = if (deco) p?.deco.orEmpty() else ""
    Box(modifier.size(size)) {
        Face(p, Modifier.fillMaxSize(), CircleShape)
        if (worn.isNotEmpty()) Decoration(worn, Modifier.align(Alignment.Center).requiredSize(size * 1.2f), animate)
        if (typing) TypingBadge(size, ring) else if (status.isNotEmpty()) StatusDot(status, size * .3f, Modifier.align(Alignment.BottomEnd).offset(size * .03f, size * .03f), ring)
    }
}

@Composable
private fun BoxScope.TypingBadge(size: Dp, ring: Color) = Row(Modifier.align(Alignment.BottomEnd).offset(size * .08f, size * .04f).background(ring, CircleShape).padding(2.dp).background(Online, CircleShape).padding(horizontal = 4.dp, vertical = 3.dp)) { Dots(Color.White, 3.5.dp) }

@Composable
fun ChatAvatar(c: Chat, size: Dp, modifier: Modifier = Modifier, status: Boolean = false, typing: Boolean = false, deco: Boolean = true, ring: Color = skin.deep, animate: Boolean = false) {
    if (c is Person) { Avatar(c, size, modifier, if (status) snap.presence(c).status else "", typing, deco, ring, animate); return }
    val who = snap.members(c as Group)
    val shape = CircleShape
    Box(modifier.size(size)) {
        Face(who.getOrNull(0), Modifier.size(size * .68f), shape)
        Box(Modifier.align(Alignment.BottomEnd).background(ring, shape).padding(size * .045f)) { Face(who.getOrNull(1), Modifier.size(size * .6f), shape) }
        if (typing) TypingBadge(size, ring)
    }
}

/** Online is full, idle is a moon, do not disturb has a bar, offline is hollow. So color is never the only sign. */
@Composable
fun StatusDot(status: String, size: Dp, modifier: Modifier = Modifier, ring: Color = skin.deep) = Canvas(modifier.size(size).semantics { contentDescription = app.nookdm.chat.engine.STATUS_NAME[status] ?: "" }) {
    val r = this.size.width / 2; val c = Offset(r, r); val inner = r * .72f
    drawCircle(ring, r, c); drawCircle(statusColor(status), inner, c)
    when (status) {
        "idle" -> drawCircle(ring, inner * .72f, Offset(r - inner * .42f, r - inner * .42f))
        "dnd" -> drawLine(ring, Offset(r - inner * .5f, r), Offset(r + inner * .5f, r), inner * .42f, StrokeCap.Round)
        "offline" -> drawCircle(ring, inner * .48f, c)
    }
}

@Composable
fun Dots(color: Color, size: Dp = 7.dp) {
    val t = rememberClock()
    Canvas(Modifier.size(size * 4.4f, size * 1.7f)) {
        val d = size.toPx()
        for (i in 0..2) { val k = .5f + .5f * sin((t.value * 1.1f - i * .16f) * 2 * PI.toFloat()); drawCircle(color, d / 2, Offset(d / 2 + i * d * 1.7f, this.size.height / 2 - k * d * .3f), .45f + .55f * k) }
    }
}

/** A made-up album cover. The same song always gets the same one. */
@Composable
fun Cover(title: String, modifier: Modifier) {
    val h = remember(title) { (hash(title) * 360).toFloat() }
    Canvas(modifier) {
        drawRect(Brush.linearGradient(listOf(Color.hsl((h + 60) % 360, .55f, .3f), Color.hsl((h + 190) % 360, .65f, .45f))))
        drawRect(Brush.radialGradient(listOf(Color.hsl(h, .8f, .7f), Color.Transparent), Offset(size.width * (.2f + h % 60 / 100), size.height * (h % 80) / 100), size.width * .75f))
    }
}

// ============================================================ ticks
/** How far one of your messages has come. */
enum class Step(val label: String) { SENDING("Sending"), SENT("Sent"), DELIVERED("Delivered"), READ("Read") }

/** Follows a message from sent to delivered to read, to the second. */
@Composable
fun stepOf(m: Message, c: Chat): Step {
    var now by remember(m.id) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(m.id, m.arrives) { for (t in listOf(m.ts + 350, m.arrives)) { val wait = t - System.currentTimeMillis(); if (wait in 1..DAY) delay(wait + 15); now = System.currentTimeMillis() } }
    return when { c.seenTs >= m.ts -> Step.READ; m.arrives > now && now - m.ts < 350 -> Step.SENDING; m.arrives > now || (c as? Person)?.blocked == true -> Step.SENT; else -> Step.DELIVERED }
}

@Composable
fun Ticks(m: Message, c: Chat, modifier: Modifier = Modifier, tint: Color = skin.muted, /** What the ticks sit on. */ on: Color = skin.deep) {
    val s = skin; val step = stepOf(m, c)
    if (s.flat) return
    val size = if (s.id == "signal") DpSize(if (step >= Step.DELIVERED) 22.dp else 12.dp, 12.dp) else DpSize(17.dp, 11.dp)
    Canvas(modifier.size(size).semantics { contentDescription = step.label }) {
        val h = this.size.height; val round = Stroke(1.15.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (step == Step.SENDING) {
            // A small clock while it is on its way.
            val r = h / 2 - 1.dp.toPx(); val o = Offset(this.size.width - h / 2, h / 2)
            drawCircle(tint, r, o, style = round); drawPath(Path().apply { moveTo(o.x, o.y - r * .55f); lineTo(o.x, o.y); lineTo(o.x + r * .45f, o.y) }, tint, style = round)
        } else if (s.id == "signal") {
            // One ring is sent, two are delivered, two solid ones are read.
            val r = h / 2 - .6.dp.toPx()
            fun mark(x: Float, solid: Boolean) {
                val o = Offset(x, h / 2)
                if (solid) drawCircle(tint, h / 2, o) else drawCircle(tint, r, o, style = Stroke(1.2.dp.toPx()))
                drawPath(Path().apply { moveTo(o.x - r * .46f, o.y + r * .04f); lineTo(o.x - r * .1f, o.y + r * .4f); lineTo(o.x + r * .48f, o.y - r * .34f) }, if (solid) on else tint, style = round)
            }
            val right = this.size.width - h / 2
            if (step >= Step.DELIVERED) { mark(h / 2, step == Step.READ); drawCircle(on, h / 2 + 1.1.dp.toPx(), Offset(right, h / 2)) }
            mark(right, step == Step.READ)
        } else {
            // Telegram has one tick until it is read, then two.
            val k = this.size.width / 18f; val st = Stroke(1.55f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (step == Step.READ) { drawPath(Path().apply { moveTo(1 * k, 6.3f * k); lineTo(4.6f * k, 10 * k); lineTo(12 * k, 2 * k) }, tint, style = st); drawPath(Path().apply { moveTo(7.9f * k, 9.300f * k); lineTo(8.600f * k, 10 * k); lineTo(16 * k, 2 * k) }, tint, style = st) }
            else drawPath(Path().apply { moveTo(4.500f * k, 6.300f * k); lineTo(8 * k, 10 * k); lineTo(15.500f * k, 2 * k) }, tint, style = st)
        }
    }
}

// ============================================================ controls
@Composable
fun IconBtn(icon: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = skin.soft, size: Dp = 24.dp, box: Dp = 44.dp, enabled: Boolean = true, onClick: () -> Unit) =
    Box(modifier.size(box).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick), Alignment.Center) { Icon(icon, label, Modifier.size(size), if (enabled) tint else tint.copy(alpha = .4f)) }

enum class Tone { MAIN, SOFT, DANGER, GOOD }

@Composable
fun Btn(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.MAIN, icon: ImageVector? = null, enabled: Boolean = true, small: Boolean = false, onClick: () -> Unit) {
    val s = skin
    val bg = when (tone) { Tone.MAIN -> s.accent; Tone.SOFT -> s.button; Tone.DANGER -> Color(0xFFDA373C); Tone.GOOD -> if (s.id == "discord") Color(0xFF248046) else s.accent }
    val fg = if (tone == Tone.MAIN) s.onAccent else Color.White
    val shape = RoundedCornerShape(when (s.id) { "discord" -> 9.dp; "telegram" -> 13.dp; else -> 24.dp })
    Row(modifier.clip(shape).background(if (enabled) bg else bg.copy(alpha = .4f)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = if (small) 34.dp else 46.dp).padding(horizontal = if (small) 14.dp else 18.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), fg); Spacer(Modifier.width(8.dp)) }
        Txt(text, size = if (small) 14f else 15.5f, color = fg.copy(alpha = if (enabled) 1f else .6f), weight = FontWeight.SemiBold, lines = 1)
    }
}

@Composable
fun Chip(text: String, on: Boolean = false, modifier: Modifier = Modifier, icon: ImageVector? = null, count: Int = 0, onClick: () -> Unit) {
    val s = skin
    Row(modifier.clip(CircleShape).background(if (on) (if (s.id == "signal") s.button else s.accent) else s.card).clickable(role = Role.Button, onClick = onClick).heightIn(min = 34.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        val fg = if (on) Color.White else s.soft
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), fg)
        Txt(text, size = 14f, color = fg, weight = FontWeight.SemiBold, lines = 1)
        if (count > 0) Txt("$count", size = 13f, color = fg, weight = FontWeight.Bold)
    }
}

@Composable
fun Count(n: Int, modifier: Modifier = Modifier, bg: Color = skin.badge, fg: Color = skin.onBadge) {
    if (n > 0) Box(modifier.widthIn(min = 19.dp).height(19.dp).background(bg, CircleShape).padding(horizontal = 5.dp), Alignment.Center) { Text(if (n > 99) "99+" else "$n", color = fg, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, style = TextStyle(fontFamily = skin.font)) }
}

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) = Switch(on, onChange, Modifier.scale(.86f), colors = SwitchDefaults.colors(
    checkedTrackColor = if (skin.id == "signal") skin.link else skin.accent, checkedThumbColor = if (skin.id == "signal") Color(0xFF1D2C55) else Color.White, uncheckedThumbColor = skin.soft, uncheckedTrackColor = skin.hover, uncheckedBorderColor = skin.muted,
))

/** A group of rows. Discord and Telegram put them on a card, Signal runs them edge to edge. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val s = skin; val wide = s.id == "signal"
    Column(if (wide) modifier.fillMaxWidth() else modifier.fillMaxWidth().padding(horizontal = if (s.flat) 16.dp else 12.dp).clip(RoundedCornerShape(s.corner)).background(s.card), content = content)
}

/** A thin line between two rows of a [Card], starting where their text does. */
@Composable
fun Gap(icon: Boolean = true) { if (skin.id != "signal") Box(Modifier.padding(start = if (icon) 52.dp else 16.dp, end = if (skin.flat) 14.dp else 0.dp).fillMaxWidth().height(.7.dp).background(if (skin.flat) skin.line else Color.Black.copy(alpha = .32f))) }

@Composable
fun Item(icon: ImageVector?, title: String, note: String = "", modifier: Modifier = Modifier, danger: Boolean = false, tile: Color? = null, onClick: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit = {}) {
    val s = skin; val wide = s.id == "signal"
    Row(modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 52.dp).padding(horizontal = if (wide) 23.dp else 16.dp, vertical = 8.dp), Arrangement.spacedBy(if (wide) 23.dp else 15.dp), Alignment.CenterVertically) {
        val fg = if (danger) Danger else if (wide || s.flat) s.bright else s.soft
        if (icon != null) { if (tile != null) Box(Modifier.size(29.dp).background(tile, RoundedCornerShape(8.dp)), Alignment.Center) { Icon(icon, null, Modifier.size(18.dp), Color.White) } else Icon(icon, null, Modifier.size(if (s.flat) 21.dp else 22.dp), fg) }
        Column(Modifier.weight(1f)) {
            Txt(title, size = if (s.flat) 14.5f else 16f, color = if (danger) Danger else s.bright, weight = if (s.flat) FontWeight.Medium else null)
            if (note.isNotEmpty()) Txt(note, size = if (s.flat) 12.5f else 13.5f, color = s.muted)
        }
        end()
    }
}

@Composable
fun SwitchItem(icon: ImageVector, title: String, note: String = "", on: Boolean, onChange: (Boolean) -> Unit) = Item(icon, title, note, onClick = { onChange(!on) }) { Toggle(on, onChange) }

@Composable
fun Next() = Icon(Ic.next, null, Modifier.size(18.dp), skin.muted)

@Composable
fun Line(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(skin.line))

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, label: String = "", hint: String = "", note: String = "", noteColor: Color = skin.muted, max: Int = 500, lines: Int = 1, secret: Boolean = false, plain: Boolean = false, focus: FocusRequester? = null, onDone: (() -> Unit)? = null,
    bad: Boolean = false, email: Boolean = false, next: Boolean = false, tail: (@Composable () -> Unit)? = null,
) = Column(modifier.fillMaxWidth()) {
    val s = skin; val shape = RoundedCornerShape(if (s.flat) 8.dp else 14.dp)
    if (label.isNotEmpty()) Txt(label, Modifier.padding(bottom = 7.dp), 13.5f, s.soft, FontWeight.SemiBold)
    BasicTextField(
        value, { if (it.length <= max) onChange(it) else onChange(it.take(max)) }, Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = label.ifEmpty { hint } },
        textStyle = TextStyle(s.bright, 16.sp, fontFamily = s.font), cursorBrush = SolidColor(s.link), singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 6,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(if (plain || secret || email) KeyboardCapitalization.None else KeyboardCapitalization.Sentences, if (plain || secret || email) false else null, if (secret) KeyboardType.Password else if (email) KeyboardType.Email else KeyboardType.Text, if (next) ImeAction.Next else if (lines == 1) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() ?: defaultKeyboardAction(ImeAction.Done) }),
    ) { inner ->
        Box(contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.fillMaxWidth().background(s.input, shape).border(BorderStroke(1.dp, if (bad) Danger else if (s.flat) s.hover else Color.Transparent), shape).padding(start = 14.dp, end = if (tail != null) 48.dp else 14.dp, top = 14.dp, bottom = 14.dp)) { if (value.isEmpty() && hint.isNotEmpty()) Txt(hint, size = 16f, color = s.muted, lines = 1); inner() }
            tail?.invoke()
        }
    }
    if (note.isNotEmpty()) Txt(note, Modifier.padding(top = 7.dp), 13f, noteColor, rich = true)
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "Search", focus: FocusRequester? = null) {
    val s = skin
    val shape = RoundedCornerShape(if (s.flat) 8.dp else 22.dp)
    BasicTextField(value, onChange, modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = hint }, singleLine = true, textStyle = TextStyle(s.bright, 15.5.sp, fontFamily = s.font), cursorBrush = SolidColor(s.link), keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, imeAction = ImeAction.Search)) { inner ->
        Row(Modifier.fillMaxWidth().height(42.dp).background(if (s.flat) s.deep else s.input, shape).then(if (s.flat) Modifier.border(1.dp, s.hover, shape) else Modifier).padding(start = 13.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            Icon(Ic.search, null, Modifier.size(19.dp), s.muted)
            Box(Modifier.weight(1f)) { if (value.isEmpty()) Txt(hint, size = 15.5f, color = s.muted, lines = 1); inner() }
            if (value.isNotEmpty()) IconBtn(Ic.x, "Clear", size = 17.dp, box = 40.dp, tint = s.muted) { onChange("") }
        }
    }
}

@Composable
fun Empty(title: String, text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) = Column(modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 44.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    if (title.isNotEmpty()) Txt(title, size = 19f, color = skin.bright, weight = FontWeight.Bold, align = TextAlign.Center)
    Txt(text, size = 15f, color = skin.muted, align = TextAlign.Center)
    action()
}

/** The bar at the top of a page you can go back from. */
@Composable
fun PageBar(title: String, close: Boolean = false, back: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit = {}) {
    val s = skin; val u = ui; val x = snap
    Row(Modifier.fillMaxWidth().height(if (s.id == "signal") 64.dp else 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box { IconBtn(if (close) Ic.x else Ic.back, if (close) "Close" else "Back", tint = s.bright, box = 48.dp) { if (back != null) back() else if (close) u.tab = Ui.HOME else u.back() }; if (close) Count(x.unread, Modifier.align(Alignment.BottomEnd).padding(end = 3.dp, bottom = 3.dp)) }
        Txt(title, Modifier.padding(start = if (s.flat) 3.dp else 15.dp).weight(1f), if (s.flat) 16f else if (s.id == "signal") 22f else 20f, s.bright, s.titleWeight, 1); end()
    }
}

/** The two colors behind somebody's profile. */
@Composable
fun profileColors(p: Wearer): List<Color> = Catalog.find(Catalog.THEME, p.theme)?.colors?.map { Color(it) } ?: listOf(skin.card, skin.deep)

@Composable
fun BannerOf(p: Wearer, modifier: Modifier, animate: Boolean = true) = if (p.banner.isEmpty() && p.bannerUrl.isEmpty()) Box(modifier.background(hue(p.hue))) else Banner(p.banner, p.bannerUrl, modifier, animate)

/** Your own status, with the name the menus use for it. */
fun statusName(s: String) = if (s == "offline") "Invisible" else app.nookdm.chat.engine.STATUS_NAME[s] ?: "Online"

@Composable
fun MeAvatar(size: Dp, modifier: Modifier = Modifier, status: Boolean = false, deco: Boolean = true, ring: Color = skin.deep, animate: Boolean = false) = snap.me.let { Avatar(it, size, modifier, if (status) it.status else "", deco = deco, ring = ring, animate = animate) }
