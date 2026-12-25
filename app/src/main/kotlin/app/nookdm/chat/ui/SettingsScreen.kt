package app.nookdm.chat.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings as Android
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nookdm.chat.BuildConfig
import app.nookdm.chat.backup.BackupStore
import app.nookdm.chat.data.ApiKeys
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.Profile
import app.nookdm.chat.data.Settings
import app.nookdm.chat.engine.STATUS_NAME
import app.nookdm.chat.net.ApiError
import app.nookdm.chat.net.Gemini
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class PageInfo(val id: String, val title: String, val note: String, val icon: ImageVector, val hue: Long)
private val PAGES = listOf(
    PageInfo("keys", "API Keys", "Gemini, KLIPY, photo services", Ic.key, 0xFFFF9F0A), PageInfo("look", "Appearance", "Theme, wallpaper, effects", Ic.paint, 0xFFBF5AF2), PageInfo("notif", "Notifications & Sounds", "Sounds, vibration, who texts first", Ic.bell, 0xFFFF453A),
    PageInfo("status", "Status & Activity", "Presence and custom status", Ic.smile, 0xFF30D158), PageInfo("chat", "Chat & Accessibility", "Text size, spacing, buttons", Ic.text, 0xFF0A84FF), PageInfo("data", "Data & Backup", "Automatic backup, export, import", Ic.down, 0xFF3E9FC4), PageInfo("about", "App Info", "Version and what's new", Ic.info, 0xFF8E8E93),
)
private fun page(id: String) = PAGES.first { it.id == id }

@Composable
private fun PageRow(id: String, tiles: Boolean = false, notes: Boolean = false) {
    val p = page(id); val x = snap; val u = ui
    val value = when (id) { "keys" -> x.geminiState(); "look" -> skin.name; "status" -> statusName(x.me.status); "about" -> BuildConfig.VERSION_NAME; else -> "" }
    Item(p.icon, p.title, if (notes) p.note else "", tile = if (tiles) Color(p.hue) else null, onClick = { u.page(id) }) { if (value.isNotEmpty() && !notes) Txt(value, size = 14f, color = if (id == "keys") (if (value == "Working") Online else if (value == "Not set") Idle else skin.muted) else skin.muted, lines = 1); if (!notes) Next() }
}

/** The settings home. Every theme lays it out the way that app does. */
@Composable
fun SettingsTab() {
    val s = skin; val u = ui; val x = snap; val me = x.me
    val about = me.custom.ifEmpty { me.bio.lineSequence().firstOrNull().orEmpty().ifEmpty { "Add a status" } }
    val edit = { u.show(Sheet.EditMe) }; val view = { u.profile(ME) }
    @Composable fun Rows(vararg ids: String, tiles: Boolean = false, notes: Boolean = false) = Card { for (i in ids) PageRow(i, tiles, notes) }
    @Composable fun Gap(h: Int = 12) = Spacer(Modifier.height(h.dp))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(endSpace)) {
        when (s.id) {
            "whatsapp" -> {
                Row(Modifier.fillMaxWidth().clickable(onClick = view).padding(16.dp), Arrangement.spacedBy(15.dp), Alignment.CenterVertically) { MeAvatar(62.dp, animate = true); Column(Modifier.weight(1f)) { Name(me, size = 20f, weight = FontWeight.Medium); Txt(about, size = 14f, color = s.muted, lines = 1) }; IconBtn(Ic.edit, "Edit profile", tint = s.accent, onClick = edit) }
                Line(); Rows("keys", "status", "chat", "notif", "look", "data", "about", notes = true)
            }
            "telegram" -> {
                Box(Modifier.fillMaxWidth().height(168.dp)) { BannerOf(me, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .1f), Color.Black.copy(alpha = .62f))))); Row(Modifier.align(Alignment.BottomStart).padding(17.dp), Arrangement.spacedBy(15.dp), Alignment.CenterVertically) { MeAvatar(76.dp, animate = true); Column { Name(me, size = 21f, weight = FontWeight.Medium, color = Color.White); Txt("${statusName(me.status).lowercase()} • @${me.username}", size = 14f, color = Color.White.copy(alpha = .78f), lines = 1) } } }
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) { for ((i, n, go) in listOf(Triple(Ic.edit, "Edit", edit), Triple(Ic.smile, "Status") { u.page("status") }, Triple(Ic.eye, "View", view), Triple(Ic.shop, "Store") { u.go(Ui.STORE) })) Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(s.card).clickable(onClick = go).padding(vertical = 11.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Icon(i, null, Modifier.size(22.dp), s.link); Txt(n, size = 13f, color = s.link) } }
                Rows("keys"); Gap(); Rows("notif", "data", "look", "chat", "status"); Gap(); Rows("about")
            }
            "signal" -> {
                Row(Modifier.fillMaxWidth().clickable(onClick = edit).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { MeAvatar(62.dp, animate = true); Column(Modifier.weight(1f)) { Name(me, size = 20f, weight = FontWeight.Medium); Txt(about, size = 14f, color = s.muted, lines = 1) } }
                Rows("keys", "status"); Line(Modifier.padding(vertical = 8.dp)); Rows("look", "chat", "notif"); Line(Modifier.padding(vertical = 8.dp)); Rows("data", "about"); Card { Item(Ic.user, "View profile", onClick = view) }
            }
            "imessage" -> {
                Card { Row(Modifier.fillMaxWidth().clickable(onClick = edit).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { MeAvatar(58.dp, ring = s.card, animate = true); Column(Modifier.weight(1f)) { Name(me, size = 20f); Txt("Name, photo, bio and pronouns", size = 13.5f, color = s.muted) }; Next() }; Line(Modifier.padding(start = 14.dp)); Item(null, "View contact card", onClick = view) { Next() } }
                Gap(22); Rows("keys", tiles = true); Gap(22); Rows("notif", "status", tiles = true); Gap(22); Rows("look", "chat", tiles = true); Gap(22); Rows("data", "about", tiles = true)
            }
            "slack" -> {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(15.dp), Alignment.CenterVertically) { MeAvatar(72.dp, animate = true); Column { Name(me, size = 20f, weight = FontWeight.Black); Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { StatusDot(me.status, 11.dp); Txt(statusName(me.status), size = 14f, color = s.soft) } } }
                Row(Modifier.padding(horizontal = 18.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, Color(0xFF565856), RoundedCornerShape(8.dp)).clickable { u.page("status") }.padding(13.dp), Arrangement.spacedBy(10.dp)) { Icon(Ic.smile, null, Modifier.size(20.dp), s.muted); Txt(me.custom.ifEmpty { "What's your status?" }, color = if (me.custom.isEmpty()) s.muted else s.text, lines = 1) }
                Gap(); Rows("notif", "look", "chat"); Line(Modifier.padding(vertical = 8.dp)); Rows("keys", "data", "about"); Line(Modifier.padding(vertical = 8.dp)); Card { Item(Ic.edit, "Edit profile", onClick = edit); Item(Ic.user, "View profile", onClick = view) }
            }
            "lantern" -> {
                Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Box(Modifier.background(Brush.radialGradient(listOf(Color(0x80FF9A3C), Color.Transparent))).padding(26.dp).clickable(null, null, onClickLabel = "View profile", onClick = view)) { MeAvatar(100.dp, animate = true) }; Name(me, size = 27f, weight = FontWeight.ExtraBold); Txt(about, color = s.soft, align = TextAlign.Center, lines = 2); Gap(5); Btn("Edit profile", tone = Tone.SOFT, icon = Ic.edit, onClick = edit) }
                for (two in listOf("look", "status", "notif", "chat", "keys", "data", "about").chunked(2)) Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp), Arrangement.spacedBy(10.dp)) { for (id in two) { val p = page(id); Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 7.dp)).background(s.card).clickable { u.page(id) }.padding(16.dp), Arrangement.spacedBy(4.dp)) { Icon(p.icon, null, Modifier.padding(bottom = 7.dp).size(25.dp), s.link); Txt(p.title, size = 15.5f, color = s.bright, weight = FontWeight.Bold); Txt(p.note, size = 13f, color = s.muted, lines = 2) } } }
            }
            else -> {
                Column(Modifier.padding(horizontal = 14.dp).clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(profileColors(me)))) {
                    val ring = profileColors(me).first()
                    Box(Modifier.fillMaxWidth().height(146.dp)) { BannerOf(me, Modifier.fillMaxWidth().height(104.dp)); Box(Modifier.align(Alignment.BottomStart).padding(start = 14.dp).background(ring, CircleShape).padding(5.dp)) { MeAvatar(78.dp, status = true, ring = ring, animate = true) } }
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) { Name(me, size = 22f, weight = FontWeight.ExtraBold); Txt(me.username + if (me.pronouns.isNotEmpty()) " • ${me.pronouns}" else "", size = 14.5f, color = s.soft); Badges(me.badges); Row(Modifier.padding(top = 11.dp), Arrangement.spacedBy(9.dp)) { Btn("Edit profile", Modifier.weight(1f), icon = Ic.edit, onClick = edit); Btn("View profile", Modifier.weight(1f), Tone.SOFT, Ic.eye, onClick = view) } }
                }
                Label("Setup"); Rows("keys"); Label("App settings"); Rows("look", "notif", "status", "chat"); Label("Support"); Rows("data", "about")
            }
        }
    }
}

// ============================================================ pages
@Composable
fun SettingsPage(id: String) {
    val s = skin
    Column(Modifier.fillMaxSize().background(s.deep)) {
        Box(Modifier.background(if (s.id == "discord") s.deep else s.header).statusBarsPadding()) { PageBar(PAGES.find { it.id == id }?.title ?: "Settings") }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(top = 8.dp, bottom = 30.dp)) {
            when (id) { "keys" -> Keys(); "look" -> Look(); "notif" -> Alerts(); "status" -> Status(); "chat" -> ChatPage(); "data" -> Data(); else -> About() }
        }
    }
}

@Composable
private fun edit(): ((Settings) -> Settings) -> Unit { val u = ui; return { c -> u.model.run { u.graph.repo.editSettings(c) } } }

@Composable
private fun Pad(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(17.dp), content = content)

@Composable
private fun Pick(label: String, value: String, note: String = "", options: () -> List<Option>) = Column {
    val s = skin; val u = ui
    Txt(label, Modifier.padding(bottom = 7.dp), 13.5f, s.soft, FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(s.card).border(1.dp, s.line, RoundedCornerShape(12.dp)).clickable { u.show(Sheet.Menu(label, options())) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Txt(value, Modifier.weight(1f), 16f, s.bright, lines = 1); Icon(Ic.down2, null, Modifier.size(18.dp), s.muted) }
    if (note.isNotEmpty()) Txt(note, Modifier.padding(top = 7.dp), 13f, s.muted)
}

private enum class Check { NONE, BUSY, OK, BAD }

@Composable
private fun Keys() {
    val s = skin; val u = ui; val x = snap; val g = u.graph; val scope = rememberCoroutineScope(); val change = edit()
    var k by remember { mutableStateOf(g.repo.keys.value) }
    val state = remember { mutableStateMapOf<String, Pair<Check, String>>() }
    var custom by remember { mutableStateOf(x.settings.customModel) }
    fun set(name: String, v: ApiKeys) { k = v; state.remove(name); u.model.run { g.repo.editKeys { v }; if (name == "gemini") g.repo.editPrefs(quiet = true) { it.copy(models = emptyList()) } } }
    @Composable fun Key(name: String, label: String, note: String, value: String, put: (String) -> ApiKeys) {
        val st = state[name]
        val tail = when { value.isBlank() -> "Not set"; st == null -> if (name == "gemini") x.geminiState() else "Saved"; st.first == Check.BUSY -> "Checking..."; st.first == Check.OK -> "Working"; else -> "Not working" }
        Column {
            Row(Modifier.padding(bottom = 7.dp)) { Txt(label, Modifier.weight(1f), 14f, s.soft, FontWeight.SemiBold); Txt(tail, size = 13.5f, color = when (tail) { "Working" -> Online; "Not working" -> Danger; else -> s.muted }, weight = FontWeight.SemiBold) }
            Field(value, { set(name, put(it.trim())) }, hint = "Paste key", note = if (st?.first == Check.BAD) st.second else note, noteColor = if (st?.first == Check.BAD) Danger else s.muted, secret = true)
        }
    }
    fun check() {
        val tests = buildList<Pair<String, suspend () -> Unit>> {
            if (k.gemini.isNotBlank()) add("gemini" to { val m = g.gemini.models(); g.repo.editPrefs(quiet = true) { it.copy(models = m) } })
            if (k.klipy.isNotBlank()) add("klipy" to { g.klipy.load("gifs", "", 1) })
            if (k.pexels.isNotBlank()) add("pexels" to { g.photos.check("pexels") })
            if (k.unsplash.isNotBlank()) add("unsplash" to { g.photos.check("unsplash") })
        }
        if (tests.isEmpty()) { u.say("Paste a key first"); return }
        scope.launch { coroutineScope { tests.map { (n, t) -> async { state[n] = Check.BUSY to ""; state[n] = try { t(); Check.OK to "" } catch (e: CancellationException) { throw e } catch (e: Exception) { Check.BAD to (e.message ?: "That key didn't work.") } } }.awaitAll() } }
    }
    Pad {
        Key("gemini", "Gemini", "Needed for chatting. Get one free at [aistudio.google.com](https://aistudio.google.com/apikey).", k.gemini) { k.copy(gemini = it) }
        Key("klipy", "KLIPY", "For GIFs and stickers. Free at [partner.klipy.com](https://partner.klipy.com).", k.klipy) { k.copy(klipy = it) }
        Key("pexels", "Pexels (optional)", "Gives new friends real profile photos. Free at [pexels.com/api](https://www.pexels.com/api/).", k.pexels) { k.copy(pexels = it) }
        Key("unsplash", "Unsplash access key (optional)", "Used when there's no Pexels key. Free at [unsplash.com/developers](https://unsplash.com/developers).", k.unsplash) { k.copy(unsplash = it) }
        Btn("Check keys", Modifier.fillMaxWidth(), icon = Ic.check) { check() }
        Txt("Keys are encrypted on this phone and only sent to the service they belong to. The automatic backup file holds a readable copy unless you turn that off in Data & Backup.", size = 13.5f, color = s.muted)
        val names = Gemini.MODELS + x.prefs.models.filter { m -> Gemini.MODELS.none { it.first == m } }.map { it to it }
        Pick("Gemini model", names.find { it.first == x.settings.model }?.second ?: x.settings.model) { names.map { (id, n) -> Option(if (id == x.settings.model) Ic.check else Ic.spark, n) { change { it.copy(model = id) } } } }
        Field(custom, { custom = it; change { c -> c.copy(customModel = it.trim()) } }, label = "Custom model ID", hint = "Overrides the choice above", plain = true, max = 80)
    }
    Card { SwitchItem(Ic.dice, "Switch to Flash-Lite when busy", "Used if the chosen model is rate limited", x.settings.fallback) { v -> change { it.copy(fallback = v) } } }
}

@Composable
private fun Look() {
    val s = skin; val x = snap; val change = edit(); val u = ui
    Label("Theme")
    for (two in Skins.all.chunked(2)) Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp), Arrangement.spacedBy(10.dp)) {
        for (t in two) {
            val on = t.id == s.id
            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(s.card).border(2.dp, if (on) s.accent else Color.Transparent, RoundedCornerShape(14.dp)).clickable { change { it.copy(theme = t.id) }; u.graph.sounds.also { p -> if (x.settings.sounds) p.play(t.id, "receive") } }.padding(10.dp)) {
                Column(Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(9.dp)).background(t.chat)) {
                    Box(Modifier.fillMaxWidth().height(17.dp).background(t.header)); Column(Modifier.padding(8.dp), Arrangement.spacedBy(5.dp)) {
                        if (t.flat) for (w in listOf(70, 48, 60)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).background(t.accent, if (t.id == "slack") RoundedCornerShape(3.dp) else CircleShape)); Box(Modifier.width(w.dp).height(7.dp).background(t.soft.copy(alpha = .6f), CircleShape)) }
                        else { Box(Modifier.width(56.dp).height(17.dp).background(t.them, RoundedCornerShape(8.dp))); Box(Modifier.align(Alignment.End).width(70.dp).height(17.dp).background(t.me, RoundedCornerShape(8.dp))) }
                    }
                }
                Row(Modifier.padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) { Txt(t.name, Modifier.weight(1f), 15.5f, s.bright, FontWeight.Bold); if (on) Icon(Ic.check, "Selected", Modifier.size(18.dp), s.link) }; Txt(t.note, size = 12.5f, color = s.muted)
            }
        }
        if (two.size == 1) Spacer(Modifier.weight(1f))
    }
    Spacer(Modifier.height(14.dp))
    Card { SwitchItem(Ic.img, "Chat wallpaper", "For WhatsApp, Telegram and Lantern", x.settings.wallpaper) { v -> change { it.copy(wallpaper = v) } }; SwitchItem(Ic.spark, "Animated effects", "Turn off to save battery", x.settings.motion) { v -> change { it.copy(motion = v) } } }
}

private val WAITS = listOf(5 to "5 minutes", 20 to "20 minutes", 60 to "1 hour", 120 to "2 hours", 360 to "6 hours", 720 to "12 hours", 1440 to "1 day", 2880 to "2 days")
private fun wait(m: Int) = WAITS.find { it.first == m }?.second ?: "$m minutes"

@Composable
private fun Alerts() {
    val x = snap; val change = edit(); val c = x.settings; val u = ui; val context = LocalContext.current
    var allowed by remember { mutableStateOf(u.graph.notifier.allowed) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = u.graph.notifier.allowed; if (!allowed) try { context.startActivity(Intent(Android.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Android.EXTRA_APP_PACKAGE, context.packageName)) } catch (e: ActivityNotFoundException) { u.say("Open Android settings to allow notifications") } }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { allowed = u.graph.notifier.allowed; onPauseOrDispose { } }
    if (!allowed) Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).background(Idle.copy(alpha = .14f), RoundedCornerShape(12.dp)).padding(13.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Txt("Android is blocking notifications for Nook.", Modifier.weight(1f)); Btn("Allow", small = true) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else context.startActivity(Intent(Android.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Android.EXTRA_APP_PACKAGE, context.packageName)) } }
    Card { SwitchItem(Ic.sound, "Sound effects", "Every theme has its own", c.sounds) { v -> change { it.copy(sounds = v) } }; SwitchItem(Ic.bell, "Notifications", "When someone texts and Nook is closed", c.notifications) { v -> change { it.copy(notifications = v) } }; SwitchItem(Ic.spark, "Vibration", on = c.vibration) { v -> change { it.copy(vibration = v) } } }
    Pad { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((k, n) in listOf("send" to "Send", "receive" to "Receive", "notif" to "Notification")) Chip(n, icon = Ic.play) { u.graph.sounds.play(c.theme, k) } } }
    Label("Do Not Disturb")
    Card { SwitchItem(Ic.bell, "Silence everything", "No sounds, banners or notifications while on Do Not Disturb", c.dndQuiet) { v -> change { it.copy(dndQuiet = v) } }; SwitchItem(Ic.msg, "Friends can still text first", "Clingy ones might anyway", c.dndPings) { v -> change { it.copy(dndPings = v) } } }
    Label("Friends texting first")
    Card { SwitchItem(Ic.msg, "Let friends text first", on = c.pings) { v -> change { it.copy(pings = v) } } }
    Pad {
        Pick("Shortest wait", wait(c.pingMin)) { WAITS.dropLast(1).map { (m, n) -> Option(if (m == c.pingMin) Ic.check else Ic.clock, n) { change { it.copy(pingMin = m, pingMax = maxOf(m, it.pingMax)) } } } }
        Pick("Longest wait", wait(c.pingMax), "New people wait longer, close friends less. Nobody texts in their sleep. While Nook is closed, Android decides the exact minute, so messages can come a little late.") { WAITS.map { (m, n) -> Option(if (m == c.pingMax) Ic.check else Ic.clock, n) { change { it.copy(pingMax = m, pingMin = minOf(m, it.pingMin)) } } } }
    }
}

@Composable
private fun Status() {
    val u = ui; val me = snap.me
    var custom by remember { mutableStateOf(me.custom) }
    Card { for (st in listOf("online", "idle", "dnd", "offline")) Item(null, statusName(st), if (st == "dnd") "Friends notice, some more than others" else if (st == "offline") "You look offline to everyone" else "", onClick = { u.model.run { u.graph.repo.editMe { it.copy(status = st, statusSince = System.currentTimeMillis()) } }; u.buzz() }) { StatusDot(st, 17.dp, ring = skin.card); Box(Modifier.width(22.dp)) { if (me.status == st) Icon(Ic.check, "Selected", Modifier.size(21.dp), skin.link) } } }
    Pad { Field(custom, { custom = it; u.model.run { u.graph.repo.editMe { m -> m.copy(custom = it.trim()) } } }, label = "Custom status", hint = "What's going on?", max = 80) }
}

@Composable
private fun ChatPage() {
    val s = skin; val c = snap.settings; val change = edit()
    var size by remember { mutableFloatStateOf(c.scale.toFloat()) }
    Label("Message spacing")
    Row(Modifier.padding(horizontal = 14.dp).fillMaxWidth().background(s.card, RoundedCornerShape(12.dp)).padding(4.dp)) { for ((n, v) in listOf("Cozy" to false, "Compact" to true)) Box(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (c.compact == v) s.button else Color.Transparent).clickable { change { it.copy(compact = v) } }.padding(vertical = 11.dp), Alignment.Center) { Txt(n, color = if (c.compact == v) Color.White else s.muted, weight = FontWeight.SemiBold) } }
    Label("Text size, ${size.toInt()}%")
    Column(Modifier.padding(horizontal = 16.dp)) {
        Slider(size, { size = it }, onValueChangeFinished = { change { it.copy(scale = size.toInt()) } }, valueRange = 80f..140f, steps = 11, colors = SliderDefaults.colors(s.accent, s.accent, s.accent, s.hover, s.hover))
        EmojiText("This is how messages will look 👋", Modifier.padding(vertical = 8.dp), color = s.text, fontSize = (16 * size / 100).sp, lineHeight = (22 * size / 100).sp)
    }
    Spacer(Modifier.height(8.dp))
    Card { SwitchItem(Ic.dots, "Show typing indicators", on = c.typing) { v -> change { it.copy(typing = v) } }; SwitchItem(Ic.search, "Search button in chats", on = c.showSearch) { v -> change { it.copy(showSearch = v) } }; SwitchItem(Ic.pin, "Pins button in chats", "Appears once something is pinned", c.showPins) { v -> change { it.copy(showPins = v) } } }
}

@Composable
private fun Data() {
    val s = skin; val u = ui; val x = snap; val g = u.graph; val scope = rememberCoroutineScope(); val change = edit()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) u.model.run { val ok = runCatching { g.backup.export(uri) }.isSuccess; scope.launch { u.say(if (ok) "Backup saved" else "Couldn't write the backup file") } } }
    val import = rememberPickBackup { b -> u.show(Sheet.Ask("Replace everything?", "This backup has ${count(b.people.count { it.relation == "friend" }, "friend")} and ${count(b.messages.size, "message")}. It replaces what's in the app now.", "Import", true) { u.home(); u.model.run { g.restore(b) }; u.say("Backup restored") }) }
    Label("Automatic")
    Card { SwitchItem(Ic.box, "Save to Documents/Nook", "A few seconds after anything changes, and when you leave the app", x.settings.autosave) { v -> change { it.copy(autosave = v) } }; SwitchItem(Ic.key, "Include API keys", "The file isn't encrypted. Apps that can read your files could read the keys", x.settings.backupKeys) { v -> change { it.copy(backupKeys = v) } } }
    Pad {
        val at = x.prefs.backupAt; val old = Build.VERSION.SDK_INT < 29
        Txt(if (x.prefs.backupError.isNotEmpty()) "The last backup failed: ${x.prefs.backupError}" else if (at == 0L) "No backup yet." else "Last saved ${Clock.stamp(at, x.now)}." + if (old) " On Android 9 and older it goes in the app's own folder, which is deleted with the app. Export a copy to keep it." else "", size = 13.5f, color = if (x.prefs.backupError.isNotEmpty()) Danger else s.muted)
        Btn("Back up now", Modifier.fillMaxWidth(), Tone.SOFT, Ic.down) { scope.launch { u.say(if (!x.settings.autosave) "Turn on the automatic backup first" else if (g.backup.write()) "Saved" else "Nothing was saved") } }
    }
    Label("By hand")
    Card {
        Item(Ic.down, "Export all data", "Friends, memories, groups, chats, store items and settings", onClick = { export.launch("nook-backup-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))}.json") }) { Next() }
        Item(Ic.up, "Import backup", "Replaces everything in the app. Older versions work too", onClick = { import() }) { Next() }
        SwitchItem(Ic.key, "Include API keys in exports", "Anyone with the file could use them", x.settings.exportKeys) { v -> change { it.copy(exportKeys = v) } }
    }
    Spacer(Modifier.height(16.dp))
    Card { Item(Ic.trash, "Erase everything", danger = true, onClick = { u.show(Sheet.Ask("Erase everything?", "Every friend, chat, memory, store item, setting and key goes. The backup file in Documents/Nook stays until the next change overwrites it.", "Erase", true) { u.home(); u.model.run { g.eraseAll() }; u.say("Everything was erased") }) }) }
}

fun count(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"

/** Opens Android's file picker in Documents/Nook and reads what you pick. */
@Composable
fun rememberPickBackup(onRead: (app.nookdm.chat.data.Backup) -> Unit): () -> Unit {
    val u = ui; val scope = rememberCoroutineScope(); val done by rememberUpdatedState(onRead)
    val pick = rememberLauncherForActivityResult(object : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: android.content.Context, input: Array<String>) = super.createIntent(context, input).putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, BackupStore.START)
    }) { uri -> if (uri != null) scope.launch { try { done(u.graph.backup.read(uri)) } catch (e: CancellationException) { throw e } catch (e: Exception) { u.say("That file isn't a Nook backup") } } }
    return { pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
}

@Composable
private fun About() {
    val s = skin; val u = ui
    Card { Item(Ic.info, "Nook", "Version ${BuildConfig.VERSION_NAME}, build ${BuildConfig.VERSION_CODE}"); Item(Ic.spark, "What's new", onClick = { u.show(Sheet.WhatsNew) }) { Next() } }
    Pad {
        Txt("Friends are AI characters written by Gemini. What you send is shared with Google to write their replies. Voice notes are written too, so they have no sound.", size = 14f, color = s.muted)
        Txt("Nook isn't connected to Discord, WhatsApp, Telegram, Signal, Apple, Slack, Spotify, Google or KLIPY.", size = 14f, color = s.muted)
        Txt("Emoji by [Twemoji](https://github.com/jdecked/twemoji), CC BY 4.0. GIFs and stickers by KLIPY. Fonts: Bricolage Grotesque, Inter, Figtree and Lato, SIL Open Font License.", size = 14f, color = s.muted, rich = true)
    }
}
