package app.nookdm.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nookdm.chat.data.Lore
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Profile
import app.nookdm.chat.data.Relation
import app.nookdm.chat.data.SELF
import app.nookdm.chat.data.SLANG
import app.nookdm.chat.data.TIERS
import app.nookdm.chat.data.TIER_XP
import app.nookdm.chat.data.VAULT
import app.nookdm.chat.data.Wearer
import app.nookdm.chat.engine.Circle
import app.nookdm.chat.engine.DRIFT_AFTER
import app.nookdm.chat.engine.Own
import app.nookdm.chat.engine.habits
import app.nookdm.chat.engine.STATUS_NAME
import app.nookdm.chat.engine.DEVICE
import app.nookdm.chat.engine.CAPS
import app.nookdm.chat.engine.Life
import app.nookdm.chat.engine.Presence
import app.nookdm.chat.engine.STORY_THEMES
import app.nookdm.chat.engine.World
import app.nookdm.chat.engine.voiceFor
import app.nookdm.chat.engine.odds
import app.nookdm.chat.engine.Sleep
import app.nookdm.chat.engine.playIn
import app.nookdm.chat.engine.role
import app.nookdm.chat.engine.timerName
import app.nookdm.chat.engine.span
import app.nookdm.chat.engine.tier
import app.nookdm.chat.engine.typingNote
import app.nookdm.chat.engine.wpm
import coil3.compose.AsyncImage
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

private class Act(val icon: ImageVector, val label: String, val go: () -> Unit)

/** What every profile layout is built from. */
private class Bits(val p: Wearer, val id: String, val person: Person?, val friend: Person?, val status: String, val line: String, val presence: Presence?, val actions: List<Act>)

@Composable
private fun bits(id: String): Bits? {
    val u = ui; val x = snap
    val p = x.wearer(id) ?: return null
    val person = p as? Person; val friend = x.friend(id); val pr = person?.let { x.presence(it) }
    val acts = when {
        person == null -> listOf(Act(Ic.edit, "Edit") { u.show(Sheet.EditMe) }, Act(Ic.shop, "Store") { u.go(Ui.STORE) }, Act(Ic.smile, "Status") { u.page("status") })
        friend != null -> listOf(Act(Ic.msg, "Message") { u.open(id) }, Act(Ic.phone, "Call") { if (x.settings.theme == "discord") u.closeAll(); u.call(friend) }, Act(if (friend.muted) Ic.bell else Ic.mute, if (friend.muted) "Unmute" else "Mute") { u.toggleMute(friend) }, Act(Ic.gift, "Gift") { if (playIn(x.settings.theme)) u.show(Sheet.Presents(id)) else { u.giftFor = id; u.go(Ui.STORE); u.say("Pick something for ${friend.shown}") } })
        person.relation == Relation.OUTGOING -> listOf(Act(Ic.x, "Cancel request") { u.back(); u.drop(person) })
        else -> listOf(Act(Ic.check, "Accept") { u.back(); u.accept(person) }, Act(Ic.x, "Ignore") { u.back(); u.drop(person) })
    }
    val status = if (person == null) x.me.status else pr!!.status
    return Bits(p, id, person, friend, status, if (person == null) x.me.custom.ifEmpty { statusName(status) } else x.line(person), pr, acts)
}

// ---------- shared pieces ----------
@Composable
private fun Part(title: String = "", modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val s = skin
    val flat = s.id == "signal"
    Column(modifier.fillMaxWidth().then(if (flat) Modifier.padding(horizontal = 23.dp, vertical = 11.dp) else Modifier.padding(horizontal = 14.dp, vertical = 5.dp).clip(RoundedCornerShape(s.corner)).background(if (s.flat) Color.White.copy(alpha = .07f) else s.card).padding(14.dp)), Arrangement.spacedBy(7.dp)) {
        if (title.isNotEmpty()) Txt(title, size = 13f, color = if (s.id == "telegram") s.link else s.soft, weight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun NowPart(b: Bits) {
    val r = b.presence?.rich ?: return
    val s = skin; val x = snap
    Part(if (r.track != null) "${r.verb} ${r.name}" else r.verb) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (r.track != null) Cover(r.track.title, Modifier.size(54.dp).clip(RoundedCornerShape(8.dp))) else Box(Modifier.size(54.dp).background(lerp(s.accent, Color.Black, .25f), RoundedCornerShape(10.dp)), Alignment.Center) { Icon(if (r.verb.startsWith("Play")) Ic.dice else Ic.eye, null, Modifier.size(28.dp), Color.White) }
            Column(Modifier.weight(1f)) {
                Txt(r.track?.title ?: r.name, size = 15.5f, color = s.bright, weight = FontWeight.Bold, lines = 1)
                Txt(r.track?.by ?: "${span(x.now - r.since)} elapsed", size = 13.5f, color = s.soft, lines = 1)
                if (r.track != null && r.seconds > 0) { Spacer(Modifier.height(7.dp)); Bar(r.at / r.seconds.toFloat(), Online) }
            }
        }
    }
}

@Composable
private fun Bar(v: Float, color: Color, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color.White.copy(alpha = .13f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(v.coerceIn(0f, 1f)).background(color, CircleShape)) }

@Composable private fun BioPart(b: Bits, title: String = "About me") { if (b.p.bio.isNotEmpty()) Part(title) { Txt(b.p.bio, color = skin.text, rich = true) } }
@Composable private fun TimePart(b: Bits) { if (b.person != null) Part("Local time") { Txt("${Clock.theirs(b.person, snap.now)}, ${Clock.theirDay(b.person, snap.now)}", color = skin.text) } }

@Composable
private fun PeoplePart(b: Bits) {
    val u = ui; val x = snap; val p = b.person ?: return
    val mu = x.mutuals(p); val gs = x.groups.values.filter { p.id in it.members }
    if (mu.isNotEmpty()) Part("Mutual friends") { for (m in mu) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { u.profile(m.id) }.padding(vertical = 5.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { Avatar(m, 30.dp, deco = false); Txt(m.shown, size = 15.5f, color = skin.bright, lines = 1) } }
    if (gs.isNotEmpty()) Part("Groups in common") { for (g in gs) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { u.open(g.id) }.padding(vertical = 5.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { ChatAvatar(g, 30.dp); Txt(g.name, size = 15.5f, color = skin.bright, lines = 1) } }
}

@Composable
private fun MediaPart(b: Bits) {
    val f = b.friend ?: return; val u = ui
    val list by remember(f.id) { u.graph.repo.db.messages().media(f.id) }.collectAsStateWithLifecycle(emptyList())
    val pics = list.filter { it.isPicture && it.media!!.type != Media.STICKER && !it.deleted }.take(9)
    if (pics.isNotEmpty()) Part("Media") { for (row in pics.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { for (i in 0..2) row.getOrNull(i)?.let { m -> AsyncImage(picture(m.media!!.url), "Picture", Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(7.dp)).background(skin.deep).clickable { u.show(Sheet.Picture(m.media.url)) }, contentScale = ContentScale.Crop) } ?: Spacer(Modifier.weight(1f)) } }
}

@Composable
private fun SincePart(b: Bits) = Part("Member since") {
    Txt(Clock.medium(b.person?.created ?: snap.me.created), color = skin.text)
    if (b.friend != null) { Txt("Friends since", Modifier.padding(top = 5.dp), 13.5f, skin.soft, FontWeight.Bold); Txt(Clock.medium(b.friend.since), color = skin.text) }
    if (b.person?.credit?.isNotEmpty() == true) Txt(b.person.credit, Modifier.padding(top = 5.dp), 12f, skin.muted)
}

@Composable
private fun ManagePart(b: Bits) {
    val f = b.friend ?: return; val u = ui
    Column(Modifier.padding(top = 6.dp)) {
        Item(Ic.edit, "Nickname", f.nick.ifEmpty { "Only you see it" }, onClick = { u.show(Sheet.Nick(f.id)) }) { Next() }
        Item(Ic.ban, if (f.blocked) "Unblock" else "Block", danger = !f.blocked, onClick = { u.toggleBlock(f) })
        Item(Ic.trash, "Remove friend", danger = true, onClick = { u.unfriend(f) })
    }
}

@Composable
private fun Under(b: Bits, align: TextAlign? = null, size: Float = 14.5f) {
    if (b.friend?.nick?.isNotEmpty() == true) Txt(b.friend.name, size = size, color = skin.soft, align = align)
    Txt(b.p.username + if (b.p.pronouns.isNotEmpty()) " • ${b.p.pronouns}" else "", size = size, color = skin.soft, align = align)
}

/** The way into the dossier. Small and quiet on purpose. */
@Composable
private fun BoxScope.Secret(b: Bits) {
    val u = ui
    if (b.person != null && b.person.relation != Relation.OUTGOING) Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().size(34.dp).clickable(role = Role.Button) { u.dossier(b.id) }.semantics { contentDescription = "i" }, Alignment.Center) { Text("i", Modifier.alpha(.2f), color = skin.bright, fontSize = 10.sp, fontFamily = FontFamily.Serif) }
}

@Composable
private fun TopIcons(tint: Color = Color.White, end: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp)) { val u = ui; Box(Modifier.background(Color.Black.copy(alpha = .28f), CircleShape)) { IconBtn(Ic.back, "Back", tint = tint, box = 42.dp) { u.back() } }; Spacer(Modifier.weight(1f)); end() }

@Composable private fun face(b: Bits) = if (skin.flat) b.status else ""

// ============================================================ one layout per theme
@Composable
fun ProfileScreen(id: String) {
    val b = bits(id); val u = ui; val x = snap
    if (b == null) { LaunchedEffect(x.loaded) { if (x.loaded) u.back() }; return }
    val s = skin; val tint = profileColors(b.p)
    Box(Modifier.fillMaxSize().background(s.deep).background(Brush.verticalGradient(if (b.p.theme.isEmpty()) listOf(s.deep, s.deep) else tint))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 26.dp)) {
            when (s.id) { "telegram" -> TelegramProfile(b); "signal" -> SignalProfile(b); else -> DiscordProfile(b) }
        }
        ProfileEffect(b.p.fx, Modifier.fillMaxSize())
        Secret(b)
    }
}

/** Discord keeps profiles in a sheet. */
@Composable
fun ProfileSheet(id: String) {
    val b = bits(id) ?: return
    Box(Modifier.fillMaxWidth().background(if (b.p.theme.isEmpty()) Brush.verticalGradient(listOf(skin.sheet, skin.sheet)) else Brush.verticalGradient(profileColors(b.p)))) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 18.dp)) { DiscordProfile(b) }
        ProfileEffect(b.p.fx, Modifier.matchParentSize())
        Secret(b)
    }
}

@Composable
private fun DiscordProfile(b: Bits) {
    val s = skin; val ring = profileColors(b.p).first().let { if (b.p.theme.isEmpty()) s.sheet else it }; val me = b.person == null
    Box(Modifier.fillMaxWidth().height(172.dp)) {
        BannerOf(b.p, Modifier.fillMaxWidth().height(126.dp))
        Box(Modifier.padding(start = 14.dp, top = 84.dp).background(ring, CircleShape).padding(5.dp)) { Avatar(b.p, 78.dp, status = b.status, ring = ring, animate = true) }
        if (b.line.isNotEmpty() && b.presence?.rich == null && b.line !in STATUS_NAME.values) {
            // The little bubbles lead from the picture to what they say.
            Box(Modifier.padding(start = 101.dp, top = 113.dp).size(9.dp).background(BUBBLE, CircleShape))
            Box(Modifier.padding(start = 108.dp, top = 121.dp, end = 14.dp).background(BUBBLE, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) { Txt(b.line, size = 13.5f, color = s.text, lines = 2) }
        }
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(3.dp)) {
        Name(b.p, size = 20f, weight = FontWeight.Bold)
        if (b.friend?.nick?.isNotEmpty() == true) Txt(b.friend.name, size = 14f, color = s.soft)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) { Txt(b.p.username + if (b.p.pronouns.isNotEmpty()) " • ${b.p.pronouns}" else "", Modifier.weight(1f, false), 14f, s.text, lines = 1); if (b.p.badges.isNotEmpty()) Badges(b.p.badges, Modifier.background(Color.White.copy(alpha = .09f), RoundedCornerShape(7.dp)).padding(horizontal = 6.dp, vertical = 3.dp), 17.dp) }
    }
    if (me) Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp)) { Wide(Act(b.actions[0].icon, "Edit Profile", b.actions[0].go), Color.White.copy(alpha = .12f)); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (a in b.actions.drop(1)) Wide(a, Color.White.copy(alpha = .07f), Modifier.weight(1f)) } }
    else Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp)) { b.actions.forEachIndexed { i, a -> Wide(a, if (i == 0) s.accent else Color.White.copy(alpha = .12f), Modifier.weight(if (i == 0) 1.3f else 1f)) } }
    NowPart(b); BioPart(b, if (me) "Bio" else "About Me"); TimePart(b); PeoplePart(b); MediaPart(b); SincePart(b); ManagePart(b)
}
private val BUBBLE = Color(0xFF2B2D31)

@Composable
private fun Wide(a: Act, bg: Color, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(bg).clickable(role = Role.Button, onClick = a.go).height(38.dp).padding(horizontal = 6.dp), Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(a.icon, null, Modifier.size(17.dp), Color.White); Txt(a.label, size = 14f, color = Color.White, weight = FontWeight.SemiBold, lines = 1) }

@Composable
private fun TelegramProfile(b: Bits) {
    val s = skin; val x = snap; val on = b.status == "online"; val dressed = b.p.banner.isNotEmpty() || b.p.bannerUrl.isNotEmpty(); val tint = hue(b.p.hue)
    Box(Modifier.fillMaxWidth()) {
        if (dressed) { BannerOf(b.p, Modifier.matchParentSize()); Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .3f), Color.Black.copy(alpha = .66f))))) }
        else Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(lerp(tint, Color.Black, .32f), lerp(tint, Color.Black, .62f)))))
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 30.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(b.p, 94.dp, animate = true); Spacer(Modifier.height(12.dp))
            Name(b.p, size = 22f, weight = FontWeight.SemiBold, color = Color.White, align = TextAlign.Center)
            Txt(if (b.line in STATUS_NAME.values) b.line.lowercase() else b.line.replaceFirstChar { it.lowercase() }, Modifier.padding(start = 24.dp, end = 24.dp, top = 2.dp), 14f, Color.White.copy(alpha = if (on) .95f else .72f), lines = 2, align = TextAlign.Center)
            Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 17.dp), Arrangement.spacedBy(8.dp)) { for (a in b.actions) Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .14f)).clickable(role = Role.Button, onClick = a.go).padding(vertical = 9.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) { Icon(a.icon, null, Modifier.size(23.dp), Color.White); Txt(a.label, size = 12.5f, color = Color.White, weight = FontWeight.Medium, lines = 1) } }
        }
        TopIcons()
    }
    Spacer(Modifier.height(7.dp))
    Part {
        @Composable fun Row2(v: String, k: String, rich: Boolean = false) { Column(Modifier.padding(vertical = 3.dp)) { Txt(v, size = 16f, color = s.bright, rich = rich); Txt(k, size = 13f, color = s.muted) } }
        if (b.friend?.nick?.isNotEmpty() == true) Row2(b.friend.name, "Name")
        if (b.p.bio.isNotEmpty()) Row2(b.p.bio, "Bio", true); Row2("@${b.p.username}", "Username"); if (b.p.pronouns.isNotEmpty()) Row2(b.p.pronouns, "Pronouns"); if (b.friend != null && Own.showsBirthday(b.friend)) Row2(Clock.date(Own.birthday(b.friend)), if (Own.birthdayIn(b.friend, x.now) == 0) "Birthday today" else "Birthday"); if (b.person != null) Row2(Clock.theirs(b.person, x.now), "Local time")
        Badges(b.p.badges)
    }
    if (b.person == null || b.friend != null) PresentShelf(b.id) { Part("Gifts", content = it) }
    NowPart(b); MediaPart(b); PeoplePart(b); SincePart(b); ManagePart(b)
}

@Composable
private fun SignalProfile(b: Bits) {
    val s = skin; val u = ui
    Box(Modifier.fillMaxWidth()) {
        if (b.p.banner.isNotEmpty() || b.p.bannerUrl.isNotEmpty()) BannerOf(b.p, Modifier.fillMaxWidth().height(126.dp))
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.back, "Back", tint = s.bright, box = 48.dp) { u.back() } }
    }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) { Avatar(b.p, 88.dp, animate = true); Spacer(Modifier.height(9.dp)); Row(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Name(b.p, Modifier.weight(1f, false), size = 24f, weight = FontWeight.Normal); if (b.person != null) Icon(Ic.next, null, Modifier.size(16.dp), s.muted) }; Under(b, TextAlign.Center); if (b.line.isNotEmpty()) Txt(b.line, size = 14.5f, color = s.soft, align = TextAlign.Center); Badges(b.p.badges, Modifier.padding(top = 5.dp)) }
    Row(Modifier.fillMaxWidth().padding(vertical = 19.dp), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)) { for (a in b.actions) Column(Modifier.width(66.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) { Box(Modifier.size(width = 60.dp, height = 46.dp).clip(RoundedCornerShape(23.dp)).background(s.input).clickable(onClickLabel = a.label, onClick = a.go), Alignment.Center) { Icon(a.icon, a.label, Modifier.size(23.dp), s.bright) }; Txt(a.label, size = 12.5f, color = s.soft, lines = 1) } }
    Inset(); if (b.p.bio.isNotEmpty()) Part { Txt(b.p.bio, size = 16f, rich = true) }
    if (b.friend != null) Item(Ic.clock, "Disappearing messages", timerName(b.friend.timer), onClick = { u.show(Sheet.Timer(b.id)) })
    Item(Ic.lock, "Saved on this phone", "Not end-to-end encrypted. Gemini reads messages to answer them.")
    NowPart(b); MediaPart(b); TimePart(b); Inset(); PeoplePart(b); SincePart(b); Inset(); ManagePart(b)
}

/** The divider Signal puts between groups of rows. */
@Composable
fun Inset() = Box(Modifier.padding(horizontal = 23.dp, vertical = 11.dp).fillMaxWidth().height(1.dp).background(skin.line))

// ============================================================ the dossier: how a friend works underneath
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DossierScreen(id: String) {
    val s = skin; val u = ui; val x = snap; val g = u.graph
    val f = x.people[id]
    if (f == null) { LaunchedEffect(x.loaded) { if (x.loaded) u.back() }; return }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000 - System.currentTimeMillis() % 1000); now = System.currentTimeMillis() } }
    val vault by remember(id) { g.repo.db.vault().watch(id) }.collectAsStateWithLifecycle(emptyList())
    val plans by remember(id) { g.repo.db.vault().watchPlans(id) }.collectAsStateWithLifecycle(emptyList())
    val talks by remember { g.repo.calls() }.collectAsStateWithLifecycle(emptyList())
    val lore by produceState(emptyList<Lore>(), id) { value = g.repo.lore().filter { it.a == id || it.b == id }.take(6) }
    val seen by produceState(emptyList<String>(), id) { value = habits(g.repo.db.messages().recent(id, 200).asReversed()) }
    val quiet by produceState(0, f) { value = g.social.quietDays(f, System.currentTimeMillis()) }
    val prompt by produceState("", f, vault) { value = g.engine.prompts.system(f, System.currentTimeMillis()) }
    var open by remember { mutableStateOf(false) }
    val p = f.role; val country = World.country(f.country); val minute = x.now
    val card = Color.White.copy(alpha = .05f)

    @Composable fun Sec(title: String, content: @Composable () -> Unit) = Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().background(card, RoundedCornerShape(12.dp)).padding(15.dp), Arrangement.spacedBy(8.dp)) { Txt(title, size = 15f, color = s.link, weight = FontWeight.Bold); content() }
    @Composable fun Kv(k: String, v: String) { if (v.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Txt(k, Modifier.width(112.dp), 14f, s.muted); Txt(v, Modifier.weight(1f), 14f, s.text) } }
    @Composable fun Meter(k: String, v: Double, c: Color) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Txt(k, Modifier.width(112.dp), 14f, s.muted); Bar((v / 100).toFloat(), c, Modifier.weight(1f)); Txt("${v.roundToInt()}", Modifier.width(30.dp), 14f, s.bright, FontWeight.SemiBold, align = TextAlign.End) }
    @Composable fun Lines(l: List<String>, none: String) { if (l.isEmpty()) Txt(none, size = 14f, color = s.muted) else for (t in l) Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { Box(Modifier.padding(top = 8.dp).size(4.dp).background(s.muted, CircleShape)); Txt(t, size = 14f) } }

    Column(Modifier.fillMaxSize().background(Color(0xFF101114)).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.back, "Back", tint = s.bright) { u.back() }; Txt("Bot dossier", Modifier.padding(start = 6.dp), 19f, s.bright, FontWeight.Bold) }
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 20.dp)) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Avatar(f, 54.dp, ring = Color(0xFF101114)); Column(Modifier.weight(1f)) { Txt(f.shown, size = 19f, color = s.bright, weight = FontWeight.Bold, lines = 1); Txt(f.username, size = 14f, color = s.muted, lines = 1) }; Column(horizontalAlignment = Alignment.End) { Txt(Clock.theirs(f, now, true), size = 17f, color = s.bright, weight = FontWeight.Bold); Txt(Clock.theirDay(f, now), size = 13f, color = s.muted) } }
            Sec("Archetype") { Txt("**${p.id}**, ${p.age}", rich = true); Txt(p.who, size = 14f); Txt(p.voice, size = 14f, color = s.soft); Txt(p.bits, size = 14f, color = s.soft); Kv("Likes", p.likes); Kv("Dislikes", p.dislikes); Kv("Pet peeve", p.peeve); Kv("Bad take", p.take); Kv("Knows nothing of", p.gap); Meter("Openness", (1 - p.closed) * 100, s.accent) }
            Sec("Typing") { Kv("Device", DEVICE[p.fp.device]?.removePrefix("a ") ?: p.fp.device); Kv("Speed", "${f.wpm()} words a minute"); Kv("Capitals", CAPS[p.fp.caps] ?: p.fp.caps); Kv("Punctuation", (if (p.fp.dot) "ends with periods" else "no final period") + ", " + if (p.fp.apos) "uses apostrophes" else "skips apostrophes"); Kv("Fingerprint", typingNote(f)); Kv("Typo rate", "${(f.typo * 100).roundToInt()}%") }
            Sec("Place") { Kv("Country", country.name); Kv("Native language", country.lang); Kv("Time zone", f.tz); Kv("Voice", voiceFor(f)); Kv("Slang", country.note); Kv("Today", Life.holiday(f, minute)?.name ?: "") }
            Sec("Right now") {
                Meter("Mood", Life.mood(f, minute), Idle); Meter("Energy", Life.energy(f, minute).toDouble(), Online)
                Kv("Sleep", Life.sleep(f, minute).label + if (minute < f.afkUntil) ", away" else ""); Kv("Sleeps", "${Life.clock(f.bed)} to ${Life.clock(f.wake)}"); Kv("Doing", Life.busy(f, minute).ifEmpty { x.presence(f).line(minute).ifEmpty { "Nothing in particular" } }); Kv("Condition", f.cond.ifEmpty { "None" }); Kv("Under the surface", Life.offDay(f, minute) ?: "Nothing"); Kv("Left from yesterday", Life.hangover(f, minute) ?: "Nothing"); Kv("Weather", Own.weatherText(f, minute))
                Kv("Reply", if (f.holdUntil > minute && f.awaiting) "${if (f.readHold) "Left you on read, back" else "Waiting"} around ${Clock.time(f.holdUntil)}" else if (f.awaiting) "About to answer" else "Nothing pending")
                val each = { d: Int -> if (d == 0) "Never" else "Every $d days or so" }
                Kv("New picture", each(u.graph.social.picDays(f))); Kv("New bio", each(u.graph.social.bioDays(f)))
                if (s.id in STORY_THEMES) Kv("Stories", u.graph.stories.habit(f).let { if (it == .0) "Never posts any" else "On ${(it * 100).roundToInt()}% of days" })
            }
            Sec("Week, in their time") { val days = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"); Life.week(f).forEachIndexed { i, l -> Kv(days[i] + if (i == Life.day(f, minute)) " (today)" else "", l.joinToString("\n") { "${Life.clock(it.from)}–${Life.clock(it.to)} ${it.what}" }.ifEmpty { "Free" }) } }
            Sec("Their own life") {
                val arc = Own.arc(f, minute); val trip = Own.journey(f, minute)
                Kv("Storyline", arc?.let { it.step.note + if (it.over) " (this is how it ended)" else "" } ?: "Nothing big going on")
                if (arc != null) Lines(arc.before.map { it.note }, "This is how it starts.")
                Kv("Birthday", Clock.date(Own.birthday(f)) + (Own.birthdayIn(f, minute)?.let { if (it == 0) ", today" else if (it == 1) ", tomorrow" else if (it == -1) ", yesterday" else "" } ?: ""))
                Kv("Trip", trip?.let { "${it.to}, ${it.why}. " + if (it.on(minute)) "Back ${Clock.soon(it.until)}" else if (it.from > minute) "Leaves ${Clock.soon(it.from)}" else "Just got back" } ?: "None planned")
            }
            Sec("Trust") { val t = f.tier; val next = TIER_XP.getOrNull(t + 1); Txt("**${TIERS[t]}**", rich = true); Bar(if (next == null) 1f else (f.xp - TIER_XP[t]) / (next - TIER_XP[t]).toFloat(), s.accent); Txt((if (next != null) "${next - f.xp} points to ${TIERS[t + 1]}." else "As close as it gets.") + " Attachment: ${f.attach}.", size = 14f, color = s.soft); if (f.relation == Relation.FRIEND) Txt(if (quiet >= DRIFT_AFTER) "You haven't written in $quiet days, so you're slowly drifting apart." else "Drifts apart after $DRIFT_AFTER quiet days.", size = 14f, color = s.soft) }
            Sec("Life events and follow-ups") {
                Txt(Life.event(f, minute)?.note ?: "No active event.", size = 14f)
                Lines(plans.map { "\"${it.text}\", asks ${if (it.at > minute) "around ${Clock.soon(it.at)}" else "next time"}" }, "No follow-ups planned.")
                if (f.relation == Relation.FRIEND) Txt(if (x.settings.pings && !f.blocked) "May text first after ${Clock.soon(f.nextPingAt)}." else "Won't text first.", size = 14f, color = s.soft)
            }
            Sec("Calls") {
                Kv("Picks up", if (Life.sleep(f, minute) == Sleep.ASLEEP) "Asleep. Keep calling and maybe" else if (minute < f.afkUntil) "Can't be reached" else "About ${(odds(f, minute, 0) * 100).roundToInt()}% of the time right now")
                Lines(talks.filter { it.chatId == f.id && it.media?.by?.isNotEmpty() == true }.take(5).map { "${Clock.medium(it.ts)}: ${it.media!!.by}" }, "Nothing remembered from a call yet.")
            }
            Sec("Memory vault, " + (mapOf("sharp" to "sharp", "normal" to "ordinary", "scatter" to "scatterbrained")[f.memory] ?: f.memory)) { for (k in VAULT + SELF) { Txt(if (k == SELF) "said about themselves" else k, Modifier.padding(top = 4.dp), 13f, s.soft, FontWeight.Bold); Lines(vault.filter { it.kind == k }.map { it.text }, "Empty") } }
            Sec("What they notice about you") { Lines(seen.map { it.replaceFirstChar(Char::uppercase) }, "Nothing yet."); Kv("Words from you", vault.filter { it.kind == SLANG }.joinToString { it.text }.ifEmpty { "None yet" }) }
            Sec("Connections") {
                val mu = x.mutuals(f)
                if (mu.isEmpty()) Txt("No mutual friends.", size = 14f, color = s.muted) else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (m in mu) Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .08f)).clickable { u.dossier(m.id) }.padding(start = 4.dp, end = 13.dp, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Avatar(m, 26.dp, deco = false); Txt(m.shown, size = 14f, color = s.bright) } }
                for (m in mu) Circle.feud(f, m, minute)?.let { Txt((if (it.over) "Just made up with ${m.name}: " else "Not talking to ${m.name}: ") + it.text, size = 14f, color = s.text) }
                for (m in mu) Circle.meet(f, m, minute)?.let { Txt("With ${m.name}, ${Clock.soon(it.at)}: ${it.what}" + if (it.off) " (falls through)" else "", size = 14f, color = s.text) }
                for (l in lore) Txt((if (l.tell) "${x.name(l.a)} told ${x.name(l.b)}: " else "") + l.text, size = 14f, color = s.soft)
            }
            Sec("System prompt") { Txt(if (open) "Hide the full prompt" else "Show the full hidden prompt", Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 5.dp), color = s.bright, weight = FontWeight.SemiBold); if (open) SelectionContainer { Text(prompt, color = s.soft, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace) } }
        }
    }
}
