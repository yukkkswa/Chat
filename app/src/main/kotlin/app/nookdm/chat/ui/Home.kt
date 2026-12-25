package app.nookdm.chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nookdm.chat.data.Chat
import app.nookdm.chat.data.Group
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.SYS
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.Presence
import app.nookdm.chat.engine.previewOf
import java.text.Normalizer
import java.time.LocalTime
import kotlinx.coroutines.launch

private class Tab(val id: String, val icon: ImageVector)
private val TABS = listOf(Tab(Ui.HOME, Ic.msg), Tab(Ui.FRIENDS, Ic.users), Tab(Ui.STORE, Ic.shop), Tab(Ui.YOU, Ic.gear))

fun tabName(theme: String, tab: String): String = when (tab) {
    Ui.HOME -> when (theme) { "discord" -> "Messages"; "slack" -> "DMs"; "lantern" -> "Lights"; else -> "Chats" }
    Ui.FRIENDS -> when (theme) { "lantern" -> "Knocks"; "telegram" -> "Contacts"; else -> "Friends" }
    Ui.STORE -> if (theme == "lantern") "Shelf" else "Store"
    else -> if (theme in setOf("discord", "slack", "lantern")) "You" else "Settings"
}

// ============================================================ the frame of the four main screens
@Composable
fun MainScreen() {
    val s = skin; val u = ui
    BackHandler(u.tab != Ui.HOME) { u.tab = Ui.HOME }
    when (s.nav) {
        Nav.DRAWER -> {
            val drawer = rememberDrawerState(DrawerValue.Closed); val scope = rememberCoroutineScope()
            BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
            ModalNavigationDrawer({ ModalDrawerSheet(Modifier.width(306.dp), drawerContainerColor = s.card) { DrawerContent { scope.launch { drawer.close() } } } }, drawerState = drawer) { Frame { scope.launch { drawer.open() } } }
        }
        Nav.RAIL -> Row(Modifier.fillMaxSize().background(s.header)) { Rail(); Box(Modifier.weight(1f)) { Frame() } }
        else -> Frame()
    }
}

@Composable
private fun Frame(openDrawer: () -> Unit = {}) {
    val s = skin; val u = ui
    Box(Modifier.fillMaxSize().background(s.deep)) {
        Column(Modifier.fillMaxSize()) {
            if (!(s.id == "telegram" && u.tab == Ui.YOU)) TopBar(u.tab, openDrawer)
            Box(Modifier.weight(1f)) { when (u.tab) { Ui.HOME -> HomeTab(); Ui.FRIENDS -> FriendsTab(); Ui.STORE -> StoreTab(); else -> SettingsTab() } }
            if (s.nav == Nav.TABS || s.nav == Nav.CHIPS) BottomTabs()
        }
        val lift = when (s.nav) { Nav.TABS, Nav.CHIPS -> 82.dp; Nav.PILL -> 86.dp; else -> 20.dp }
        if (u.tab == Ui.HOME && s.nav !in setOf(Nav.NONE, Nav.LAMP, Nav.RAIL)) Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = lift).shadow(6.dp, RoundedCornerShape(if (s.id == "whatsapp" || s.id == "signal") 17.dp else 28.dp)).background(s.accent).clickable(onClickLabel = "New chat") { u.newMenu() }.size(56.dp), Alignment.Center) {
            Icon(if (s.id == "telegram" || s.id == "signal") Ic.edit else Ic.useradd, "New chat", Modifier.size(25.dp), s.onAccent)
        }
        when (s.nav) { Nav.PILL -> Box(Modifier.align(Alignment.BottomCenter)) { PillTabs() }; Nav.LAMP -> Box(Modifier.align(Alignment.BottomCenter)) { Lamp() }; else -> Unit }
    }
}

/** Room at the end of a list, so floating bars never cover the last row. */
val endSpace: PaddingValues @Composable get() = PaddingValues(bottom = when (skin.nav) { Nav.PILL -> 110.dp; Nav.LAMP -> 120.dp; Nav.TABS, Nav.CHIPS -> 84.dp; else -> 96.dp })

@Composable private fun badge(tab: String) = when (tab) { Ui.HOME -> snap.unread; Ui.FRIENDS -> snap.requests.size; else -> 0 }

@Composable
private fun BottomTabs() {
    val s = skin; val u = ui; val wa = s.nav == Nav.CHIPS
    Column(Modifier.background(if (wa) s.deep else Color(0xFF17181B)).navigationBarsPadding()) {
        Line()
        Row(Modifier.fillMaxWidth().height(if (wa) 66.dp else 58.dp)) {
            for (t in TABS) {
                val on = u.tab == t.id
                Column(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Tab) { u.tab = t.id }.semantics { selected = on }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Box {
                        Box(Modifier.clip(CircleShape).background(if (wa && on) Color(0xFF103529) else Color.Transparent).padding(horizontal = if (wa) 18.dp else 4.dp, vertical = if (wa) 4.dp else 0.dp)) {
                            if (t.id == Ui.YOU && !wa) MeAvatar(25.dp, status = true, deco = false, ring = Color(0xFF17181B)) else Icon(t.icon, null, Modifier.size(25.dp), if (on) s.bright else s.muted)
                        }
                        Count(badge(t.id), Modifier.align(Alignment.TopEnd).offset(if (wa) 0.dp else 8.dp, (-4).dp))
                    }
                    Txt(tabName(s.id, t.id), size = 11.5f, color = if (on) s.bright else s.muted, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1)
                }
            }
        }
    }
}

@Composable
private fun PillTabs() {
    val s = skin; val u = ui
    Row(Modifier.navigationBarsPadding().padding(14.dp).shadow(12.dp, CircleShape).background(Color(0xF0233040)).padding(5.dp)) {
        for (t in TABS) {
            val on = u.tab == t.id
            Box {
                Column(Modifier.clip(CircleShape).background(if (on) s.accent.copy(alpha = .3f) else Color.Transparent).clickable(role = Role.Tab) { u.tab = t.id }.semantics { selected = on }.width(76.dp).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(t.icon, null, Modifier.size(23.dp), if (on) s.link else s.soft)
                    Txt(tabName(s.id, t.id), size = 11f, color = if (on) s.link else s.soft, weight = FontWeight.Medium, lines = 1)
                }
                Count(badge(t.id), Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 2.dp))
            }
        }
    }
}

@Composable
private fun Rail() {
    val s = skin; val u = ui
    Column(Modifier.fillMaxHeight().width(66.dp).statusBarsPadding().navigationBarsPadding().padding(vertical = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(38.dp).background(Color.White, RoundedCornerShape(10.dp)), Alignment.Center) { Txt("N", size = 21f, color = s.header, weight = FontWeight.Black) }
        for (t in TABS.take(3)) RailTab(t, u.tab == t.id)
        Spacer(Modifier.weight(1f))
        RailTab(TABS[3], u.tab == Ui.YOU)
    }
}

@Composable
private fun RailTab(t: Tab, on: Boolean) {
    val s = skin; val u = ui
    Column(Modifier.clickable(role = Role.Tab) { u.tab = t.id }.semantics { selected = on }.width(66.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
        Box {
            Box(Modifier.size(40.dp).background(if (on) Color.White.copy(alpha = .22f) else Color.Transparent, RoundedCornerShape(10.dp)), Alignment.Center) { if (t.id == Ui.YOU) MeAvatar(30.dp, status = true, deco = false, ring = s.header) else Icon(t.icon, null, Modifier.size(22.dp), Color.White) }
            Count(badge(t.id), Modifier.align(Alignment.TopEnd).offset(5.dp, (-4).dp), Color(0xFFCD2553), Color.White)
        }
        Txt(tabName(s.id, t.id), size = 11f, color = Color.White.copy(alpha = if (on) 1f else .75f), weight = FontWeight.Bold, lines = 1)
    }
}

/** Lantern has no bar at all. One lamp opens a small fan of places. */
@Composable
private fun Lamp() {
    val s = skin; val u = ui
    var fan by remember { mutableStateOf(false) }
    BackHandler(fan) { fan = false }
    val icon = TABS.first { it.id == u.tab }.icon
    Column(Modifier.navigationBarsPadding().padding(bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        AnimatedVisibility(fan, enter = fadeIn() + scaleIn(transformOrigin = TransformOrigin(.5f, 1f)), exit = fadeOut() + scaleOut(transformOrigin = TransformOrigin(.5f, 1f))) {
            Row(Modifier.shadow(14.dp, RoundedCornerShape(26.dp)).background(s.card).padding(8.dp)) {
                for ((i, t) in TABS.withIndex()) Box(Modifier.offset(y = if (i == 0 || i == 3) 5.dp else 0.dp)) {
                    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (u.tab == t.id) s.hover else Color.Transparent).clickable(role = Role.Tab) { fan = false; u.tab = t.id }.width(72.dp).padding(vertical = 9.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                        Icon(t.icon, null, Modifier.size(24.dp), if (u.tab == t.id) s.link else s.soft); Txt(tabName(s.id, t.id), size = 12f, color = if (u.tab == t.id) s.link else s.soft, weight = FontWeight.SemiBold, lines = 1)
                    }
                    Count(badge(t.id), Modifier.align(Alignment.TopEnd).padding(end = 10.dp, top = 3.dp))
                }
            }
        }
        Box {
            Box(Modifier.drawBehind { drawCircle(Brush.radialGradient(listOf(Color(0x66FF9A3C), Color.Transparent), radius = size.width), size.width) }.clip(RoundedCornerShape(50, 50, 46, 46)).background(Brush.verticalGradient(listOf(Color(0xFFE08A34), s.accent))).clickable(onClickLabel = "Menu") { fan = !fan }.size(62.dp), Alignment.Center) { Icon(if (fan) Ic.x else icon, "Menu", Modifier.size(27.dp), Color.White) }
            if (!fan) Count(snap.unread + snap.requests.size, Modifier.align(Alignment.TopEnd), Color(0xFFFFE2B8), Color(0xFF3A1D06))
        }
    }
}

@Composable
private fun DrawerContent(close: () -> Unit) {
    val s = skin; val u = ui; val x = snap; val me = x.me
    Box(Modifier.fillMaxWidth().height(172.dp)) {
        BannerOf(me, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, s.card))))
        Column(Modifier.align(Alignment.BottomStart).clickable { close(); u.profile("me") }.padding(18.dp), Arrangement.spacedBy(4.dp)) { MeAvatar(60.dp, status = true, ring = s.card, animate = true); Name(me, size = 18f); Txt(me.username, size = 13.5f, color = s.soft) }
    }
    val go = { f: () -> Unit -> close(); f() }
    Item(Ic.msg, "Chats", onClick = { go { u.tab = Ui.HOME } }) { Count(x.unread) }
    Item(Ic.users, "Friends", onClick = { go { u.tab = Ui.FRIENDS } }) { Count(x.requests.size) }
    Item(Ic.useradd, "Add friend", onClick = { go { u.addFriend() } })
    Item(Ic.plus, "New group", onClick = { go { u.groupMenu() } })
    Item(Ic.shop, "Store", onClick = { go { u.tab = Ui.STORE } })
    Item(Ic.gear, "Settings", onClick = { go { u.tab = Ui.YOU } })
}

// ============================================================ title bars
@Composable
private fun TopBar(tab: String, openDrawer: () -> Unit) {
    val s = skin; val u = ui; val x = snap
    val home = tab == Ui.HOME; val adds = home || tab == Ui.FRIENDS; val name = tabName(s.id, tab)
    @Composable fun Bar(bg: Color, height: Int = 58, content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().background(bg).statusBarsPadding().height(height.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    @Composable fun Add(tint: Color = s.bright) = IconBtn(Ic.useradd, "Add friend", tint = tint) { u.addFriend() }
    when (s.id) {
        "discord" -> Bar(s.deep, 62) { Txt(name, Modifier.padding(start = 8.dp).weight(1f), 24f, s.bright, s.titleWeight, 1); if (adds) Chip("Add Friend", icon = Ic.useradd) { u.addFriend() }; Spacer(Modifier.width(6.dp)) }
        "whatsapp" -> Bar(s.header) { Txt(name, Modifier.padding(start = 10.dp).weight(1f), 22f, Color.White, s.titleWeight, 1); if (adds) Add(Color.White); if (home) IconBtn(Ic.dots, "Menu", tint = Color.White) { u.mainMenu(x) } }
        "telegram" -> Column(Modifier.background(s.header)) { Bar(s.header) { IconBtn(Ic.menu, "Settings", tint = s.bright) { u.tab = Ui.YOU }; Txt(if (home) "Nook" else name, Modifier.padding(start = 14.dp).weight(1f), 21f, s.bright, s.titleWeight, 1); if (adds) Add() }; if (home) FolderTabs() }
        "signal" -> Bar(s.deep, 60) {
            Box(Modifier.clip(CircleShape).clickable(onClickLabel = "Menu", onClick = openDrawer).semantics { contentDescription = "Menu" }.padding(7.dp)) { MeAvatar(32.dp, deco = false) }
            Txt(name, Modifier.padding(start = 12.dp).weight(1f), 21f, s.bright, s.titleWeight, 1); if (adds) Add(); if (home) IconBtn(Ic.dots, "More", tint = s.bright) { u.mainMenu(x) }
        }
        "imessage" -> Column {
            Bar(s.deep, 50) {
                if (home) { Row(Modifier.clip(CircleShape).clickable { u.mainMenu(x) }.padding(8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Txt("Menu", size = 17f, color = s.accent); Count(x.requests.size) }; Spacer(Modifier.weight(1f)); IconBtn(Ic.compose, "New message", tint = s.accent) { u.newMenu() } }
                else { Row(Modifier.clip(CircleShape).clickable { u.tab = Ui.HOME }.padding(6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Icon(Ic.back, "Back", Modifier.size(23.dp), s.accent); Txt("Messages", size = 17f, color = s.accent); Count(x.unread) }; Spacer(Modifier.weight(1f)); if (adds) Add(s.accent) }
            }
            Txt(if (home) "Messages" else name, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), 33f, s.bright, s.titleWeight, 1)
        }
        "slack" -> Bar(s.header) { Txt(if (home) "Nook" else name, Modifier.padding(start = 6.dp).weight(1f), 20f, Color.White, s.titleWeight, 1); if (home) IconBtn(Ic.plus, "New chat", tint = Color.White) { u.newMenu() } else if (adds) Add(Color.White) }
        else -> Bar(s.deep, 78) {
            Column(Modifier.padding(start = 10.dp).weight(1f)) { Txt(greeting(), size = 14f, color = s.muted, weight = FontWeight.SemiBold); Txt(if (home) lights(x) else name, size = 28f, color = s.bright, weight = s.titleWeight, lines = 1) }
            if (adds) Add(); if (home) IconBtn(Ic.users, "New group", tint = s.bright) { u.groupMenu() }
        }
    }
}

private fun greeting() = when (LocalTime.now().hour) { in 0..4 -> "Still up"; in 5..11 -> "Morning"; in 12..17 -> "Afternoon"; else -> "Evening" }
private fun lights(x: Snap): String { val n = x.friends.count { !it.blocked && x.presence(it).status != "offline" }; return when (n) { 0 -> "All dark"; 1 -> "1 light on"; else -> "$n lights on" } }

private val FILTERS = listOf("all" to "All", "unread" to "Unread", "people" to "People", "groups" to "Groups")

@Composable
private fun FolderTabs() {
    val s = skin; val u = ui
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
        for ((k, n) in FILTERS) {
            val on = u.filter == k
            Column(Modifier.clickable(role = Role.Tab) { u.filter = k }.padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.height(41.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Txt(n, size = 14.5f, color = if (on) s.link else s.muted, weight = FontWeight.Medium); if (k == "unread") Count(snap.unread) }
                Box(Modifier.width(38.dp).height(3.dp).background(if (on) s.link else Color.Transparent, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)))
            }
        }
    }
}

// ============================================================ the chat list
private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKD).lowercase()

@Composable
private fun HomeTab() {
    val s = skin; val u = ui; val x = snap
    val q = u.query.trim()
    val found by produceState(emptyList<Message>(), q, x.lasts) { value = if (q.length < 2) emptyList() else u.graph.repo.db.messages().findAll(like(q)) }
    val filters = s.id in setOf("whatsapp", "telegram", "signal")
    val rows = remember(x.chats, u.filter, filters, x.lasts) { if (!filters) x.chats else x.chats.filter { c -> when (u.filter) { "unread" -> c.unread > 0; "people" -> c is Person; "groups" -> c is Group; else -> true } } }
    val top: @Composable () -> Unit = {
        Column {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) { SearchField(u.query, { u.query = it }) }
            if (x.keys.gemini.isBlank()) Notice("Friends need a free Gemini key before they can text back.", "Add key") { u.page("keys") }
            if (x.requests.isNotEmpty() && q.isEmpty() && s.id != "slack") RequestBar(x.requests)
        }
    }
    if (q.isNotEmpty()) {
        val people = x.chats.filter { c -> plain(c.title + " " + ((c as? Person)?.run { "$name $username" } ?: "")).contains(plain(q)) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = endSpace) {
            item("top") { top() }
            if (people.isNotEmpty()) item("l1") { Label("Chats") }
            items(people, { it.id }) { ChatRow(it) }
            if (found.isNotEmpty()) item("l2") { Label("Messages") }
            items(found, { "m" + it.id }) { m ->
                val c = x.chat(m.chatId) ?: return@items
                RowBox(Modifier.clickable { u.open(c.id, m.id) }) { ChatAvatar(c, 42.dp); Column(Modifier.weight(1f)) { Row { Txt(x.name(m.sender) + if (c is Group) " in ${c.name}" else "", Modifier.weight(1f), 15f, s.bright, FontWeight.SemiBold, 1); Txt(Clock.ago(m.ts, x.now), size = 12f, color = s.muted) }; Txt(m.text, size = 14f, color = s.muted, lines = 2) } }
            }
            if (people.isEmpty() && found.isEmpty()) item("none") { Empty("", "Nothing matches \"$q\".") }
        }
        return
    }
    if (x.chats.isEmpty()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = endSpace) {
            item { top() }
            item { Empty("No friends here yet", if (x.requests.isNotEmpty()) "Someone already found you. Have a look." else "Up to two people a day find you and send a request. You can also send one yourself.") { Spacer(Modifier.height(10.dp)); if (x.requests.isNotEmpty()) Btn("See requests") { u.go(Ui.FRIENDS) } else Btn("Add Friend", icon = Ic.useradd) { u.addFriend() } } }
        }
        return
    }
    if (s.id == "lantern") { LanternHome(top); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = endSpace) {
        item("top") { top() }
        when (s.id) {
            "slack" -> slackHome(x, u)
            "discord" -> { item("act") { ActiveNow() }; item("lab") { Label("Direct Messages") }; items(rows, { it.id }) { ChatRow(it, Modifier.animateItem()) } }
            else -> {
                if (s.id == "whatsapp" || s.id == "signal") item("chips") { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) { for ((k, n) in FILTERS) Chip(n, u.filter == k, count = if (k == "unread") x.unread else 0) { u.filter = k } } }
                items(rows, { it.id }) { ChatRow(it, Modifier.animateItem()) }
                if (rows.isEmpty()) item("none") { Empty("", if (u.filter == "unread") "You're all caught up." else "Nothing here yet.") }
                if (s.id == "whatsapp") item("foot") { Row(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(Ic.lock, null, Modifier.size(13.dp), s.muted); Txt("Your chats are saved on this phone", size = 12.5f, color = s.muted) } }
            }
        }
    }
}

@Composable
private fun Notice(text: String, action: String, go: () -> Unit) = Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(skin.corner)).background(skin.card).padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(text, Modifier.weight(1f), 14.5f); Btn(action, small = true, onClick = go) }

@Composable
private fun RequestBar(list: List<Person>) {
    val u = ui
    Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(skin.corner)).background(skin.card).clickable { u.go(Ui.FRIENDS) }.padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Stack(list, 30); Txt(if (list.size == 1) "${list[0].name} wants to be friends" else "${list.size} friend requests", Modifier.weight(1f), 15f, skin.bright, FontWeight.SemiBold, 2); Next()
    }
}

@Composable
fun Stack(list: List<Person>, size: Int) = Row(horizontalArrangement = Arrangement.spacedBy((-size / 3).dp)) { for (p in list.take(3)) Box(Modifier.background(skin.card, CircleShape).padding(2.dp)) { Avatar(p, size.dp, deco = false) } }

/** Everyone who is around, people doing something first. */
@Composable
private fun ActiveNow() {
    val s = skin; val u = ui; val x = snap
    val on = remember(x.friends, x.now) { x.friends.filter { !it.blocked }.map { it to x.presence(it) }.filter { it.second.status != "offline" }.sortedByDescending { it.second.rich != null } }
    if (on.isEmpty()) return
    val lantern = s.id == "lantern"
    Column {
        if (!lantern) Label("Active now") else Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(1.dp).background(Color(0xFF35504F)))
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(on, { it.first.id }) { (p, pr) -> if (lantern) HangingLantern(p, pr) { u.open(p.id) } else ActiveCell(p, pr) { u.open(p.id) } } }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun ActiveCell(p: Person, pr: Presence, go: () -> Unit) {
    val s = skin; val rich = pr.rich
    Row(Modifier.clip(RoundedCornerShape(16.dp)).background(s.card).clickable(onClick = go).width(if (rich != null) 206.dp else 128.dp).padding(10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Avatar(p, 40.dp, status = pr.status, ring = s.card)
        Column(Modifier.weight(1f)) { Txt(p.shown, size = 14f, color = s.bright, weight = FontWeight.SemiBold, lines = 1); if (rich != null) Txt(rich.line(snap.now), size = 12f, color = Online, lines = 2) else Txt(pr.text.ifEmpty { "Around" }, size = 12f, color = s.muted, lines = 1) }
    }
}

@Composable
private fun HangingLantern(p: Person, pr: Presence, go: () -> Unit) {
    val s = skin; val lit = pr.rich != null
    val swing = if (lit && LocalMotion.current) rememberInfiniteTransition(label = "sway").animateFloat(-3f, 3f, infiniteRepeatable(tween(4500), RepeatMode.Reverse), label = "sway") else null
    Column(Modifier.width(82.dp).graphicsLayer { transformOrigin = TransformOrigin(.5f, 0f); rotationZ = swing?.value ?: 0f }.clickable(onClick = go), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(1.dp).height(20.dp).background(Color(0xFF4D6B69)))
        Box(Modifier.drawBehind { if (lit) drawCircle(Brush.radialGradient(listOf(Color(0x59FF9A3C), Color.Transparent), radius = size.width * .8f), size.width * .8f) }.size(66.dp).background(if (lit) Brush.radialGradient(listOf(Color(0xFFA4561B), Color(0xFF4A2A12))) else Brush.verticalGradient(listOf(s.card, s.hover)), RoundedCornerShape(46, 46, 42, 42)), Alignment.Center) { Avatar(p, 44.dp, status = pr.status, ring = if (lit) Color(0xFF7A4218) else s.card) }
        Txt(p.shown, Modifier.padding(top = 5.dp), 13f, s.bright, FontWeight.SemiBold, 1)
        if (lit) Txt(pr.rich!!.track?.title ?: pr.rich.name, size = 11.5f, color = s.link, lines = 1)
    }
}

@Composable
private fun LanternHome(top: @Composable () -> Unit) {
    val x = snap
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 120.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("top", { GridItemSpan(2) }) { top() }
        item("act", { GridItemSpan(2) }) { ActiveNow() }
        items(x.chats, { it.id }) { ChatRow(it, Modifier.animateItem()) }
    }
}

private fun LazyListScope.slackHome(x: Snap, u: Ui) {
    val un = x.chats.filter { it.unread > 0 && !it.muted }; val rest = x.chats - un.toSet()
    item("tiles") {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(9.dp)) {
            SlackTile(Ic.users, "Requests", "${x.requests.size} new") { u.go(Ui.FRIENDS) }
            SlackTile(Ic.smile, "Status", statusName(x.me.status)) { u.page("status") }
            SlackTile(Ic.key, "Gemini", x.geminiState()) { u.page("keys") }
        }
    }
    if (un.isNotEmpty()) { item("u") { Label("Unread") }; items(un, { it.id }) { ChatRow(it, Modifier.animateItem()) } }
    val gs = rest.filterIsInstance<Group>()
    if (gs.isNotEmpty()) { item("g") { Label("Groups") }; items(gs, { it.id }) { ChatRow(it, Modifier.animateItem()) } }
    item("ng") { SlackAdd("New group") { u.groupMenu() } }
    item("d") { Label("Direct messages") }
    items(rest.filterIsInstance<Person>(), { it.id }) { ChatRow(it, Modifier.animateItem()) }
    item("af") { SlackAdd("Add friend") { u.addFriend() } }
}

@Composable
private fun RowScope.SlackTile(icon: ImageVector, title: String, note: String, go: () -> Unit) = Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(skin.card).clickable(onClick = go).padding(11.dp), Arrangement.spacedBy(2.dp)) { Icon(icon, null, Modifier.size(20.dp), skin.soft); Txt(title, Modifier.padding(top = 5.dp), 13.5f, skin.bright, FontWeight.Black, 1); Txt(note, size = 12f, color = skin.muted, lines = 1) }

@Composable
private fun SlackAdd(text: String, go: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = go).padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Ic.plus, null, Modifier.size(20.dp), skin.muted); Txt(text, size = 15.5f, color = skin.muted) }

@Composable
private fun RowBox(modifier: Modifier, content: @Composable RowScope.() -> Unit) = Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (snap.settings.compact) 6.dp else 10.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically, content)

/** One row of the chat list. Every theme builds its own. */
@Composable
fun ChatRow(c: Chat, modifier: Modifier = Modifier) {
    val s = skin; val u = ui; val x = snap
    val m = x.lasts[c.id]; val typing = x.typing(c.id); val un = c.unread > 0; val tight = x.settings.compact
    val mine = m?.mine == true && typing.isEmpty()
    val body = when {
        typing.isNotEmpty() -> if (c is Group) "${x.name(typing)} is typing..." else "typing..."
        m != null -> (if (c is Group && !m.mine && m.sender != SYS) x.name(m.sender) + ": " else "") + previewOf(m).replace('\n', ' ')
        c is Person && c.blocked -> "Blocked"
        else -> "Say hi"
    }
    val tap = modifier.combinedClickable(onLongClickLabel = "Options", onLongClick = { u.buzz(12); u.chatMenu(c) }) { u.open(c.id) }
    val nameColor = if (c.muted && !un) s.muted else s.bright
    val bodyColor = if (typing.isNotEmpty()) (if (s.id == "whatsapp") s.accent else s.link) else if (un && !c.muted) s.text else s.muted
    @Composable fun Title(modifier: Modifier = Modifier, size: Float = 16.5f, w: FontWeight = FontWeight.SemiBold) = if (c is Person) Name(c, modifier, size, nameColor, w, animate = false) else Txt(c.title, modifier, size, nameColor, w, 1)
    @Composable fun Muted() { if (c.muted) Icon(Ic.mute, "Muted", Modifier.size(15.dp), s.muted) }
    @Composable fun Body(modifier: Modifier = Modifier, size: Float = 14.5f, lines: Int = 1, prefix: String = "") = Txt(prefix + body, modifier, size, bodyColor, if (un && !c.muted && s.id != "whatsapp") FontWeight.SemiBold else null, lines)
    val countBg = if (c.muted) s.button else if (s.id == "discord") Danger else if (s.id == "telegram") Color(0xFF4082BC) else s.accent
    val countFg = if (c.muted || s.id == "discord") Color.White else s.onAccent
    val time = m?.let { if (s.id == "discord" || s.id == "lantern") Clock.ago(it.ts, x.now) else Clock.row(it.ts, x.now) } ?: ""
    when (s.id) {
        "whatsapp" -> RowBox(tap) {
            ChatAvatar(c, if (tight) 42.dp else 51.dp, typing = false)
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Title(Modifier.weight(1f), 17f, FontWeight.Medium); Txt(time, size = 12.5f, color = if (un && !c.muted) s.accent else s.muted) }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { if (mine) Ticks(m!!, c, x.now); Body(Modifier.weight(1f)); Muted(); Count(c.unread, bg = countBg, fg = countFg) }
            }
        }
        "telegram" -> Column(tap) {
            Row(Modifier.padding(start = 12.dp, end = 14.dp).height(if (tight) 62.dp else 74.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                ChatAvatar(c, if (tight) 46.dp else 55.dp, status = c is Person && x.presence(c).status == "online", ring = s.deep)
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Title(Modifier.weight(1f, false), 16.5f, FontWeight.Medium); Muted() }; if (mine) Ticks(m!!, c, x.now, plain = Color(0xFF7EB8EA)); Txt(time, size = 12.5f, color = s.muted) }
                    Row(verticalAlignment = Alignment.CenterVertically) { if (mine) Txt("You: ", size = 14.5f, color = s.link); Body(Modifier.weight(1f)); Count(c.unread, bg = countBg, fg = countFg) }
                }
            }
            Line(Modifier.padding(start = 79.dp))
        }
        "signal" -> RowBox(tap) {
            ChatAvatar(c, if (tight) 40.dp else 48.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Title(Modifier.weight(1f, false), 16f); Muted() }; Txt(time, size = 12.5f, color = s.muted) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Body(Modifier.weight(1f), 14f, 2, if (mine) "You: " else ""); if (mine) Ticks(m!!, c, x.now, Modifier.padding(top = 4.dp)); Count(c.unread, bg = countBg, fg = countFg) }
            }
        }
        "imessage" -> Row(tap.padding(end = 14.dp).height(if (tight) 66.dp else 78.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(24.dp), Alignment.Center) { if (un) Box(Modifier.size(10.dp).background(s.accent, CircleShape).semantics { contentDescription = "Unread" }) }
            ChatAvatar(c, 47.dp); Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Spacer(Modifier.height(if (tight) 7.dp else 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Title(Modifier.weight(1f, false), 16.5f); Muted() }; Txt(time, size = 14f, color = s.muted); Icon(Ic.next, null, Modifier.size(14.dp), s.muted) }
                Body(size = 14.5f, lines = if (tight) 1 else 2); Spacer(Modifier.weight(1f)); Line()
            }
        }
        "slack" -> Row(tap.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (tight) 5.dp else 8.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            ChatAvatar(c, 27.dp, status = true); Row(Modifier.weight(1f), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Title(Modifier.weight(1f, false), 16f, if (un && !c.muted) FontWeight.Black else FontWeight.Normal)
                Txt(if (typing.isNotEmpty()) "typing..." else if (c is Person) x.line(c) else "", Modifier.weight(1f, false), 13f, s.muted, lines = 1)
            }
            Muted(); Count(c.unread, bg = if (c.muted) s.button else Color(0xFFCD2553), fg = Color.White)
        }
        "lantern" -> {
            val h = m?.let { heat(it.ts, x.now) } ?: 0f
            val bg = lerp(Color(0xFF18282B), Color(0xFF5A3716), h)
            Column(modifier.glow(.3f * h).clip(RoundedCornerShape(22.dp, 22.dp, 22.dp, 7.dp)).background(bg).combinedClickable(onLongClickLabel = "Options", onLongClick = { u.buzz(12); u.chatMenu(c) }) { u.open(c.id) }.height(if (tight) 122.dp else 146.dp).padding(13.dp), Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.Top) { ChatAvatar(c, if (tight) 34.dp else 44.dp, status = true, ring = bg); Spacer(Modifier.weight(1f)); Muted(); if (un) Count(c.unread, bg = if (c.muted) s.button else Color(0xFFFFB35C), fg = if (c.muted) Color.White else Color(0xFF3A1D06)) else Txt(time, size = 12f, color = s.muted) }
                Title(size = 16f, w = FontWeight.ExtraBold); Body(Modifier.weight(1f), 13.5f, 2, if (mine) "You: " else "")
            }
        }
        else -> Box(tap) {
            // A nameplate also tints the row behind it.
            val plate = (c as? Person)?.let { Catalog.find(Catalog.PLATE, it.plate) }
            if (plate != null) Box(Modifier.matchParentSize().padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(Brush.horizontalGradient(listOf(Color.Transparent, Color(plate.colors[1]).copy(alpha = .16f)))))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (tight) 5.dp else 9.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
                ChatAvatar(c, if (tight) 36.dp else 46.dp, status = true, typing = typing.isNotEmpty())
                Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Title(Modifier.weight(1f, false), 16f); Muted(); Spacer(Modifier.weight(.01f)); Txt(time, size = 12f, color = s.muted) }
                    val live = (c as? Person)?.let { x.presence(it).line(x.now) } ?: "${(c as Group).members.size + 1} members"
                    if (live.isNotEmpty()) Txt(live, size = 12.5f, color = if ((c as? Person)?.let { x.presence(it).rich } != null) Online else s.muted, lines = 1)
                    Body(size = 14f, prefix = if (mine) "You: " else "")
                }
                Count(c.unread, bg = countBg, fg = countFg)
            }
        }
    }
}

fun Ui.chatMenu(c: Chat) = show(Sheet.Menu(c.title, buildList {
    add(Option(if (c.muted) Ic.bell else Ic.mute, if (c.muted) "Unmute" else "Mute") { closeAll(); toggleMute(c) })
    if (c is Person) {
        add(Option(Ic.user, "View profile") { closeAll(); profile(c.id) })
        add(Option(Ic.edit, "Nickname") { closeAll(); show(Sheet.Nick(c.id)) })
        add(Option(Ic.ban, if (c.blocked) "Unblock" else "Block", danger = !c.blocked) { closeAll(); toggleBlock(c) })
        add(Option(Ic.trash, "Remove friend", danger = true) { closeAll(); unfriend(c) })
    } else { add(Option(Ic.users, "Group details") { closeAll(); show(Sheet.GroupInfo(c.id)) }); add(Option(Ic.trash, "Leave group", danger = true) { closeAll(); leave(c as Group) }) }
}))

// ============================================================ friends and requests
@Composable
private fun FriendsTab() {
    val s = skin; val u = ui; val x = snap
    val all = remember(x.friends) { x.friends.filter { !it.blocked }.sortedBy { plain(it.shown) } }
    val blocked = x.friends.filter { it.blocked }
    androidx.compose.runtime.LaunchedEffect(x.requests.size) { u.model.run { for (r in x.requests) if (!r.requestSeen) u.graph.repo.editPerson(r.id) { it.copy(requestSeen = true) } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = endSpace) {
        item("tabs") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
                for ((k, n, c) in listOf(Triple("in", "Incoming", x.requests.size), Triple("out", "Pending", x.outgoing.size), Triple("all", "All", 0), Triple("bl", "Blocked", blocked.size))) Chip(n, u.requestTab == k, count = c) { u.requestTab = k }
            }
        }
        val add: @Composable () -> Unit = { Spacer(Modifier.height(10.dp)); Btn("Add Friend", icon = Ic.useradd) { u.addFriend() } }
        when (u.requestTab) {
            "in" -> if (x.requests.isEmpty()) item { Empty("Nobody new right now", "People find you on their own, up to two a day.") } else items(x.requests, { it.id }) { RequestCard(it) }
            "out" -> if (x.outgoing.isEmpty()) item { Empty("Nothing pending", "Requests you send wait here until they answer.", action = add) } else items(x.outgoing, { it.id }) { p ->
                RowBox(Modifier.clickable { u.profile(p.id) }) {
                    // Until they accept, all you know is the username.
                    DefaultPicture(p.hue, Modifier.size(42.dp), p.username); Column(Modifier.weight(1f)) { Txt(p.username, size = 16f, color = s.bright, weight = FontWeight.SemiBold, lines = 1); Txt("Sent ${Clock.ago(p.requestAt, x.now).let { if (it == "now") "just now" else "$it ago" }}", size = 13.5f, color = s.muted) }
                    IconBtn(Ic.x, "Cancel request") { u.drop(p) }
                }
            }
            else -> {
                val list = if (u.requestTab == "bl") blocked else all
                if (list.isEmpty()) item { if (u.requestTab == "bl") Empty("Nobody blocked", "Blocked friends can't text you until you unblock them.") else Empty("No friends yet", "Send a request, or wait for one.", action = add) }
                items(list, { it.id }) { p ->
                    RowBox(Modifier.clickable { u.profile(p.id) }) {
                        Avatar(p, 42.dp, status = if (p.blocked) "" else x.presence(p).status); Column(Modifier.weight(1f)) { Name(p, animate = false); Txt(if (p.blocked) "Blocked" else x.line(p), size = 13.5f, color = s.muted, lines = 1) }
                        if (p.blocked) Btn("Unblock", tone = Tone.SOFT, small = true) { u.toggleBlock(p) } else IconBtn(Ic.msg, "Message") { u.open(p.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RequestCard(p: Person) {
    val s = skin; val u = ui; val x = snap; val mu = x.mutuals(p)
    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(s.corner)).background(s.card).clickable { u.profile(p.id) }.padding(14.dp), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.Top) {
            Avatar(p, 50.dp, ring = s.card)
            Column(Modifier.weight(1f)) {
                Name(p, size = 17f); Txt(p.username, size = 14f, color = s.muted, lines = 1)
                Row(Modifier.padding(top = 5.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { if (mu.isNotEmpty()) Stack(mu, 20); Txt(if (mu.isEmpty()) "No mutual friends" else if (mu.size == 1) "Mutual friend: ${mu[0].shown}" else "${mu.size} mutual friends", size = 13f, color = s.soft) }
            }
            Txt(Clock.ago(p.requestAt, x.now), size = 12.5f, color = s.muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Accept", Modifier.weight(1f), if (s.id == "discord") Tone.GOOD else Tone.MAIN) { u.accept(p) }; Btn("Ignore", Modifier.weight(1f), Tone.SOFT) { u.drop(p) } }
    }
}

@Composable
fun AddFriendScreen() {
    val s = skin; val u = ui; val x = snap
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val go = { if (!busy && name.isNotBlank()) { busy = true; u.scope.launch { val r = u.graph.social.request(name); result = r; busy = false; if (r.first) { name = ""; u.buzz(12); u.sound("claim") } } } }
    Column(Modifier.fillMaxSize().background(s.deep).statusBarsPadding()) {
        PageBar("Add by Username")
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Txt("Add your friend on Nook", Modifier.fillMaxWidth(), 23f, s.bright, FontWeight.ExtraBold, align = TextAlign.Center)
            Txt("Who would you like to add as a friend?", Modifier.fillMaxWidth(), 15f, s.soft, align = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Field(name, { name = it; result = null }, label = "Username", hint = "Enter a username", max = 33, plain = true, focus = focus, note = result?.second ?: "By the way, your username is **${x.me.username}**.", noteColor = result?.let { if (it.first) Online else Danger } ?: s.muted, onDone = go)
            Btn("Send Friend Request", Modifier.fillMaxWidth(), enabled = name.isNotBlank() && !busy, onClick = go)
        }
    }
}
