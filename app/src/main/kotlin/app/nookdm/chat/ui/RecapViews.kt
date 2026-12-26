package app.nookdm.chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nookdm.chat.engine.Recap
import app.nookdm.chat.engine.recapYear
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// None of the three apps would look back at a year in the same way, so each gets its own: Discord is loud and crooked,
// Signal is calm and flat, Telegram puts everything on glass.

private class Look(val papers: List<Brush>, val heavy: FontWeight, val big: Float, val align: Alignment.Horizontal, val card: Color, val shape: Shape, val edge: Color, val tilt: Float) { val text get() = if (align == Alignment.Start) TextAlign.Start else TextAlign.Center }
private fun mix(vararg c: Long) = Brush.linearGradient(c.map { Color(it) })
private fun lookOf(theme: String) = when (theme) {
    "signal" -> Look(listOf(0xFF2C3FA8, 0xFF3A2F78, 0xFF1F5A6B, 0xFF5A2F5E, 0xFF22405F).map { mix(it, it) }, FontWeight.Medium, 60f, Alignment.CenterHorizontally, Color.White.copy(alpha = .1f), RoundedCornerShape(22.dp), Color.Transparent, 0f)
    "telegram" -> Look(listOf(mix(0xFF3E8ED0, 0xFF6B5BD2), mix(0xFF2D8C86, 0xFF2F6FB5), mix(0xFFB4568C, 0xFF6350BE), mix(0xFFC2743F, 0xFFA84672), mix(0xFF3F7BC9, 0xFF2B9A84)), FontWeight.Bold, 62f, Alignment.CenterHorizontally, Color.White.copy(alpha = .16f), RoundedCornerShape(26.dp), Color.White.copy(alpha = .22f), 0f)
    else -> Look(listOf(mix(0xFF5865F2, 0xFF3B2BD1), mix(0xFFE0398B, 0xFF8A1FB0), mix(0xFF0E9C6A, 0xFF0B5D8F), mix(0xFFEA6A2C, 0xFFC2255C), mix(0xFF7A3CF0, 0xFF2D1B8F)), FontWeight.ExtraBold, 76f, Alignment.Start, Color.Black.copy(alpha = .28f), RoundedCornerShape(16.dp), Color.Transparent, -2.5f)
}
private val DAY_NAME = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)
private fun num(n: Int) = "%,d".format(Locale.US, n)

/** Opens the look back at [year]. */
fun Ui.recap(year: Int) = show(Sheet.Recap(year))

@Composable
fun RecapScreen(year: Int, close: () -> Unit) {
    val u = ui; val s = skin; val x = snap; val look = remember(s.id) { lookOf(s.id) }; val motion = LocalMotion.current
    val r by produceState<Recap?>(null, year) { value = u.graph.repo.recap(year) }
    var at by remember { mutableIntStateOf(0) }
    BackHandler { if (at > 0) at-- else close() }
    val got = r
    LaunchedEffect(got) { if (got != null) u.graph.recapSeen(got) }
    val pages = remember(got) { if (got == null || !got.enough) listOf("open") else buildList { add("open"); add("count"); if (got.top.isNotEmpty()) add("top"); if (got.emoji.isNotEmpty() || got.word != null) add("words"); add("clock"); if (got.calls > 0) add("calls"); add("end") } }
    fun next() { if (at < pages.lastIndex) at++ else close() }
    Box(Modifier.fillMaxSize().background(look.papers[at % look.papers.size])
        .pointerInput(pages) { detectTapGestures { if (it.x < size.width * .3f) { if (at > 0) at-- } else next() } }
        .semantics { contentDescription = "Your $year, page ${at + 1} of ${pages.size}"; onClick("Next") { next(); true } }) {
        if (got != null) AnimatedContent(pages[at.coerceAtMost(pages.lastIndex)], transitionSpec = { if (motion) (fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 14 }) togetherWith fadeOut(tween(140)) else fadeIn(tween(0)) togetherWith fadeOut(tween(0)) }, label = "page") { page ->
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 26.dp, end = 26.dp, top = 70.dp, bottom = 40.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), look.align) {
                Page(page, got, look, x, close)
            }
        }
        Column(Modifier.statusBarsPadding().padding(start = 14.dp, end = 6.dp, top = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), Arrangement.spacedBy(4.dp)) { for (i in pages.indices) Box(Modifier.weight(1f).height(3.dp).background(Color.White.copy(alpha = if (i <= at) 1f else .3f), CircleShape)) }
            Row(Modifier.fillMaxWidth(), Arrangement.End) { IconBtn(Ic.x, "Close", tint = Color.White, box = 44.dp, onClick = close) }
        }
    }
}

@Composable private fun Small(t: String, l: Look) = Txt(t, size = 18f, color = Color.White.copy(alpha = .86f), weight = FontWeight.Medium, align = l.text)
@Composable private fun Head(t: String, l: Look, size: Float = 34f) = Txt(t, Modifier.graphicsLayer { rotationZ = l.tilt }, size, Color.White, l.heavy, align = l.text)
@Composable private fun Number(n: Int, l: Look) {
    val motion = LocalMotion.current; val run = remember { Animatable(if (motion) 0f else 1f) }; LaunchedEffect(Unit) { run.animateTo(1f, tween(900)) }
    Txt(num((n * run.value).toInt()), Modifier.graphicsLayer { rotationZ = l.tilt }, if (n >= 100_000) l.big * .72f else l.big, Color.White, l.heavy, 1, l.text)
}
@Composable private fun Box2(l: Look, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().clip(l.shape).background(l.card).border(1.dp, l.edge, l.shape).padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), content = content)
@Composable private fun Line(label: String, value: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(label, Modifier.weight(1f), 15.5f, Color.White.copy(alpha = .8f)); Txt(value, size = 16.5f, color = Color.White, weight = FontWeight.Bold, lines = 1) }

@Composable
private fun Page(page: String, r: Recap, l: Look, x: Snap, close: () -> Unit) {
    val name = { id: String -> x.people[id]?.shown ?: x.groups[id]?.name ?: "someone" }
    when (page) {
        "open" -> {
            MeAvatar(96.dp, animate = true, ring = Color.Transparent); Spacer(Modifier.height(4.dp))
            Head(if (l.tilt != 0f) "Your\n${r.year}" else "Your ${r.year}", l, if (l.tilt != 0f) 64f else 46f)
            Small(if (r.enough) "Here's who you talked to, and how much. Tap to go on." else "There isn't enough to look back on yet. Write with your friends a little more and come back.", l)
        }
        "count" -> {
            Small("In ${r.year} you sent", l); Number(r.sent, l); Head(if (r.sent == 1) "message" else "messages", l)
            Box2(l) { Line("You got back", num(r.got)); Line("Days you were here", num(r.days)); if (r.met > 0) Line("New friends", num(r.met)) }
            if (r.best != null) Small("${r.best.first.format(DAY_NAME)} was your busiest day, with ${num(r.best.second)} sent.", l)
        }
        "top" -> {
            val (id, n) = r.top.first(); val p = x.people[id]
            Small("You talked the most with", l); Avatar(p, 124.dp, ring = Color.Transparent, animate = true); Head(name(id), l, 40f); Small("${num(n)} messages between you", l)
            if (r.top.size > 1) Box2(l) { r.top.drop(1).forEachIndexed { i, (who, k) -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Txt("${i + 2}", Modifier.width(16.dp), 15f, Color.White.copy(alpha = .7f), FontWeight.Bold); Avatar(x.people[who], 34.dp, deco = false, ring = Color.Transparent); Txt(name(who), Modifier.weight(1f), 16f, Color.White, FontWeight.SemiBold, 1); Txt(num(k), size = 15f, color = Color.White.copy(alpha = .8f)) } } }
        }
        "words" -> {
            r.emoji.firstOrNull()?.let { (e, n) -> Small("Your emoji of the year", l); Twemoji(e, 118.dp, true); Head("$n ${if (n == 1) "time" else "times"}", l) }
            if (r.emoji.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { for ((e, n) in r.emoji.drop(1)) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) { Twemoji(e, 40.dp, true); Txt(num(n), size = 14f, color = Color.White.copy(alpha = .8f)) } }
            r.word?.let { (w, n) -> Box2(l) { Txt("The word you couldn't stop using", size = 15f, color = Color.White.copy(alpha = .8f)); Txt(w, size = 27f, color = Color.White, weight = l.heavy, lines = 1); Txt("$n times", size = 15f, color = Color.White.copy(alpha = .8f)) } }
        }
        "clock" -> {
            val late = r.late
            if (late != null) { Small("Your latest night", l); Head(Clock.time(late.first.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()), l, l.big * .8f); Small("On ${late.first.format(DAY_NAME)} you were still up, writing with ${name(late.second)}.", l) }
            else { Head("You went to bed on time", l); Small("Not one message between midnight and six. Impressive.", l) }
            Box2(l) { Line("You write the most around", LocalTime.of(r.hour, 0).format(DateTimeFormatter.ofPattern("h a", Locale.US))); if (r.voices > 0) Line("Voice messages you got", num(r.voices)) }
        }
        "calls" -> {
            Small("You were on the phone for", l); Number(r.minutes.coerceAtLeast(1), l); Head(if (r.minutes <= 1) "minute" else "minutes", l)
            Box2(l) { Line("Calls", num(r.calls)); r.longest?.let { (who, s) -> Line("Longest, with ${name(who)}", clockOf(s)) }; if (r.films > 0) Line("Videos you watched together", num(r.films)) }
        }
        else -> {
            Head("That was ${r.year}", l, 40f)
            Box2(l) {
                Line("Messages sent", num(r.sent)); Line("Days you were here", num(r.days)); r.top.firstOrNull()?.let { Line("Top friend", name(it.first)) }; if (r.calls > 0) Line("Minutes on calls", num(r.minutes.coerceAtLeast(1)))
                r.emoji.firstOrNull()?.let { Row(verticalAlignment = Alignment.CenterVertically) { Txt("Top emoji", Modifier.weight(1f), 15.5f, Color.White.copy(alpha = .8f)); Twemoji(it.first, 24.dp) } }
            }
            Small("Counted on this phone, from the chats that are still here.", l)
            Btn("Done", tone = Tone.SOFT, onClick = close)
        }
    }
}

/** The year to offer right now, or null. Counts again when a message arrives. */
@Composable
fun recapReady(): Int? {
    val x = snap; val u = ui; val year = recapYear(x.now)
    val ready by produceState(false, year, x.device.session, x.lasts) { value = year != null && u.graph.repo.hasYear(year) }
    return year?.takeIf { ready && x.prefs.recap < it }
}

/** A note above the chats, once a year. Every app has its own way of telling you something. */
@Composable
fun RecapNote(year: Int) {
    val s = skin; val u = ui; val away = { u.model.run { u.graph.repo.editPrefs { it.copy(recap = year) } } }; val go = { u.recap(year) }
    when (s.id) {
        "signal" -> Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(s.card).padding(start = 18.dp, end = 10.dp, top = 15.dp, bottom = 5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(15.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(44.dp).background(Color(0xFF2C3FA8), CircleShape), Alignment.Center) { Icon(Ic.spark, null, Modifier.size(23.dp), Color.White) }; Column(Modifier.weight(1f)) { Txt("Your $year is ready", size = 16.5f, color = s.bright); Txt("See who you talked to most.", size = 14.5f, color = s.muted) } }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.End) { for ((t, f) in listOf("Not now" to away, "Open" to go)) Txt(t, Modifier.clip(CircleShape).clickable { f() }.padding(horizontal = 16.dp, vertical = 11.dp), 15f, s.link, FontWeight.Medium) }
        }
        "telegram" -> Row(Modifier.fillMaxWidth().clickable(onClick = go).background(s.card.copy(alpha = .6f)).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt("Your $year is ready 🎉", size = 15f, color = s.bright, weight = FontWeight.SemiBold, lines = 1); Txt("Tap to look back at your chats.", size = 14f, color = s.muted, lines = 1) }; IconBtn(Ic.x, "Not now", tint = s.muted, size = 18.dp, box = 44.dp) { away() } }
        else -> Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(14.dp)).background(mix(0xFF5865F2, 0xFFB03BD8)).clickable(onClick = go).padding(start = 15.dp, end = 3.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt("Your $year is here", size = 17f, color = Color.White, weight = FontWeight.ExtraBold, lines = 1); Txt("Top friend, latest night and more", size = 13.5f, color = Color.White.copy(alpha = .85f), lines = 1) }; IconBtn(Ic.x, "Not now", tint = Color.White, size = 18.dp, box = 42.dp) { away() } }
    }
}
