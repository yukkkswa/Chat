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
import androidx.compose.foundation.layout.PaddingValues
import app.nookdm.chat.engine.recapYear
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
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import app.nookdm.chat.engine.Dev
import app.nookdm.chat.data.Device
import app.nookdm.chat.data.Backup
import app.nookdm.chat.data.AuthState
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
    PageInfo("account", "Account", "Email, password, switch account", Ic.face, 0xFF3B8DE0), PageInfo("keys", "API Keys", "Gemini, KLIPY, photo services", Ic.key, 0xFFF09A37), PageInfo("look", "Appearance", "Theme, wallpaper, effects", Ic.paint, 0xFF9B6BDF),
    PageInfo("notif", "Notifications", "Sounds, vibration, who texts first", Ic.bell, 0xFFE5534B), PageInfo("status", "Status & Activity", "Presence and custom status", Ic.smile, 0xFF3FAE5A), PageInfo("chat", "Chats", "Text size, spacing, buttons", Ic.msg, 0xFF31A6C7),
    PageInfo("calls", "Recent Calls", "Who called whom", Ic.phone, 0xFF34B556), PageInfo("data", "Data & Backup", "Automatic backup, export, import", Ic.box, 0xFF4F7FD9), PageInfo("about", "App Info", "Version, credits", Ic.info, 0xFF7F8A96), PageInfo("dev", "Developer Mode", "Until you close Nook", Ic.code, 0xFF5B6470),
)
private fun page(id: String) = PAGES.first { it.id == id }

@Composable
private fun PageRow(id: String, tiles: Boolean = false) {
    val p = page(id); val x = snap; val u = ui; val s = skin
    val value = when (id) { "keys" -> x.geminiState(); "look" -> s.name; "status" -> statusName(x.me.status); "about" -> BuildConfig.VERSION_NAME; else -> "" }
    Item(p.icon, p.title, tile = if (tiles) Color(p.hue) else null, onClick = { u.page(id) }) { if (value.isNotEmpty() && (s.id != "signal" || id == "keys")) Txt(value, size = if (s.flat) 13f else 14.5f, color = if (id == "keys") (if (value == "Working") Online else if (value == "Not set") Idle else s.muted) else s.muted, lines = 1); if (s.flat) Next() }
}

/** The settings home. Every theme lays it out the way that app does. */
@Composable
fun SettingsTab() {
    val s = skin; val u = ui; val x = snap; val me = x.me; val scroll = rememberScrollState()
    val edit = { u.show(Sheet.EditMe) }; val view = { u.profile(ME) }
    var q by remember { mutableStateOf("") }
    val email = (x.auth as? AuthState.SignedIn)?.account?.email
    @Composable fun Rows(vararg ids: String, tiles: Boolean = false) = Card { ids.forEachIndexed { i, id -> if (i > 0) Gap(); PageRow(id, tiles) } }
    @Composable fun News(tile: Boolean = false) = Item(Ic.spark, "What's New", tile = if (tile) Color(0xFFE0669E) else null, onClick = { u.show(Sheet.WhatsNew) }) { if (s.flat) Next() }
    // Only around New Year, like the note above the chats.
    val year = recapYear(x.now)
    @Composable fun Year(tile: Boolean = false) { if (year != null) Item(Ic.clock, "Your $year", tile = if (tile) Color(0xFF8E5BD8) else null, onClick = { u.recap(year) }) { if (s.flat) Next() } }
    val up by remember { derivedStateOf { scroll.value > 0 } }
    LaunchedEffect(up) { u.lifted = up }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(endSpace)) {
        when (s.id) {
            "signal" -> {
                Row(Modifier.fillMaxWidth().clickable(onClick = edit).padding(start = 23.dp, end = 28.dp, top = 22.dp, bottom = 26.dp), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
                    MeAvatar(74.dp, animate = true); Column(Modifier.weight(1f)) { Name(me, size = 20f, weight = FontWeight.Normal); if (email != null) Txt(masked(email), size = 14f, color = s.muted, lines = 1); Txt(me.username, size = 14.5f, color = s.soft, lines = 1) }
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF595C6D)).clickable(onClickLabel = "View your profile", onClick = view), Alignment.Center) { Icon(Ic.eye, "View your profile", Modifier.size(20.dp), s.bright) }
                }
                Rows("account", "keys"); Inset(); Rows("look", "chat", "notif", "status", "data"); Inset(); Card { PageRow("about"); News(); Year(); if (x.dev) PageRow("dev") }
            }
            "telegram" -> {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 20.dp, bottom = 16.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                    Box(Modifier.clip(CircleShape).clickable(onClickLabel = "View your profile", onClick = view).padding(9.dp)) { MeAvatar(90.dp, animate = true) }
                    Name(me, Modifier.padding(horizontal = 24.dp), size = 22f, weight = FontWeight.SemiBold); Txt((if (email != null) masked(email) + " • " else "") + "@${me.username}", Modifier.padding(horizontal = 24.dp), 14f, s.muted, lines = 1)
                }
                Card { for ((i, t, go) in listOf(Triple(Ic.edit, "Edit Profile", edit), Triple(Ic.smile, "Set Status") { u.page("status") })) Row(Modifier.fillMaxWidth().clickable(onClick = go).padding(horizontal = 19.dp, vertical = 13.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) { Icon(i, null, Modifier.size(23.dp), s.link); Txt(t, size = 16f, color = s.link) } }
                Spacer(Modifier.height(12.dp)); Rows("account", "keys", "calls", tiles = true); Spacer(Modifier.height(12.dp)); Rows("notif", "data", "look", "chat", tiles = true); Spacer(Modifier.height(12.dp)); Card { PageRow("about", true); Gap(); News(true); if (year != null) { Gap(); Year(true) }; if (x.dev) { Gap(); PageRow("dev", true) } }
            }
            else -> {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { SearchField(q, { q = it }) }
                val hits = PAGES.filter { it.id != "calls" && (it.id != "dev" || x.dev) && (it.title + " " + it.note).contains(q.trim(), true) }
                if (q.isNotBlank()) { if (hits.isEmpty()) Empty("", "Nothing matches \"$q\".") else Rows(*hits.map { it.id }.toTypedArray()); return@Column }
                Label("Account Settings"); Rows("account", "keys", "data"); Label("App Settings"); Rows("look", "notif", "status", "chat"); Label("What's New"); Card { News(); if (year != null) { Gap(); Year() } }
                Label(if (x.dev) "Developer Settings" else "Support"); if (x.dev) Rows("dev", "about") else Rows("about")
                Spacer(Modifier.height(18.dp)); if (email != null) Card { Item(Ic.logout, "Log Out", danger = true, onClick = { u.logOut() }) }
            }
        }
    }
}

// ============================================================ pages
@Composable
fun SettingsPage(id: String) {
    val s = skin; val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().background(s.deep)) {
        Box(Modifier.background(if (s.id == "signal" && scroll.value > 0) s.card else s.deep).statusBarsPadding()) { PageBar(PAGES.find { it.id == id }?.title ?: "Settings") }
        if (id == "calls") CallList(bottom = PaddingValues(top = 8.dp, bottom = 60.dp)) else Column(Modifier.fillMaxSize().verticalScroll(scroll).imePadding().navigationBarsPadding().padding(top = 8.dp, bottom = 30.dp)) {
            when (id) { "account" -> AccountPage(); "keys" -> Keys(); "look" -> Look(); "notif" -> Alerts(); "status" -> Status(); "chat" -> ChatPage(); "data" -> Data(); "dev" -> DevPage(); else -> About() }
        }
    }
}

@Composable
fun edit(): ((Settings) -> Settings) -> Unit { val u = ui; return { c -> u.model.run { u.graph.repo.editSettings(c) } } }

@Composable
fun Pad(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(17.dp), content = content)

@Composable
fun Pick(label: String, value: String, note: String = "", options: () -> List<Option>) = Column {
    val s = skin; val u = ui
    Txt(label, Modifier.padding(bottom = 7.dp), 13.5f, s.soft, FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(s.input).clickable { u.show(Sheet.Menu(label, options())) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Txt(value, Modifier.weight(1f), 16f, s.bright, lines = 1); Icon(Ic.down2, null, Modifier.size(18.dp), s.muted) }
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
    Card { SwitchItem(Ic.dice, "Switch to Flash-Lite when needed", "Used if the chosen model is busy or takes too long", x.settings.fallback) { v -> change { it.copy(fallback = v) } } }
}

@Composable
private fun Look() {
    val s = skin; val x = snap; val change = edit(); val u = ui
    Label("Theme")
    Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp), Arrangement.spacedBy(9.dp)) {
        for (t in Skins.all) {
            val on = t.id == s.id
            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(s.card).border(2.dp, if (on) s.link else Color.Transparent, RoundedCornerShape(14.dp)).clickable(role = Role.RadioButton, onClickLabel = t.name) { u.tab = Ui.YOU; change { it.copy(theme = t.id) }; u.graph.sounds.also { p -> if (x.settings.sounds) p.play(t.id, "receive") } }.padding(8.dp)) {
                Column(Modifier.fillMaxWidth().height(138.dp).clip(RoundedCornerShape(9.dp)).background(t.chat).border(1.dp, t.hover, RoundedCornerShape(9.dp))) {
                    if (t.id == "telegram") Row(Modifier.padding(5.dp), Arrangement.spacedBy(4.dp)) { Box(Modifier.size(15.dp).background(t.card, CircleShape)); Box(Modifier.weight(1f).height(15.dp).background(t.card, CircleShape)) }
                    else Row(Modifier.fillMaxWidth().height(23.dp).background(t.header).padding(horizontal = 7.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Box(Modifier.size(11.dp).background(t.link, CircleShape)); Box(Modifier.size(34.dp, 5.dp).background(t.soft, CircleShape)) }
                    Column(Modifier.weight(1f).padding(horizontal = 7.dp, vertical = 5.dp), Arrangement.spacedBy(if (t.flat) 6.dp else 4.dp, Alignment.Bottom)) {
                        if (t.flat) for ((w, h) in listOf(46 to 1, 34 to 4, 52 to 2)) Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).background(hue(h), CircleShape)); Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { Box(Modifier.size((w * .6f).dp, 4.dp).background(t.bright, CircleShape)); Box(Modifier.size(w.dp, 4.dp).background(t.muted, CircleShape)) } }
                        else { Box(Modifier.size(50.dp, 17.dp).background(t.them, RoundedCornerShape(8.dp))); Box(Modifier.align(Alignment.End).size(44.dp, 17.dp).background(t.me, RoundedCornerShape(8.dp))); Box(Modifier.align(Alignment.End).size(58.dp, 17.dp).background(t.me, RoundedCornerShape(8.dp))) }
                    }
                    Box(Modifier.padding(6.dp).fillMaxWidth().height(14.dp).background(t.input, CircleShape))
                }
                Row(Modifier.padding(top = 9.dp, bottom = 3.dp, start = 2.dp).height(21.dp), verticalAlignment = Alignment.CenterVertically) { Txt(t.name, Modifier.weight(1f), 14.5f, s.bright, FontWeight.Medium, 1); if (on) Icon(Ic.check, "Selected", Modifier.size(17.dp), s.link) }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Card { SwitchItem(Ic.img, "Chat wallpaper", "The pattern behind Telegram chats", x.settings.wallpaper) { v -> change { it.copy(wallpaper = v) } }; SwitchItem(Ic.spark, "Animated effects", "Turn off to save battery", x.settings.motion) { v -> change { it.copy(motion = v) } } }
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
    Card { SwitchItem(Ic.sound, "Sound effects", "Every theme has its own", c.sounds) { v -> change { it.copy(sounds = v) } }; SwitchItem(Ic.bell, "Notifications", "When someone texts and Nook is closed", c.notifications) { v -> change { it.copy(notifications = v) } }; SwitchItem(Ic.eyeOff, "Hide message text", "Notifications and banners only say there is a new message", c.hideText) { v -> change { it.copy(hideText = v) } }; SwitchItem(Ic.spark, "Vibration", on = c.vibration) { v -> change { it.copy(vibration = v) } } }
    Pad { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((k, n) in listOf("send" to "Send", "receive" to "Receive", "notif" to "Notification", "ring" to "Call")) Chip(n, icon = Ic.play) { u.graph.sounds.play(c.theme, k) } } }
    Label("Calls")
    Card {
        SwitchItem(Ic.phone, "Friends can call you", if (x.device.talked) "Close ones, once in a while and never at night" else "Close ones, once you have called somebody yourself", c.calls) { v -> change { it.copy(calls = v) } }
        // Newer Android versions only give this to phone apps unless you allow it.
        if (Build.VERSION.SDK_INT >= 34 && !u.graph.notifier.fullScreen) Item(Ic.lock, "Ring over the lock screen", "Android only shows a small notification until you allow it", onClick = { runCatching { context.startActivity(Intent(Android.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.fromParts("package", context.packageName, null))) }.onFailure { u.say("This phone doesn't have that setting") } })
    }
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
    val s = skin; val u = ui; val x = snap; val g = u.graph; val scope = rememberCoroutineScope(); val dev = { c: (Device) -> Device -> u.model.run { g.repo.editDevice(c) } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) u.model.run { val ok = runCatching { g.backup.export(uri) }.isSuccess; scope.launch { u.say(if (ok) "Backup saved" else "Couldn't write the backup file") } } }
    val import = rememberPickBackup { b -> u.show(Sheet.Ask("Import this backup?", "This backup has ${b.about()}. " + (if (b.accounts.isEmpty()) "It replaces what's in this account now." else "It replaces those accounts on this phone and leaves any others alone.") + "", "Import", true) { u.home(); u.model.run { g.restore(b) }; u.say("Backup restored") }) }
    Label("Automatic")
    Card { SwitchItem(Ic.box, "Save to Documents/Nook", "A few seconds after anything changes, and when you leave the app", x.device.autosave) { v -> dev { it.copy(autosave = v) } }; SwitchItem(Ic.key, "Include API keys", "The file isn't encrypted. Apps that can read your files could read the keys", x.device.backupKeys) { v -> dev { it.copy(backupKeys = v) } } }
    Pad {
        val at = x.device.backupAt; val old = Build.VERSION.SDK_INT < 29
        Txt(if (x.device.backupError.isNotEmpty()) "The last backup failed: ${x.device.backupError}" else if (at == 0L) "No backup yet." else "Last saved ${Clock.stamp(at, x.now)}." + if (old) " On Android 9 and older it goes in the app's own folder, which is deleted with the app. Export a copy to keep it." else "", size = 13.5f, color = if (x.device.backupError.isNotEmpty()) Danger else s.muted)
        Btn("Back up now", Modifier.fillMaxWidth(), Tone.SOFT, Ic.down) { scope.launch { u.say(if (!x.device.autosave) "Turn on the automatic backup first" else if (g.backup.write()) "Saved" else "Nothing was saved") } }
    }
    Label("By hand")
    Card {
        Item(Ic.down, "Export all data", "Every account with its friends, memories, chats, items and settings", onClick = { export.launch("nook-backup-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))}.json") }) { Next() }
        Item(Ic.up, "Import backup", "Older versions work too", onClick = { import() }) { Next() }
        SwitchItem(Ic.key, "Include API keys in exports", "Anyone with the file could use them", x.device.exportKeys) { v -> dev { it.copy(exportKeys = v) } }
    }
    Spacer(Modifier.height(16.dp))
    Card { Item(Ic.trash, "Erase everything", danger = true, onClick = { u.show(Sheet.Ask("Erase everything?", "Every account on this phone goes, with its friends, chats, items, settings and keys. The backup file in Documents/Nook stays until the next change overwrites it.", "Erase", true) { u.home(); u.model.run { g.eraseAll() }; u.say("Everything was erased") }) }) }
}

/** What is in a backup, in words. */
fun Backup.about() = (if (accounts.isEmpty()) "" else count(accounts.size, "account") + ", ") + count(friends, "friend") + " and " + count(messages, "message")

fun count(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"

/** Opens Android's file picker in Documents/Nook and reads what you pick. */
@Composable
fun rememberPickBackup(onRead: (Backup) -> Unit): () -> Unit {
    val u = ui; val scope = rememberCoroutineScope(); val done by rememberUpdatedState(onRead)
    val pick = rememberLauncherForActivityResult(object : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: android.content.Context, input: Array<String>) = super.createIntent(context, input).putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, BackupStore.START)
    }) { uri -> if (uri != null) scope.launch { try { done(u.graph.backup.read(uri)) } catch (e: CancellationException) { throw e } catch (e: Exception) { u.say("That file isn't a Nook backup") } } }
    return { pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
}

/** Ten quick taps on the version open Developer Mode. It counts down from the sixth, so nobody lands there by accident. */
@Composable
private fun About() {
    val s = skin; val u = ui; val x = snap
    var taps by remember { mutableStateOf(0) }; var last by remember { mutableLongStateOf(0L) }
    val tap = {
        val now = android.os.SystemClock.uptimeMillis()
        taps = if (now - last < 900) taps + 1 else 1; last = now
        val left = 10 - taps
        if (x.dev) { if (taps == 6) u.say("Developer Mode is already on") }
        else if (left <= 0) { taps = 0; Dev.unlock(); u.buzz(30); u.say("Developer Mode is on until you close Nook") }
        else if (left <= 4) { u.tick(); u.say(if (left == 1) "1 step away from Developer Mode..." else "$left steps away from Developer Mode...") }
    }
    Card { Item(Ic.info, "Nook app version", onClick = tap) { Txt("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", size = 13.5f, color = s.muted, lines = 1) }; Gap(); Item(Ic.spark, "What's New", onClick = { u.show(Sheet.WhatsNew) }) { Next() }; if (x.dev) { Gap(); PageRow("dev") } }
    Pad {
        Txt("Friends are AI characters written by Gemini. What you send is shared with Google to write their replies. Voice notes are words until you press play. Then Google turns them into speech, and the sound stays on this phone.", size = 14f, color = s.muted)
        Txt("Your account and chats live on this phone, not on a server. Link cards that friends send are made up. Nook isn't connected to Discord, Signal, Telegram, Spotify, YouTube, TikTok, SoundCloud, Reddit, Pinterest, Google or KLIPY.", size = 14f, color = s.muted)
        Txt("Emoji by [Twemoji](https://github.com/jdecked/twemoji), CC BY 4.0. GIFs and stickers by KLIPY. Font: Figtree, SIL Open Font License.", size = 14f, color = s.muted, rich = true)
    }
}
