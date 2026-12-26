package app.nookdm.chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.launch

private class Tab(val id: String, val icon: ImageVector)
private val TABS = listOf(Tab(Ui.HOME, Ic.msg), Tab(Ui.FRIENDS, Ic.users), Tab(Ui.STORE, Ic.shop), Tab(Ui.YOU, Ic.gear))
private val SIGNAL_TABS = listOf(TABS[0], Tab(Ui.CALLS, Ic.phone), Tab(Ui.STORIES, Ic.story), TABS[1], TABS[2])

fun tabName(theme: String, tab: String): String = when (tab) {
    Ui.HOME -> if (theme == "discord") "Messages" else "Chats"
    Ui.FRIENDS -> if (theme == "telegram") "Contacts" else "Friends"
    Ui.STORE -> if (theme == "discord") "Shop" else "Store"
    Ui.STORIES -> "Stories"
    Ui.CALLS -> "Calls"
    else -> "Settings"
}

// ============================================================ the frame of the main screens
@Composable
fun MainScreen() {
    val s = skin; val u = ui
    // Only Signal has these tabs, so another theme starts with the chats.
    LaunchedEffect(s.id) { if ((u.tab == Ui.STORIES || u.tab == Ui.CALLS) && s.id != "signal") u.tab = Ui.HOME }
    BackHandler(u.tab != Ui.HOME) { u.tab = Ui.HOME }
    BackHandler(u.tab == Ui.HOME && (u.searching || u.query.isNotEmpty() || u.filter != "all")) { u.searching = false; u.query = ""; u.filter = "all" }
    LaunchedEffect(u.tab) { u.lifted = false }
    val content: @Composable () -> Unit = { when (u.tab) { Ui.HOME -> HomeTab(); Ui.FRIENDS -> FriendsTab(); Ui.STORE -> StoreTab(); Ui.STORIES -> StoriesTab(); Ui.CALLS -> CallList(); else -> SettingsTab() } }
    Box(Modifier.fillMaxSize().background(s.deep)) {
        when (s.nav) {
            Nav.RAIL -> if (u.tab == Ui.HOME) DiscordHome() else Column(Modifier.fillMaxSize()) { Box(Modifier.statusBarsPadding()) { PageBar(tabName(s.id, u.tab), close = true) { if (u.tab == Ui.FRIENDS) IconBtn(Ic.useradd, "Add friend", tint = s.bright, size = 22.dp) { u.addFriend() } } }; content() }
            Nav.BAR -> Column(Modifier.fillMaxSize()) {
                if (u.tab == Ui.YOU) Box(Modifier.background(if (u.lifted) s.card else s.deep).statusBarsPadding()) { PageBar("Settings", back = { u.tab = Ui.HOME }) } else SignalBar()
                Box(Modifier.weight(1f)) { content(); if (u.tab == Ui.HOME) SignalButtons(Modifier.align(Alignment.BottomEnd)) else if (u.tab == Ui.CALLS) NewCall(Modifier.align(Alignment.BottomEnd)) else if (u.tab == Ui.STORIES) Box(Modifier.align(Alignment.BottomEnd).padding(15.dp).shadow(4.dp, RoundedCornerShape(17.dp)).background(s.button).clickable(onClickLabel = "New story") { u.show(Sheet.NewStory) }.size(52.dp), Alignment.Center) { Icon(Ic.edit, "New story", Modifier.size(23.dp), s.bright) } }
                if (u.tab != Ui.YOU) SignalTabs()
            }
            Nav.GLASS -> {
                val frost = rememberFrost()
                Column(Modifier.fillMaxSize().frostSource(frost).background(s.deep)) { if (u.tab != Ui.YOU) TelegramBar(); Box(Modifier.weight(1f)) { content() } }
                if (u.tab == Ui.HOME) Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 88.dp).shadow(8.dp, CircleShape).background(s.accent).clickable(onClickLabel = "New chat") { u.newMenu() }.size(54.dp), Alignment.Center) { Icon(Ic.edit, "New chat", Modifier.size(24.dp), Color.White) }
                Box(Modifier.align(Alignment.BottomCenter)) { GlassTabs(frost) }
            }
        }
    }
}

/** Room at the end of a list, so floating bars never cover the last row. */
val endSpace: PaddingValues @Composable get() = PaddingValues(bottom = when (skin.nav) { Nav.GLASS -> 112.dp; Nav.BAR -> if (ui.tab == Ui.HOME) 150.dp else 40.dp; else -> 48.dp })

@Composable private fun badge(tab: String) = when (tab) { Ui.HOME -> snap.unread; Ui.FRIENDS -> snap.requests.size; Ui.STORIES -> snap.storytellers.count { snap.ring(it.id) == 1 }; else -> 0 }

/** Tells the bar above whether [state] has moved. */
@Composable
private fun Lift(state: LazyListState) { val u = ui; val up by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 } }; LaunchedEffect(up) { u.lifted = up } }

// ============================================================ Discord
@Composable
private fun DiscordHome() {
    val s = skin; val u = ui; val x = snap; val edge = Color(0xFF1C1C1F)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxSize().statusBarsPadding()) {
            Rail()
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 10.dp).border(1.dp, edge, RoundedCornerShape(topStart = 24.dp)).clip(RoundedCornerShape(topStart = 24.dp))) {
                Txt("Messages", Modifier.padding(start = 16.dp, top = 15.dp, bottom = 9.dp), 18f, s.bright, FontWeight.Bold)
                if (u.searching) Row(Modifier.padding(start = 14.dp, end = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { SearchField(u.query, { u.query = it }, Modifier.weight(1f), "Search", autoFocus()); IconBtn(Ic.x, "Close search", size = 20.dp, box = 42.dp) { u.searching = false; u.query = "" } }
                else Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp).height(34.dp), Arrangement.spacedBy(10.dp)) {
                    val box = RoundedCornerShape(9.dp)
                    Box(Modifier.size(34.dp).clip(box).border(1.dp, s.hover, box).clickable(onClickLabel = "Search") { u.searching = true }, Alignment.Center) { Icon(Ic.search, "Search", Modifier.size(18.dp), s.bright) }
                    Row(Modifier.weight(1f).fillMaxHeight().clip(box).background(Color(0xFF121212)).border(1.dp, edge, box).clickable { u.addFriend() }, Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(Ic.useradd, null, Modifier.size(18.dp), s.bright); Txt("Add Friends", size = 13.5f, color = s.bright, weight = FontWeight.SemiBold) }
                    Box(Modifier.size(34.dp).clip(box).background(s.accent).clickable(onClickLabel = "New chat") { u.newMenu() }, Alignment.Center) { Icon(Ic.plus, "New chat", Modifier.size(21.dp), Color.White) }
                }
                Box(Modifier.weight(1f)) { HomeTab() }
            }
        }
        UserBar(Modifier.align(Alignment.BottomCenter))
    }
}

/** Discord's server rail. In Nook it holds whoever wrote to you, your groups and the shop. */
@Composable
private fun Rail() {
    val s = skin; val u = ui; val x = snap; val shape = RoundedCornerShape(14.dp)
    @Composable fun Spot(label: String, pip: Int, badge: Int = 0, go: () -> Unit, content: @Composable BoxScope.() -> Unit) = Box(Modifier.fillMaxWidth().height(45.dp), Alignment.Center) {
        if (pip > 0) Box(Modifier.align(Alignment.CenterStart).size(3.5.dp, pip.dp).background(s.bright, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
        Box(Modifier.size(45.dp).clip(shape).clickable(onClickLabel = label, onClick = go).semantics { contentDescription = label }, Alignment.Center, content = content)
        if (badge > 0) Count(badge, Modifier.align(Alignment.BottomEnd).padding(end = 7.dp).offset(y = 4.dp).border(2.5.dp, Color.Black, CircleShape).padding(2.dp))
    }
    val people = x.chats.filterIsInstance<Person>().filter { it.unread > 0 && !it.muted }.take(4); val groups = x.chats.filterIsInstance<Group>()
    LazyColumn(Modifier.width(69.dp).fillMaxHeight(), contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        item("dm") { Spot("Messages", 40, go = { u.query = "" }) { Box(Modifier.fillMaxSize().background(s.accent), Alignment.Center) { Icon(Ic.msgFill, null, Modifier.size(24.dp), Color.White) } } }
        items(people, { it.id }) { p -> Spot(p.shown, 8, p.unread, { u.open(p.id) }) { Avatar(p, 45.dp, deco = false) } }
        if (groups.isNotEmpty()) item("line") { Box(Modifier.fillMaxWidth(), Alignment.Center) { Box(Modifier.size(30.dp, 1.5.dp).background(s.hover)) } }
        items(groups, { it.id }) { g -> val who = x.members(g); Spot(g.name, if (g.unread > 0 && !g.muted) 8 else 0, if (g.muted) 0 else g.unread, { u.open(g.id) }) { Box(Modifier.fillMaxSize().background(s.input), Alignment.Center) { if (who.isEmpty()) Txt(initial(g.name), size = 17f, color = s.bright) else GroupTile(who) } } }
        item("new") { Spot("New group", 0, go = { u.groupMenu() }) { Box(Modifier.fillMaxSize().background(s.input), Alignment.Center) { Icon(Ic.plus, null, Modifier.size(22.dp), Online) } } }
        item("shop") { Spot("Shop", 0, go = { u.tab = Ui.STORE }) { Box(Modifier.fillMaxSize().background(s.input), Alignment.Center) { Icon(Ic.shopFill, null, Modifier.size(22.dp), s.soft) } } }
    }
}

@Composable
private fun GroupTile(who: List<Person>) = Column(Modifier.padding(6.dp).fillMaxSize(), Arrangement.spacedBy(2.dp)) { for (two in who.take(4).chunked(2)) Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { for (p in two) Avatar(p, if (who.size <= 2) 15.dp else 14.dp, deco = false) } }

@Composable
private fun UserBar(modifier: Modifier) {
    val s = skin; val u = ui; val x = snap; val me = x.me
    Box(modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black, Color.Black))).navigationBarsPadding().padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 9.dp).fillMaxWidth().height(60.dp)) {
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(53.dp).clip(RoundedCornerShape(16.dp)).background(s.deep).border(1.dp, Color(0xFF1C1C1F), RoundedCornerShape(16.dp)).clickable(onClickLabel = "Your profile") { u.profile("me") }.padding(start = 68.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) { Name(me, Modifier.weight(1f, false), 14.5f, weight = FontWeight.Bold, animate = false); Icon(Ic.down2, null, Modifier.size(14.dp), s.soft) }; Txt(me.custom.ifEmpty { statusName(me.status) }, size = 12f, color = s.soft, lines = 1) }
            Box { IconBtn(Ic.bell, "Friend requests", tint = s.soft, size = 21.dp, box = 42.dp) { u.go(Ui.FRIENDS) }; Count(x.requests.size, Modifier.align(Alignment.TopEnd).padding(top = 2.dp)) }
            IconBtn(Ic.gearFill, "Settings", tint = s.soft, size = 21.dp, box = 42.dp) { u.tab = Ui.YOU }
        }
        MeAvatar(50.dp, Modifier.align(Alignment.BottomStart).padding(start = 0.dp).offset(x = 8.dp, y = (-5).dp), status = true, ring = Color.Black)
    }
}

// ============================================================ Signal
@Composable
private fun SignalBar() {
    val s = skin; val u = ui; val x = snap; val home = u.tab == Ui.HOME
    Row(Modifier.fillMaxWidth().background(if (u.lifted) s.card else s.deep).statusBarsPadding().height(64.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (home && u.searching) { IconBtn(Ic.back, "Close search", tint = s.bright, box = 48.dp) { u.searching = false; u.query = "" }; SearchField(u.query, { u.query = it }, Modifier.weight(1f).padding(end = 10.dp), "Search", autoFocus()); return@Row }
        Box(Modifier.clip(CircleShape).clickable(onClickLabel = "Settings") { u.tab = Ui.YOU }.semantics { contentDescription = "Settings" }.padding(start = 17.dp, end = 11.dp, top = 11.dp, bottom = 11.dp)) { MeAvatar(27.dp, deco = false) }
        Txt(if (home) "Nook" else tabName(s.id, u.tab), Modifier.padding(start = 13.dp).weight(1f), 22f, s.bright, lines = 1)
        if (home) { IconBtn(Ic.search, "Search", tint = s.bright) { u.searching = true }; Overflow() } else if (u.tab == Ui.FRIENDS) IconBtn(Ic.useradd, "Add friend", tint = s.bright) { u.addFriend() }
    }
}

/** Signal's menu opens right where its button is. */
@Composable
private fun Overflow() {
    val s = skin; val u = ui; var open by remember { mutableStateOf(false) }
    Box {
        IconBtn(Ic.dots, "More", Modifier.graphicsLayer { rotationZ = 90f }, tint = s.bright) { open = true }
        DropdownMenu(open, { open = false }, Modifier.widthIn(min = 206.dp), shape = RoundedCornerShape(18.dp), containerColor = s.sheet) {
            for ((icon, label, go) in listOf(Triple(Ic.users, "New group") { u.groupMenu() }, Triple(Ic.eyeRead, "Mark all read") { u.readAll() }, Triple(Ic.filter, if (u.filter == "unread") "Show all chats" else "Filter unread chats") { u.filter = if (u.filter == "unread") "all" else "unread" }, Triple(Ic.gear, "Settings") { u.tab = Ui.YOU }))
                Row(Modifier.fillMaxWidth().clickable { open = false; go() }.padding(horizontal = 16.dp, vertical = 11.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(icon, null, Modifier.size(22.dp), s.bright); Txt(label, size = 15.5f, color = s.bright) }
        }
    }
}

@Composable
private fun SignalButtons(modifier: Modifier) = Column(modifier.padding(end = 15.dp, bottom = 15.dp), Arrangement.spacedBy(14.dp)) {
    val s = skin; val u = ui; val shape = RoundedCornerShape(17.dp)
    Box(Modifier.shadow(4.dp, shape).background(s.card).clickable(onClickLabel = "Add friend") { u.addFriend() }.size(52.dp), Alignment.Center) { Icon(Ic.useradd, "Add friend", Modifier.size(23.dp), s.bright) }
    Box(Modifier.shadow(4.dp, shape).background(s.button).clickable(onClickLabel = "New chat") { u.newMenu() }.size(52.dp), Alignment.Center) { Icon(Ic.edit, "New chat", Modifier.size(23.dp), s.bright) }
}

@Composable
private fun SignalTabs() {
    val s = skin; val u = ui
    Row(Modifier.fillMaxWidth().background(s.card).navigationBarsPadding().height(72.dp)) {
        for (t in SIGNAL_TABS) {
            val on = u.tab == t.id
            Column(Modifier.weight(1f).fillMaxHeight().clickable(null, null, role = Role.Tab) { if (!on) u.tick(); u.tab = t.id }.semantics { selected = on }, Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Box { Box(Modifier.clip(CircleShape).background(if (on) s.button else Color.Transparent).padding(horizontal = 17.dp, vertical = 4.dp)) { Icon(if (on) when (t.id) { Ui.HOME -> Ic.msgFill; Ui.FRIENDS -> Ic.usersFill; Ui.STORIES -> Ic.story; Ui.CALLS -> Ic.phone; else -> Ic.shopFill } else t.icon, null, Modifier.size(23.dp), s.bright) }; Count(badge(t.id), Modifier.align(Alignment.TopEnd).offset(1.dp, (-4).dp), Color(0xFFD94A3D), Color.White) }
                Txt(tabName(s.id, t.id), size = 12f, color = s.bright, weight = if (on) FontWeight.Medium else null, lines = 1)
            }
        }
    }
}

// ============================================================ Telegram
@Composable
private fun TelegramBar() {
    val s = skin; val u = ui; val x = snap; val home = u.tab == Ui.HOME
    Column(Modifier.fillMaxWidth().background(s.deep).statusBarsPadding()) {
        Row(Modifier.height(54.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (home && u.searching) { SearchField(u.query, { u.query = it }, Modifier.weight(1f), "Search", autoFocus()); IconBtn(Ic.x, "Close search", tint = s.soft) { u.searching = false; u.query = "" }; return@Row }
            Txt(if (home) "Nook" else tabName(s.id, u.tab), Modifier.weight(1f), 21f, s.bright, FontWeight.SemiBold, 1)
            if (home) IconBtn(Ic.search, "Search", tint = s.bright) { u.searching = true } else if (u.tab == Ui.FRIENDS) IconBtn(Ic.useradd, "Add friend", tint = s.bright) { u.addFriend() }
        }
        if (home && !u.searching) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 7.dp)) {
            Row(Modifier.background(s.card, CircleShape).padding(3.dp)) {
                for ((k, n) in FILTERS) { val on = u.filter == k; Row(Modifier.clip(CircleShape).background(if (on) s.accent.copy(alpha = .24f) else Color.Transparent).clickable(role = Role.Tab) { u.filter = k }.semantics { selected = on }.padding(horizontal = 14.dp, vertical = 7.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Txt(n, size = 14f, color = if (on) s.link else s.soft, weight = FontWeight.Medium); if (k == "unread") Count(x.unread) } }
            }
        }
    }
}

private val FILTERS = listOf("all" to "All", "unread" to "Unread", "people" to "Personal", "groups" to "Groups")

@Composable
private fun GlassTabs(frost: Frost) {
    val s = skin; val u = ui
    Row(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 420.dp).fillMaxWidth().glass(frost, CircleShape, .6f).padding(5.dp)) {
        for (t in TABS) {
            val on = u.tab == t.id; val tint = if (on) s.link else s.text
            Box(Modifier.weight(1f)) {
                Column(Modifier.fillMaxWidth().clip(CircleShape).background(if (on) Color.White.copy(alpha = .1f) else Color.Transparent).clickable(role = Role.Tab) { if (!on) u.tick(); u.tab = t.id }.semantics { selected = on }.padding(vertical = 6.dp), Arrangement.spacedBy(1.dp), Alignment.CenterHorizontally) {
                    if (t.id == Ui.YOU) MeAvatar(24.dp, deco = false) else Icon(if (on) when (t.id) { Ui.HOME -> Ic.msgFill; Ui.FRIENDS -> Ic.usersFill; else -> Ic.shopFill } else t.icon, null, Modifier.size(24.dp), tint)
                    Txt(tabName(s.id, t.id), size = 11f, color = tint, weight = FontWeight.Medium, lines = 1)
                }
                Count(badge(t.id), Modifier.align(Alignment.TopCenter).offset(17.dp, 2.dp))
            }
        }
    }
}

@Composable
private fun autoFocus(): FocusRequester { val f = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { f.requestFocus() } }; return f }

// ============================================================ the chat list
private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKD).lowercase()

@Composable
private fun HomeTab() {
    val s = skin; val u = ui; val x = snap; val state = rememberLazyListState()
    if (s.id == "signal") Lift(state)
    val q = u.query.trim()
    val found by produceState(emptyList<Message>(), q, x.lasts) { value = if (q.length < 2) emptyList() else u.graph.repo.findAll(like(q)) }
    val rows = remember(x.chats, u.filter, s.id, x.lasts) { if (s.flat) x.chats else x.chats.filter { c -> when (u.filter) { "unread" -> c.unread > 0; "people" -> c is Person; "groups" -> c is Group; else -> true } } }
    val top: @Composable () -> Unit = {
        Column {
            if (x.keys.gemini.isBlank()) Notice("Friends need a free Gemini key before they can text back.", "Add key") { u.page("keys") }
            if (x.requests.isNotEmpty() && q.isEmpty()) RequestBar(x.requests)
        }
    }
    if (q.isNotEmpty()) {
        val people = x.chats.filter { c -> plain(c.title + " " + ((c as? Person)?.run { "$name $username" } ?: "")).contains(plain(q)) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = endSpace) {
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
    val year = recapReady()
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = if (s.flat) PaddingValues(bottom = 118.dp) else endSpace) {
        item("top") { top() }
        if (s.flat) item("act") { ActiveNow() }
        if (s.id == "telegram" && u.filter == "all") item("stories") { StoryRow() }
        if (year != null) item("recap") { RecapNote(year) }
        items(rows, { it.id }) { ChatRow(it, Modifier.animateItem()) }
        if (rows.isEmpty()) item("none") { Empty("", if (u.filter == "unread") "You're all caught up." else "Nothing here yet.") }
    }
}

@Composable
private fun Notice(text: String, action: String, go: () -> Unit) = Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(skin.corner)).background(skin.card).padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(text, Modifier.weight(1f), 14.5f); Btn(action, small = true, onClick = go) }

@Composable
private fun RequestBar(list: List<Person>) {
    val u = ui
    Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(skin.corner)).background(skin.card).clickable { u.go(Ui.FRIENDS) }.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Stack(list, 28); Txt(if (list.size == 1) "${list[0].name} wants to be friends" else "${list.size} friend requests", Modifier.weight(1f), 14.5f, skin.bright, FontWeight.Medium, 2); Next()
    }
}

@Composable
fun Stack(list: List<Person>, size: Int) = Row(horizontalArrangement = Arrangement.spacedBy((-size / 3).dp)) { for (p in list.take(3)) Box(Modifier.background(skin.card, CircleShape).padding(2.dp)) { Avatar(p, size.dp, deco = false) } }

/** Everyone who is around, people doing something first. */
@Composable
private fun ActiveNow() {
    val u = ui; val x = snap
    val on = remember(x.friends, x.now) { x.friends.filter { !it.blocked }.map { it to x.presence(it) }.filter { it.second.status != "offline" }.sortedByDescending { it.second.rich != null } }
    if (on.isEmpty()) return
    LazyRow(Modifier.padding(top = 3.dp, bottom = 9.dp), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) { items(on, { it.first.id }) { (p, pr) -> ActiveCell(p, pr) { u.open(p.id) } } }
}

@Composable
private fun ActiveCell(p: Person, pr: Presence, go: () -> Unit) {
    val s = skin; val rich = pr.rich; val shape = RoundedCornerShape(14.dp)
    Row(Modifier.clip(shape).background(Color(0xFF121212)).border(1.dp, Color(0xFF1C1C1F), shape).clickable(onClick = go).width(if (rich != null) 212.dp else 138.dp).height(60.dp).padding(horizontal = 11.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Avatar(p, 34.dp, status = pr.status, ring = Color(0xFF121212))
        Column(Modifier.weight(1f)) { Txt(p.shown, size = 13.5f, color = s.bright, weight = FontWeight.SemiBold, lines = 1); Txt(rich?.line(snap.now) ?: pr.text.ifEmpty { "Online" }, size = 12f, color = if (rich != null) s.soft else s.muted, lines = 1) }
        if (rich != null) Icon(if (rich.track != null) Ic.note else Ic.dice, null, Modifier.align(Alignment.Top).padding(top = 8.dp).size(13.dp), Online)
    }
}

@Composable
private fun RowBox(modifier: Modifier, content: @Composable RowScope.() -> Unit) = Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (snap.settings.compact) 6.dp else 10.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically, content)

/** One row of the chat list. Every theme builds its own. */
@Composable
fun ChatRow(c: Chat, modifier: Modifier = Modifier) {
    val s = skin; val u = ui; val x = snap
    val m = x.lasts[c.id]; val typing = x.typingLine(c); val un = c.unread > 0; val tight = x.settings.compact; val loud = un && !c.muted
    val mine = m?.mine == true && typing.isEmpty()
    val from = if (m == null || typing.isNotEmpty() || m.sender == SYS) "" else if (m.mine) "You: " else if (c is Group) x.name(m.sender) + ": " else ""
    val body = when { typing.isNotEmpty() -> typing; m != null -> previewOf(m).replace('\n', ' '); c is Person && c.blocked -> "Blocked"; else -> "Say hi" }
    val tap = modifier.combinedClickable(onLongClickLabel = "Options", onLongClick = { u.buzz(12); u.chatMenu(c) }) { u.open(c.id) }
    @Composable fun Title(modifier: Modifier, size: Float, color: Color, w: FontWeight?) = if (c is Person) Name(c, modifier, size, color, w ?: FontWeight.Normal, animate = false) else Txt(c.title, modifier, size, color, w, 1)
    @Composable fun Muted() { if (c.muted) Icon(Ic.mute, "Muted", Modifier.size(14.dp), s.muted) }
    when (s.id) {
        "telegram" -> Column(tap) {
            Row(Modifier.padding(start = 10.dp, end = 14.dp).height(if (tight) 62.dp else 72.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                StoryRing(c.id, if (tight) 46.dp else 54.dp) { ChatAvatar(c, it, status = c is Person && x.presence(c).status == "online", ring = s.deep, deco = false) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (c is Group) Icon(Ic.usersFill, "Group", Modifier.size(15.dp), s.bright); Title(Modifier.weight(1f, false), 16.5f, s.bright, FontWeight.Medium); Muted() }; if (mine) Ticks(m!!, c, tint = s.link); if (m != null) Txt(Clock.row(m.ts, x.now, s.id), size = 12.5f, color = s.muted) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f)) { if (from.isNotEmpty() && c is Group) Txt(from, size = 15f, color = s.link, lines = 1); Txt(body, size = 15f, color = if (typing.isNotEmpty()) s.link else s.muted, lines = 1) }; Count(c.unread, bg = if (c.muted) Color(0xFF3E4F60) else s.badge) }
                }
            }
            Line(Modifier.padding(start = 76.dp))
        }
        "signal" -> Row(tap.fillMaxWidth().padding(start = 23.dp, end = 19.dp).heightIn(min = if (tight) 62.dp else 78.dp).padding(vertical = 10.dp), Arrangement.spacedBy(19.dp), Alignment.CenterVertically) {
            StoryRing(c.id, if (tight) 40.dp else 46.dp) { ChatAvatar(c, it, deco = false) }
            Column(Modifier.weight(1f).heightIn(min = 46.dp), Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Title(Modifier.weight(1f, false), 16.5f, s.bright, if (loud) FontWeight.Medium else null); Muted() }; if (m != null) Txt(Clock.row(m.ts, x.now, s.id), size = 13.5f, color = if (loud) s.bright else s.muted, weight = if (loud) FontWeight.Medium else null) }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { Txt(from + body, Modifier.weight(1f), 14.5f, if (loud) s.text else s.muted, lines = 2); if (mine) Ticks(m!!, c, Modifier.padding(top = 4.dp), s.muted); Count(c.unread, Modifier.padding(top = 1.dp), if (c.muted) s.button else s.badge, if (c.muted) s.bright else s.onBadge) }
            }
        }
        else -> {
            val shape = RoundedCornerShape(12.dp); val pr = (c as? Person)?.let { x.presence(it) }
            Box(tap.padding(horizontal = 6.dp)) {
                // A nameplate also tints the row behind it.
                val plate = (c as? Person)?.let { Catalog.find(Catalog.PLATE, it.plate) }
                if (plate != null) Box(Modifier.matchParentSize().clip(shape).background(Brush.horizontalGradient(listOf(Color.Transparent, Color(plate.colors[1]).copy(alpha = .16f)))))
                Row(Modifier.fillMaxWidth().then(if (loud) Modifier.background(Color(0xFF0C0C0E), shape).border(1.dp, Color(0xFF1C1C1F), shape) else Modifier).heightIn(min = if (tight) 42.dp else 48.dp).padding(horizontal = 9.dp, vertical = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    ChatAvatar(c, if (tight) 28.dp else 32.dp, status = true, typing = typing.isNotEmpty(), ring = Color.Black)
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Title(Modifier.weight(1f, false), 14.5f, if (loud) s.bright else if (c.muted) s.muted else s.soft, FontWeight.Medium); Muted() }
                        // What they are doing takes the place of the last message, unless there is something new.
                        if (pr?.rich != null && !un && typing.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (pr.rich.track != null) Ic.note else Ic.dice, null, Modifier.size(12.dp), Online); Txt(pr.rich.track?.title ?: pr.rich.name, size = 12.5f, color = s.soft, lines = 1) }
                        else Txt(from + body, size = 12.5f, color = if (loud) s.bright else s.muted, lines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) { if (m != null) Txt(Clock.ago(m.ts, x.now), size = 11.5f, color = s.muted); if (un) Count(c.unread, bg = if (c.muted) s.button else s.badge) }
                }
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
    LaunchedEffect(x.requests.size) { u.model.run { for (r in x.requests) if (!r.requestSeen) u.graph.repo.editPerson(r.id) { it.copy(requestSeen = true) } } }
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
    val focus = autoFocus()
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
