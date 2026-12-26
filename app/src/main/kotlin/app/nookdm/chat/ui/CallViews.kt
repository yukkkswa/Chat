package app.nookdm.chat.ui

import android.Manifest
import android.app.KeyguardManager
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Wearer
import app.nookdm.chat.engine.Ongoing
import app.nookdm.chat.engine.Stage
import app.nookdm.chat.engine.callName
import app.nookdm.chat.engine.watchIn
import kotlinx.coroutines.delay

private val Hang = Color(0xFFE5484D)
private val Take = Color(0xFF30A46C)

/** Minutes and seconds, and hours once there are any. */
fun clockOf(s: Int): String = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
/** How long a call took, in words. */
private fun long(s: Int): String {
    fun n(x: Int, w: String) = "$x $w" + if (x == 1) "" else "s"
    return when { s < 60 -> n(s.coerceAtLeast(1), "second"); s < 3600 -> n((s + 30) / 60, "minute"); else -> n(s / 3600, "hour") + if (s / 60 % 60 > 0) " " + n(s / 60 % 60, "minute") else "" }
}

// ============================================================ starting one
/** Asks for the microphone the first time a call needs it. Lives next to the screens, so any of them can start a call. */
@Composable
fun MicGate() {
    val u = ui; val context = LocalContext.current
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) then?.invoke() else u.say("Calls need the microphone. Allow it for Nook in Android's settings"); then = null }
    DisposableEffect(u) {
        u.withMic = { go -> if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) go() else { then = go; ask.launch(Manifest.permission.RECORD_AUDIO) } }
        onDispose { u.withMic = {} }
    }
}

fun Ui.call(p: Person) {
    val now = graph.calls.state.value?.takeIf { it.on }
    when {
        now?.friend == p.id -> graph.calls.small(false)
        now != null -> say("You're already on a call")
        p.blocked -> say("${p.shown} is blocked")
        graph.repo.keys.value.gemini.isBlank() -> { say("Calls need a Gemini key"); page("keys") }
        else -> withMic { graph.calls.call(p.id) }
    }
}

// ============================================================ the call itself
/** What every call screen is built from. */
private class CallBits(val c: Ongoing, val p: Person, val status: String, val mute: () -> Unit, val loud: () -> Unit, val end: () -> Unit, val take: () -> Unit, val shrink: () -> Unit, val chat: () -> Unit, val video: () -> Unit) {
    val rings get() = c.incoming && c.stage == Stage.RINGING
}

@Composable
private fun statusOf(c: Ongoing): String {
    val time by produceState(0, c.since, c.stage) { while (c.stage == Stage.LIVE) { val ms = System.currentTimeMillis() - c.since; value = (ms / 1000).toInt(); delay(1000 - ms % 1000) } }
    return when {
        c.stage == Stage.ENDED -> c.note.ifEmpty { if (c.since > 0) "Call ended" else if (c.incoming) "Call ended" else "Call cancelled" }
        c.weak -> "Reconnecting..."
        c.stage == Stage.LIVE -> clockOf(time)
        c.stage == Stage.CONNECTING -> "Connecting..."
        c.incoming -> if (skin.id == "signal") "Nook voice call" else "Incoming call"
        else -> if (skin.id == "discord") "Calling..." else "Ringing..."
    }
}

/** Covers everything while you look at a call. */
@Composable
fun CallScreen(c: Ongoing) {
    val u = ui; val s = skin; val p = snap.friend(c.friend) ?: return; val calls = u.graph.calls
    val activity = LocalActivity.current
    // Behind a locked screen only the call may be seen, so leaving it asks to unlock first.
    fun unlocked(go: () -> Unit) {
        val k = activity?.getSystemService(KeyguardManager::class.java)
        if (k == null || !k.isKeyguardLocked) go() else k.requestDismissKeyguard(activity, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = go() })
    }
    var picking by remember { mutableStateOf(false) }
    val b = CallBits(c, p, statusOf(c), { u.tick(); calls.mute() }, { u.tick(); calls.loud() }, { u.buzz(12); calls.hangUp(c.id) }, { u.withMic { calls.answer(c.id) } }, { unlocked { calls.small(true) } }, { unlocked { calls.small(true); u.open(p.id) } }, { unlocked { picking = true } })
    BackHandler { if (!c.on) calls.hangUp(c.id) else if (!b.rings) b.shrink() }
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    // Nothing underneath gets the taps that miss a button.
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {}) { when (s.id) { "signal" -> SignalCall(b); "telegram" -> TelegramCall(b); else -> DiscordCall(b) }
        if (picking && watchIn(s.id) && c.stage == Stage.LIVE) VideoPicker(p) { picking = false }
    }
}

/** A round button of a call. [on] means it is switched on, which turns it white in every one of these apps. */
@Composable
private fun Knob(icon: ImageVector, label: String, size: Dp, on: Boolean? = null, bg: Color, tint: Color = Color.White, shape: androidx.compose.ui.graphics.Shape = CircleShape, go: () -> Unit) {
    val back by animateColorAsState(if (on == true) Color.White else bg, label = "knob"); val front by animateColorAsState(if (on == true) Color(0xFF16171A) else tint, label = "icon")
    Box(Modifier.size(size).clip(shape).background(back).clickable(role = if (on == null) Role.Button else Role.Switch, onClick = go).semantics { contentDescription = label; if (on != null) stateDescription = if (on) "On" else "Off" }, Alignment.Center) { Icon(icon, null, Modifier.size(size * .44f), front) }
}

@Composable
private fun Fault(b: CallBits, modifier: Modifier = Modifier) {
    val u = ui
    if (b.c.broken) Row(modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(10.dp)) { if ("key" in b.c.note.lowercase()) Btn("API Keys", tone = Tone.SOFT) { u.graph.calls.hangUp(b.c.id); u.page("keys") }; Btn("Close", tone = Tone.SOFT) { b.end() } }
}

/** Discord: a tile for each of you with a green edge around whoever talks, and one bar of controls. */
@Composable
private fun DiscordCall(b: CallBits) {
    val c = b.c; val me = snap.me; val s = skin
    if (b.rings) {
        Column(Modifier.fillMaxSize().background(Color(0xFF0E0F13)).statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(.8f)); Pulse(b.p, 104.dp, true, Online)
            Spacer(Modifier.height(22.dp)); Name(b.p, size = 24f, weight = FontWeight.Bold); Txt(b.status, Modifier.padding(top = 4.dp), 15f, s.soft); Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 46.dp), Arrangement.SpaceEvenly) { Knob(Ic.phoneDown, "Decline", 68.dp, bg = Hang, go = b.end); Knob(Ic.phone, "Answer", 68.dp, bg = Take, go = b.take) }
        }
        return
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Knob(Ic.down2, "Minimize", 38.dp, bg = Color(0xFF1C1D21), go = b.shrink)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Name(b.p, size = 16f, weight = FontWeight.SemiBold); Txt(b.status, size = 12.5f, color = if (c.stage == Stage.LIVE && !c.weak) Online else s.muted, lines = 2) }
            Knob(Ic.sound, "Speaker", 38.dp, c.loud, Color(0xFF1C1D21), go = b.loud)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp), Arrangement.spacedBy(9.dp)) {
            if (c.film != null) {
                Spacer(Modifier.weight(1f)); key(c.film.id) { Screening(c, c.film, b.p) }
                Row(Modifier.fillMaxWidth().height(132.dp), Arrangement.spacedBy(9.dp)) { Tile(b.p, b.p.shown, c.theirs, false, false, Modifier.weight(1f).fillMaxHeight(), 58.dp); Tile(me, me.name, c.mine, c.muted, false, Modifier.weight(1f).fillMaxHeight(), 58.dp) }
                Spacer(Modifier.weight(1f))
            } else { Tile(b.p, b.p.shown, c.theirs, false, c.stage != Stage.LIVE, Modifier.weight(1f)); Tile(me, me.name, c.mine, c.muted, false, Modifier.weight(1f)) }
        }
        Fault(b, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 22.dp))
        if (c.broken) return@Column
        val square = RoundedCornerShape(18.dp); val grey = Color(0xFF2A2B31)
        Row(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF151619)).padding(10.dp), Arrangement.spacedBy(12.dp)) {
            Knob(if (c.muted) Ic.micOff else Ic.mic, "Mute", 56.dp, c.muted, grey, shape = square, go = b.mute); if (c.stage == Stage.LIVE) Knob(Ic.watch, "Watch Together", 56.dp, bg = grey, shape = square, go = b.video); Knob(Ic.msgFill, "Open the chat", 56.dp, bg = grey, shape = square, go = b.chat); Knob(Ic.phoneDown, "Disconnect", 56.dp, bg = Hang, shape = square, go = b.end)
        }
    }
}

@Composable
private fun Tile(p: Wearer, name: String, talks: Boolean, muted: Boolean, faint: Boolean, modifier: Modifier, face: Dp = 92.dp) {
    val shape = RoundedCornerShape(18.dp); val edge by animateColorAsState(if (talks) Online else Color.Transparent, tween(120), label = "edge")
    Box(modifier.fillMaxWidth().clip(shape).background(lerp(hue(p.hue), Color.Black, if (faint) .82f else .62f)).border(3.dp, edge, shape), Alignment.Center) {
        Box(Modifier.graphicsLayer { alpha = if (faint) .55f else 1f }.padding(26.dp)) { Avatar(p, face, ring = Color.Transparent, animate = true) }
        Row(Modifier.align(Alignment.BottomStart).padding(11.dp).background(Color.Black.copy(alpha = .55f), RoundedCornerShape(9.dp)).padding(horizontal = 9.dp, vertical = 5.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (muted) Icon(Ic.micOff, "Muted", Modifier.size(14.dp), Hang); Txt(name, size = 13f, color = Color.White, weight = FontWeight.SemiBold, lines = 1) }
    }
}

/** Signal: quiet and dark in the color of their picture, everything round and at the bottom. */
@Composable
private fun SignalCall(b: CallBits) {
    val c = b.c; val tint = hue(b.p.hue); val grey = Color.White.copy(alpha = .16f)
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(tint, Color(0xFF1B1C20), .72f), Color(0xFF1B1C20), Color(0xFF121316)))).statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { if (!b.rings) IconBtn(Ic.down2, "Minimize", tint = Color.White, box = 48.dp) { b.shrink() } }
        Spacer(Modifier.height(34.dp)); Avatar(b.p, 112.dp, ring = Color.Transparent, deco = false); Spacer(Modifier.height(18.dp))
        Name(b.p, Modifier.padding(horizontal = 30.dp), size = 28f, weight = FontWeight.Normal, align = TextAlign.Center); Txt(b.status, Modifier.padding(start = 30.dp, end = 30.dp, top = 5.dp), 15.5f, Color.White.copy(alpha = .8f), align = TextAlign.Center)
        if (c.theirs) Row(Modifier.padding(top = 16.dp).height(20.dp)) { Bars() }
        Spacer(Modifier.weight(1f)); Fault(b, Modifier.padding(bottom = 46.dp)); if (c.broken) return@Column
        if (c.muted && c.on) Txt("Your microphone is off", Modifier.background(Color.Black.copy(alpha = .4f), CircleShape).padding(horizontal = 14.dp, vertical = 7.dp), 13.5f, Color.White)
        if (b.rings) Row(Modifier.fillMaxWidth().padding(bottom = 40.dp), Arrangement.SpaceEvenly) { Under("Decline") { Knob(Ic.phoneDown, "Decline", 72.dp, bg = Hang, go = b.end) }; Under("Answer") { Knob(Ic.phone, "Answer", 72.dp, bg = Take, go = b.take) } }
        else Row(Modifier.padding(top = 18.dp, bottom = 34.dp), Arrangement.spacedBy(22.dp)) { Knob(Ic.sound, "Speaker", 58.dp, c.loud, grey, go = b.loud); Knob(if (c.muted) Ic.micOff else Ic.mic, "Mute", 58.dp, c.muted, grey, go = b.mute); Knob(Ic.msg, "Open the chat", 58.dp, bg = grey, go = b.chat); Knob(Ic.phoneDown, "Hang up", 58.dp, bg = Hang, go = b.end) }
    }
}

@Composable
private fun Bars() { val motion = LocalMotion.current; val t = rememberInfiniteTransition(label = "bars"); Row(Modifier.fillMaxHeight(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { for (i in 0..2) { val h by t.animateFloat(.35f, 1f, infiniteRepeatable(tween(260 + i * 90, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), "bar"); Box(Modifier.width(4.dp).fillMaxHeight(if (motion) h else .7f).background(Color.White, CircleShape)) } } }

@Composable
private fun Under(label: String, content: @Composable () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) { content(); Txt(label, size = 13f, color = Color.White, lines = 1) }

/** Telegram: a soft gradient that turns from violet to green once they pick up, and words under every button. */
@Composable
private fun TelegramCall(b: CallBits) {
    val c = b.c; val live = c.stage == Stage.LIVE && !c.weak
    val top by animateColorAsState(if (!c.on) Color(0xFF39424E) else if (live) Color(0xFF3C9C8F) else Color(0xFF5295D6), tween(900), label = "top"); val low by animateColorAsState(if (!c.on) Color(0xFF20262E) else if (live) Color(0xFF2E7F55) else Color(0xFF7261DA), tween(900), label = "low")
    val glass = Color.White.copy(alpha = .22f)
    Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(top, low))).statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { if (!b.rings) IconBtn(Ic.back, "Minimize", tint = Color.White, box = 48.dp) { b.shrink() } }
        Spacer(Modifier.height(46.dp)); Pulse(b.p, 132.dp, c.on && (c.theirs || c.stage != Stage.LIVE), Color.White); Spacer(Modifier.height(30.dp))
        Name(b.p, Modifier.padding(horizontal = 30.dp), size = 28f, weight = FontWeight.Normal, color = Color.White, align = TextAlign.Center); Txt(b.status, Modifier.padding(start = 30.dp, end = 30.dp, top = 6.dp), 16f, Color.White, align = TextAlign.Center)
        Spacer(Modifier.weight(1f)); Fault(b, Modifier.padding(bottom = 46.dp)); if (c.broken) return@Column
        if (c.muted && c.on) Txt("Your microphone is off", Modifier.background(Color.Black.copy(alpha = .2f), CircleShape).padding(horizontal = 14.dp, vertical = 7.dp), 14f, Color.White)
        if (b.rings) Row(Modifier.fillMaxWidth().padding(bottom = 44.dp), Arrangement.SpaceEvenly) { Under("Decline") { Knob(Ic.phoneDown, "Decline", 66.dp, bg = Hang, go = b.end) }; Under("Accept") { Knob(Ic.phone, "Accept", 66.dp, bg = Take, go = b.take) } }
        else Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 40.dp), Arrangement.SpaceEvenly) { Under("Speaker") { Knob(Ic.sound, "Speaker", 56.dp, c.loud, glass, go = b.loud) }; Under("Chat") { Knob(Ic.msg, "Open the chat", 56.dp, bg = glass, go = b.chat) }; Under(if (c.muted) "Unmute" else "Mute") { Knob(if (c.muted) Ic.micOff else Ic.mic, "Mute", 56.dp, c.muted, glass, go = b.mute) }; Under("End Call") { Knob(Ic.phoneDown, "End Call", 56.dp, bg = Hang, go = b.end) } }
    }
}

/** Rings that spread from the picture while it rings or they talk. */
@Composable
private fun Pulse(p: Person, size: Dp, on: Boolean, color: Color) {
    val motion = LocalMotion.current; val t = rememberInfiniteTransition(label = "pulse"); val x by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), "ring"); val show by animateFloatAsState(if (on) 1f else 0f, tween(350), label = "show")
    Box(Modifier.drawBehind { val r = size.toPx() / 2; if (show > 0) for (i in 0..1) { val at = if (motion) (x + i / 2f) % 1f else .35f + i * .3f; drawCircle(color.copy(alpha = .22f * (1 - at) * show), r * (1f + at * .55f)) } }, Alignment.Center) { Avatar(p, size, ring = Color.Transparent, deco = false) }
}

/** What is left of a call while you do something else. A tap goes back to it. */
@Composable
fun CallStrip(c: Ongoing) {
    val u = ui; val s = skin; val p = snap.friend(c.friend) ?: return; val calls = u.graph.calls; val status = statusOf(c)
    val back = when (s.id) { "discord" -> Modifier.background(Color(0xFF14532D)); "telegram" -> Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF3C9C8F), Color(0xFF2E7F55)))); else -> Modifier.background(Color(0xFF2A6B4B)) }
    Row(Modifier.fillMaxWidth().then(back).clickable(onClickLabel = "Back to the call") { calls.small(false) }.statusBarsPadding().height(40.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(if (c.muted) Ic.micOff else Ic.mic, if (c.muted) "Unmute" else "Mute", tint = Color.White, size = 19.dp, box = 38.dp) { calls.mute() }
        Txt(when (s.id) { "discord" -> "${p.shown} • $status"; "telegram" -> "${p.shown}  $status"; else -> "Return to call • $status" }, Modifier.weight(1f), 14.5f, Color.White, FontWeight.SemiBold, 1, align = TextAlign.Center)
        IconBtn(Ic.phoneDown, "Hang up", tint = Color.White, size = 19.dp, box = 38.dp) { calls.hangUp(c.id) }
    }
}

// ============================================================ what a call leaves behind
private fun lost(m: Message) = !m.mine && m.media?.kind == Media.MISSED

/** Discord and Signal write a call into the chat like something that happened, not like a message. */
@Composable
fun CallLine(m: Message) {
    val s = skin; val u = ui; val x = snap; val med = m.media ?: return; val p = x.friend(m.chatId); val red = lost(m)
    val hold = Modifier.combinedClickable(onLongClickLabel = "Options", onLongClick = { u.buzz(12); u.show(Sheet.Menu("", listOf(Option(Ic.trash, "Delete", danger = true) { u.delete(m) }))) }) { if (p != null && s.flat) u.call(p) }
    if (s.flat) Row(Modifier.fillMaxWidth().then(hold).padding(start = 22.dp, end = 14.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(21.dp), Alignment.CenterVertically) {
        Icon(if (red) Ic.phoneDown else Ic.phone, null, Modifier.size(17.dp), if (red) Danger else if (med.kind == Media.TALKED) Online else s.muted)
        val who = if (m.mine) "**You**" else "**${x.name(m.sender)}**"
        Column(Modifier.weight(1f)) { Txt(if (med.kind == Media.TALKED) "$who started a call that lasted ${long(med.w)}." else if (red) "You missed a call from $who." else "$who started a call.", size = 14.5f, color = s.soft, rich = true); Txt(Clock.stamp(m.ts, x.now), size = 11.5f, color = s.muted) }
    } else Column(Modifier.fillMaxWidth().then(hold).padding(horizontal = 30.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { val tone = if (red) Danger else s.muted; Icon(if (red) Ic.callMissed else if (m.mine) Ic.callOut else Ic.callIn, null, Modifier.size(16.dp), tone); Txt("${signalName(m)} • ${Clock.time(m.ts)}", size = 13.5f, color = tone) }
        if (red && p != null) Txt("Call back", Modifier.clip(CircleShape).background(s.input).clickable(role = Role.Button) { u.call(p) }.padding(horizontal = 16.dp, vertical = 7.dp), 13.5f, s.bright, FontWeight.Medium)
    }
}
private fun signalName(m: Message) = when (m.media?.kind) { Media.TALKED -> if (m.mine) "Outgoing voice call" else "Incoming voice call"; Media.DECLINED -> if (m.mine) "Unanswered voice call" else "You declined a voice call"; else -> if (m.mine) "Unanswered voice call" else "Missed voice call" }

/** Telegram puts a call in a bubble, with an arrow for which way it went. */
@Composable
fun CallBubble(m: Message, med: Media, fg: Color) {
    val u = ui; val p = snap.friend(m.chatId); val red = med.kind != Media.TALKED
    Row(Modifier.width(212.dp).clickable(onClickLabel = "Call") { if (p != null) u.call(p) }.padding(vertical = 3.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Txt(when (med.kind) { Media.TALKED -> if (m.mine) "Outgoing Call" else "Incoming Call"; Media.DECLINED -> "Declined Call"; else -> if (m.mine) "Cancelled Call" else "Missed Call" }, size = 15.5f, color = fg, weight = FontWeight.Medium, lines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (m.mine) Ic.callOut else Ic.callIn, null, Modifier.size(14.dp), if (red) Color(0xFFFF7B7B) else Color(0xFF7BE07B)); Txt(Clock.time(m.ts) + if (med.w > 0) ", ${long(med.w)}" else "", size = 13.5f, color = fg.copy(alpha = .72f), lines = 1) }
        }
        Icon(Ic.phone, null, Modifier.size(24.dp), if (m.mine) fg else skin.link)
    }
}

// ============================================================ the list of calls
/** Signal has a tab for them, Telegram a page in its settings, and Discord doesn't list them. */
@Composable
fun CallList(modifier: Modifier = Modifier, bottom: PaddingValues = endSpace) {
    val s = skin; val u = ui; val x = snap; val state = rememberLazyListState(); val signal = s.id == "signal"
    if (signal) LaunchedEffect(state.canScrollBackward) { u.lifted = state.canScrollBackward }
    val all by remember(x.device.session) { u.graph.repo.calls() }.collectAsStateWithLifecycle(null)
    val list = all?.filter { x.friend(it.chatId) != null } ?: return
    if (list.isEmpty()) { Empty("No calls yet", "Tap the phone next to a friend's name to call them."); return }
    LazyColumn(modifier.fillMaxSize(), state, contentPadding = bottom) {
        items(list, { it.id }) { m ->
            val p = x.friend(m.chatId) ?: return@items; val red = lost(m)
            Row(Modifier.fillMaxWidth().clickable { u.open(p.id) }.padding(start = if (signal) 23.dp else 14.dp, end = 8.dp).heightIn(min = if (signal) 74.dp else 62.dp), Arrangement.spacedBy(if (signal) 18.dp else 13.dp), Alignment.CenterVertically) {
                Avatar(p, if (signal) 46.dp else 44.dp, deco = false)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Txt(p.shown, size = 16.5f, color = if (red) Danger else s.bright, lines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (red) Ic.callMissed else if (m.mine) Ic.callOut else Ic.callIn, null, Modifier.size(15.dp), if (red) Danger else s.muted); Txt((if (signal) (if (red) "Missed" else if (m.mine) "Outgoing" else "Incoming") + " • ${Clock.stamp(m.ts, x.now)}" else callName(m).removeSuffix(" call") + if (m.media!!.w > 0) " (${long(m.media.w)})" else ""), size = 14f, color = s.muted, lines = 1) }
                }
                if (!signal) Txt(Clock.row(m.ts, x.now, s.id), size = 13f, color = s.muted)
                IconBtn(Ic.phone, "Call ${p.shown}", tint = if (signal) s.bright else s.link) { u.call(p) }
            }
        }
    }
}

/** Signal's button on the calls tab: pick somebody and it rings. */
@Composable
fun NewCall(modifier: Modifier) {
    val s = skin; val u = ui; val x = snap
    Box(modifier.padding(15.dp).shadow(4.dp, RoundedCornerShape(17.dp)).background(s.button).clickable(onClickLabel = "New call") { val f = x.friends.filter { !it.blocked }.sortedBy { it.shown.lowercase() }; if (f.isEmpty()) u.say("You need a friend first") else u.show(Sheet.Menu("New call", f.map { p -> Option(Ic.phone, p.shown) { u.call(p) } })) }.size(52.dp), Alignment.Center) { Icon(Ic.phoneAdd, "New call", Modifier.size(23.dp), s.bright) }
}
