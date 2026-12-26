package app.nookdm.chat.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nookdm.chat.data.TIERS
import app.nookdm.chat.data.TIER_XP
import app.nookdm.chat.engine.Call
import app.nookdm.chat.engine.CallPhase
import app.nookdm.chat.engine.CallState
import app.nookdm.chat.engine.Dev
import app.nookdm.chat.engine.Force
import app.nookdm.chat.engine.Scene
import app.nookdm.chat.engine.Life
import app.nookdm.chat.engine.Talk
import app.nookdm.chat.engine.tierOf
import kotlin.math.roundToInt

/** Everything here lives in [Dev] and is gone when the app closes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DevPage() {
    val s = skin; val u = ui; val x = snap; val g = u.graph; val d by Dev.state.collectAsState()
    if (!d.on) { Empty("Developer Mode is off", "Tap the version in App Info ten times to turn it on."); return }
    var who by rememberSaveable { mutableStateOf("") }
    val f = x.friend(who) ?: x.friends.maxByOrNull { x.lasts[it.id]?.ts ?: 0 }
    /** Runs a trigger and says how it went. */
    fun act(work: suspend () -> String) = u.model.run { u.say(try { work() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { e.message ?: "That didn't work" }) }
    @Composable fun Chips(content: @Composable () -> Unit) = FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { content() }
    Pad { Txt("These are for testing. They break the rules friends normally live by, and all of them end when you close Nook.", size = 13.5f, color = s.muted) }

    Label("Reply speed")
    Chips { for ((v, n) in listOf(1 to "Normal", 5 to "5x", 10 to "10x", 0 to "Instant")) Chip(n, d.speed == v) { Dev.edit { it.copy(speed = v) } } }
    Card {
        SwitchItem(Ic.msg, "Skip typing and hesitation", "Replies show up as soon as Gemini has written them", d.noTyping) { v -> Dev.edit { it.copy(noTyping = v) } }; Gap()
        SwitchItem(Ic.eyeRead, "Never left on read", on = d.noLeftOnRead) { v -> Dev.edit { it.copy(noLeftOnRead = v) } }; Gap()
        SwitchItem(Ic.clock, "Ignore sleep and offline", "Everyone is awake and answers", d.awake) { v -> Dev.edit { it.copy(awake = v) } }
    }

    Label("While Nook is closed")
    Chips { for ((v, n) in listOf(1 to "Normal", 5 to "5x more texts", 20 to "20x more texts")) Chip(n, d.boost == v) { Dev.edit { it.copy(boost = v) } } }
    Card { Item(Ic.play, "Trigger background worker now", "Android runs it within a few seconds", onClick = { g.runWorker(); u.say("The worker is on its way") }) }

    Label("People")
    Card {
        Item(Ic.useradd, "Incoming friend request", onClick = { act { "${g.social.forceRequest().name} sent you a request" } }); Gap()
        Item(Ic.check, "Accept a request I sent", onClick = { act { g.social.forceAccept()?.let { "${it.name} accepted" } ?: "You have no request waiting. Send one first" } }); Gap()
        Item(Ic.users, "Group invite from a friend", onClick = { act { g.social.forceGroup()?.let { "You're in ${it.name}" } ?: "This needs at least two friends" } }); Gap()
        Item(Ic.msg, "Drama between mutual friends", onClick = { act { if (g.social.forceDrama() != null) "Something happened. Somebody will tell you" else "This needs at least two friends" } })
    }

    if (f != null) {
        Label("One friend")
        Pad { Pick("Who", f.shown) { x.friends.map { p -> Option(if (p.id == f.id) Ic.check else Ic.face, p.shown) { who = p.id } } } }
        Chips { for (e in Force.entries.filter { it.theme.isEmpty() || it.theme == x.settings.theme }) Chip(e.label) { if (f.blocked) u.say("${f.shown} is blocked")
            else if (e == Force.CALL) (if (g.repo.keys.value.gemini.isBlank()) u.say("Calls need a Gemini key") else u.withMic { g.calls.ring(f.id) })
            else if (e == Force.STORY) act { if (g.stories.force(f.id)) "${f.shown} posted a story" else "Discord has no stories. Try this in Signal or Telegram" }
            else if (e == Force.LOOK) act { g.social.forceLook(f.id) }
            else if (e == Force.POLL && x.settings.theme != "discord" && x.groups.values.none { f.id in it.members }) u.say("In this theme polls need a group with ${f.shown} in it")
            else if (e == Force.SIDE && x.groups.values.none { f.id in it.members }) u.say("This needs a group with ${f.shown} in it")
            else if (e == Force.ONCE && !g.photos.ready) u.say("This needs a Pexels or Unsplash key in Settings")
            else if (e == Force.ROUND && !g.photos.films) u.say("This needs a Pexels key in Settings")
            else { g.engine.force(f.id, e); u.say("${f.shown}: ${e.label}") } } }
        Pad { Txt("What's going on in their life. Tap again to end it.", size = 13.5f, color = s.muted) }
        Chips { for (e in Scene.entries) Chip(e.label, e in d.scenes[f.id].orEmpty()) { if (e == Scene.FEUD && x.mutuals(f).isEmpty()) u.say("${f.shown} doesn't know any of your other friends yet") else Dev.toggle(f.id, e) } }
        val tier = tierOf(f.xp)
        fun move(by: Int) = act { val t = (tier + by).coerceIn(0, TIERS.lastIndex); g.repo.editPerson(f.id) { it.copy(xp = TIER_XP[t]) }; "${f.shown}: ${TIERS[t]}" }
        Card { Item(Ic.users, "Relationship", "${TIERS[tier]}, ${f.xp} points") { Btn("Down", tone = Tone.SOFT, small = true, enabled = tier > 0) { move(-1) }; Btn("Up", tone = Tone.SOFT, small = true, enabled = tier < TIERS.lastIndex) { move(1) } } }
        val colors = SliderDefaults.colors(s.accent, s.accent, s.accent, s.hover, s.hover)
        val mood = d.mood[f.id]; val energy = d.energy[f.id]
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Txt("Mood: ${mood?.let { "${it.roundToInt()} of 100" } ?: "their own"}", size = 14f, color = s.soft)
            Slider((mood ?: Life.mood(f, x.now)).toFloat(), { v -> Dev.edit { it.copy(mood = it.mood + (f.id to v.toDouble())) } }, valueRange = 0f..100f, colors = colors)
            Txt("Energy: ${energy?.let { "$it of 100" } ?: "their own"}", size = 14f, color = s.soft)
            Slider((energy ?: Life.energy(f, x.now)).toFloat(), { v -> Dev.edit { it.copy(energy = it.energy + (f.id to v.roundToInt())) } }, valueRange = 0f..100f, colors = colors)
            if (mood != null || energy != null) Btn("Back to their own", tone = Tone.SOFT, small = true) { Dev.edit { it.copy(mood = it.mood - f.id, energy = it.energy - f.id) } }
        }
    }

    if (f != null) {
        Label("Calls")
        val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) u.show(Sheet.TestCall(f.id)) else u.say("Allow the microphone for Nook in Android's settings") }
        val context = LocalContext.current
        Card { Item(Ic.sound, "Test call with ${f.shown}", "Talks out loud. Your voice goes to Google while it lasts", onClick = { if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) u.show(Sheet.TestCall(f.id)) else mic.launch(Manifest.permission.RECORD_AUDIO) }) }
    }

    Label("App")
    Card {
        Item(Ic.spark, "Show What's New", onClick = { u.show(Sheet.WhatsNew) }); Gap()
        Item(Ic.clock, "Look back at this year", "Outside the season too", onClick = { u.recap(java.time.LocalDate.now().year) }); Gap()
        Item(Ic.box, "Back up now", "To Documents/Nook/nook-backup.json", onClick = { act { if (!g.repo.device.value.autosave) "Turn on the automatic backup in Data & Backup first" else if (g.backup.write()) "Saved" else "Nothing was saved" } })
    }

    Label("Last Gemini requests")
    if (d.calls.isEmpty()) Pad { Txt("Nothing yet. Requests show up here from now on. Your API key is never part of them.", size = 13.5f, color = s.muted) }
    else Card { d.calls.forEachIndexed { i, c -> if (i > 0) Gap(false); Item(null, c.model, "${Clock.time(c.at)}, ${c.ms} ms, ${c.promptTokens} in, ${c.thoughtTokens} thinking, ${c.replyTokens} out", onClick = { u.show(Sheet.DevCall(c)) }) { Txt(if (c.status == 200) "OK" else if (c.status == 0) "Failed" else "${c.status}", size = 13.5f, color = if (c.status == 200) Online else Danger); Next() } } }

    Label("")
    Card { Item(Ic.x, "Turn off Developer Mode", danger = true, onClick = { Dev.reset(); u.back(); u.say("Developer Mode is off") }) }
}

@Composable
fun DevCallView(c: Call) {
    val s = skin
    Title(c.model)
    Txt("Status ${c.status} after ${c.ms} ms. ${c.promptTokens} tokens in, ${c.thoughtTokens} thinking, ${c.replyTokens} out.", Modifier.padding(horizontal = 18.dp), 14f, s.soft)
    for ((n, t) in listOf("Response" to c.reply, "Prompt" to c.prompt)) {
        Label(n)
        SelectionContainer(Modifier.padding(horizontal = 16.dp).fillMaxWidth().background(s.deep, RoundedCornerShape(10.dp)).horizontalScroll(rememberScrollState()).padding(12.dp)) { Text(t.ifEmpty { "Empty" }, color = s.text, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace, softWrap = false) }
    }
}

@Composable
fun TestCallView(id: String, close: () -> Unit) {
    val s = skin; val u = ui; val p = snap.friend(id) ?: return
    var call by remember { mutableStateOf<Talk?>(null) }
    var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, again) { call = u.graph.testCall(id) }
    // Leaving the sheet hangs up, and so does leaving the app.
    DisposableEffect(Unit) { onDispose { u.graph.endCall() } }
    val c = call?.state?.collectAsState()?.value ?: CallState()
    // A screen that turns off puts the app away, and that hangs up.
    val view = LocalView.current
    DisposableEffect(c.phase) { view.keepScreenOn = c.phase != CallPhase.ENDED; onDispose { view.keepScreenOn = false } }
    Title(p.shown)
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), Arrangement.spacedBy(6.dp)) {
        Txt(when (c.phase) { CallPhase.CONNECTING -> "Connecting..."; CallPhase.LIVE -> "On the call. Say something."; CallPhase.ENDED -> c.note }, size = 15.5f, color = if (c.phase == CallPhase.LIVE) Online else s.bright, weight = FontWeight.SemiBold)
        // What a tester needs when something is off: is sound going out, and is any coming back.
        if (c.model.isNotEmpty()) Txt("${c.model}, voice ${c.voice}. Sent ${c.sent / 32000}s, received ${c.received / 48000}s.", size = 12.5f, color = s.muted)
        for (l in c.lines.takeLast(12)) Txt("${if (l.mine) "You" else p.shown}: ${l.text.trim()}", size = 14f, color = if (l.mine) s.soft else s.text)
    }
    Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(10.dp)) {
        if (c.phase == CallPhase.ENDED) { Btn("Call again", Modifier.weight(1f)) { again++ }; Btn("Close", Modifier.weight(1f), Tone.SOFT, onClick = close) }
        else Btn("Hang up", Modifier.weight(1f), Tone.DANGER) { u.graph.endCall() }
    }
}
