package app.nookdm.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import app.nookdm.chat.data.TIERS
import app.nookdm.chat.data.TIER_XP
import app.nookdm.chat.data.VAULT
import app.nookdm.chat.data.Wearer
import app.nookdm.chat.engine.DEVICE
import app.nookdm.chat.engine.CAPS
import app.nookdm.chat.engine.Life
import app.nookdm.chat.engine.Presence
import app.nookdm.chat.engine.World
import app.nookdm.chat.engine.role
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
        friend != null -> listOf(Act(Ic.msg, "Message") { u.open(id) }, Act(if (friend.muted) Ic.bell else Ic.mute, if (friend.muted) "Unmute" else "Mute") { u.toggleMute(friend) }, Act(Ic.gift, "Gift") { u.giftFor = id; u.go(Ui.STORE); u.say("Pick something for ${friend.shown}") })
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
    val flat = s.id in setOf("whatsapp", "signal", "slack")
    Column(modifier.fillMaxWidth().then(if (flat) Modifier.padding(horizontal = 20.dp, vertical = 11.dp) else Modifier.padding(horizontal = 14.dp, vertical = 5.dp).clip(RoundedCornerShape(s.corner)).background(Color.Black.copy(alpha = .22f)).padding(14.dp)), Arrangement.spacedBy(7.dp)) {
        if (title.isNotEmpty()) Txt(title, size = if (s.id == "imessage") 13f else 13.5f, color = if (s.id == "whatsapp") s.accent else s.soft, weight = FontWeight.Bold)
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

@Composable private fun face(b: Bits) = if (skin.id in setOf("discord", "slack", "lantern")) b.status else ""

// ============================================================ one layout per theme
@Composable
fun ProfileScreen(id: String) {
    val b = bits(id); val u = ui; val x = snap
    if (b == null) { LaunchedEffect(x.loaded) { if (x.loaded) u.back() }; return }
    val s = skin; val tint = profileColors(b.p)
    Box(Modifier.fillMaxSize().background(s.deep).background(Brush.verticalGradient(if (b.p.theme.isEmpty()) listOf(s.deep, s.deep) else tint))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 26.dp)) {
            when (s.id) { "whatsapp" -> WhatsAppProfile(b); "telegram" -> TelegramProfile(b); "signal" -> SignalProfile(b); "imessage" -> ContactCard(b); "slack" -> SlackPane(b); "lantern" -> LanternProfile(b); else -> DiscordProfile(b) }
        }
        ProfileEffect(b.p.fx, Modifier.fillMaxSize())
        Secret(b)
    }
}

/** Discord keeps profiles in a sheet. */
@Composable
fun ProfileSheet(id: String) {
    val b = bits(id) ?: return
    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(profileColors(b.p)))) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 18.dp)) { DiscordProfile(b) }
        ProfileEffect(b.p.fx, Modifier.matchParentSize())
        Secret(b)
    }
}

@Composable
private fun DiscordProfile(b: Bits) {
    val s = skin; val ring = profileColors(b.p).first()
    Box(Modifier.fillMaxWidth().height(192.dp)) {
        BannerOf(b.p, Modifier.fillMaxWidth().height(140.dp))
        Box(Modifier.padding(start = 18.dp, top = 88.dp).background(ring, CircleShape).padding(6.dp)) { Avatar(b.p, 92.dp, status = b.status, ring = ring, animate = true) }
        if (b.line.isNotEmpty() && b.presence?.rich == null) Box(Modifier.align(Alignment.BottomStart).padding(start = 136.dp, end = 16.dp, bottom = 9.dp).background(s.deep.copy(alpha = .85f), RoundedCornerShape(5.dp, 16.dp, 16.dp, 16.dp)).padding(horizontal = 13.dp, vertical = 8.dp)) { Txt(b.line, size = 13.5f, color = s.text, lines = 2) }
    }
    Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(5.dp)) { Name(b.p, size = 25f, weight = FontWeight.ExtraBold); Under(b); Badges(b.p.badges, Modifier.padding(top = 4.dp), 24.dp) }
    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { b.actions.forEachIndexed { i, a -> Btn(a.label, Modifier.weight(if (i == 0) 1.35f else 1f), if (i == 0) Tone.MAIN else Tone.SOFT, a.icon.takeIf { b.actions.size < 3 || i == 0 }, onClick = a.go) } }
    NowPart(b); BioPart(b); TimePart(b); PeoplePart(b); MediaPart(b); SincePart(b); ManagePart(b)
}

@Composable
private fun WhatsAppProfile(b: Bits) {
    val s = skin
    Box { if (b.p.banner.isNotEmpty() || b.p.bannerUrl.isNotEmpty()) BannerOf(b.p, Modifier.fillMaxWidth().height(170.dp)) else Box(Modifier.fillMaxWidth().height(170.dp)); TopIcons(); Avatar(b.p, 122.dp, Modifier.align(Alignment.BottomCenter).offset(y = 38.dp), animate = true) }
    Column(Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) { Name(b.p, size = 25f, weight = FontWeight.Medium); Under(b, TextAlign.Center); Txt(b.line, size = 14f, color = s.muted); Badges(b.p.badges, Modifier.padding(top = 5.dp)) }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(9.dp)) { for (a in b.actions) Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).border(1.dp, s.line, RoundedCornerShape(13.dp)).clickable(onClick = a.go).padding(vertical = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Icon(a.icon, null, Modifier.size(23.dp), s.accent); Txt(a.label, size = 14f, color = s.text) } }
    val gap: @Composable () -> Unit = { Box(Modifier.fillMaxWidth().height(8.dp).background(Color.Black.copy(alpha = .3f))) }
    BioPart(b, "About"); gap(); MediaPart(b); NowPart(b); TimePart(b)
    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) { Icon(Ic.lock, null, Modifier.size(21.dp), s.muted); Txt("Messages are saved on this phone, not on a server.", size = 14f, color = s.muted) }
    gap(); PeoplePart(b); SincePart(b); gap(); ManagePart(b)
}

@Composable
private fun TelegramProfile(b: Bits) {
    val s = skin; val x = snap
    Box(Modifier.fillMaxWidth().height(226.dp)) {
        BannerOf(b.p, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .25f), Color.Black.copy(alpha = .66f))))); TopIcons()
        Row(Modifier.align(Alignment.BottomStart).padding(18.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Avatar(b.p, 82.dp, animate = true); Column { Name(b.p, size = 22f, weight = FontWeight.Medium, color = Color.White); Txt(b.line, size = 14f, color = Color.White.copy(alpha = .75f), lines = 2) } }
    }
    Quad(b.actions)
    Part {
        @Composable fun Row2(v: String, k: String, rich: Boolean = false) { Column(Modifier.padding(vertical = 3.dp)) { Txt(v, size = 16f, color = s.bright, rich = rich); Txt(k, size = 13f, color = s.muted) } }
        if (b.friend?.nick?.isNotEmpty() == true) Row2(b.friend.name, "Name")
        Row2("@${b.p.username}", "Username"); if (b.p.bio.isNotEmpty()) Row2(b.p.bio, "Bio", true); if (b.p.pronouns.isNotEmpty()) Row2(b.p.pronouns, "Pronouns"); if (b.person != null) Row2(Clock.theirs(b.person, x.now), "Local time")
        Badges(b.p.badges)
    }
    NowPart(b); MediaPart(b); PeoplePart(b); SincePart(b); ManagePart(b)
}

@Composable
private fun Quad(acts: List<Act>) = Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp)) { for (a in acts) Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(skin.card).clickable(onClick = a.go).padding(vertical = 11.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Icon(a.icon, null, Modifier.size(23.dp), skin.link); Txt(a.label, size = 13f, color = skin.link, weight = FontWeight.Medium, lines = 1) } }

@Composable
private fun SignalProfile(b: Bits) {
    val s = skin
    Box(Modifier.fillMaxWidth()) { if (b.p.banner.isNotEmpty() || b.p.bannerUrl.isNotEmpty()) BannerOf(b.p, Modifier.fillMaxWidth().height(126.dp)); TopIcons(s.bright) }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Avatar(b.p, 84.dp, animate = true); Spacer(Modifier.height(5.dp)); Name(b.p, size = 25f, weight = FontWeight.Medium); Under(b, TextAlign.Center); Badges(b.p.badges) }
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally)) { for (a in b.actions) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.size(52.dp).clip(CircleShape).background(s.input).clickable(onClick = a.go), Alignment.Center) { Icon(a.icon, a.label, Modifier.size(23.dp), s.bright) }; Txt(a.label, size = 12.5f, color = s.soft) } }
    Line(); if (b.p.bio.isNotEmpty()) Part { Txt(b.p.bio, size = 16f, rich = true) }
    Item(Ic.lock, "Saved on this phone", "Not end-to-end encrypted. Gemini reads messages to answer them.")
    NowPart(b); MediaPart(b); TimePart(b); Line(); PeoplePart(b); SincePart(b); Line(); ManagePart(b)
}

@Composable
private fun ContactCard(b: Bits) {
    val s = skin; val x = snap
    Box(Modifier.fillMaxWidth().height(330.dp)) {
        BannerOf(b.p, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .1f), Color.Black.copy(alpha = .75f))))); TopIcons()
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Avatar(b.p, 112.dp, animate = true); Spacer(Modifier.height(4.dp)); Name(b.p, size = 31f, weight = FontWeight.Bold, color = Color.White); Under(b, TextAlign.Center); Badges(b.p.badges) }
    }
    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) { for (a in b.actions) Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(s.card).clickable(onClick = a.go).padding(vertical = 10.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) { Icon(a.icon, null, Modifier.size(22.dp), s.accent); Txt(a.label.lowercase(), size = 12f, color = s.accent, lines = 1) } }
    val wrap: @Composable (String, String, Boolean) -> Unit = { k, v, rich -> Column(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(s.corner)).background(s.card).padding(14.dp), Arrangement.spacedBy(3.dp)) { Txt(k, size = 13f, color = s.muted); Txt(v, size = 16.5f, color = s.bright, rich = rich) } }
    NowPart(b); if (b.p.bio.isNotEmpty()) wrap("note", b.p.bio, true); wrap("username", b.p.username, false); if (b.p.pronouns.isNotEmpty()) wrap("pronouns", b.p.pronouns, false); if (b.person != null) wrap("local time", "${Clock.theirs(b.person, x.now)}, ${Clock.theirDay(b.person, x.now)}", false)
    MediaPart(b); PeoplePart(b); SincePart(b); ManagePart(b)
}

@Composable
private fun SlackPane(b: Bits) {
    val s = skin; val x = snap; val u = ui
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) { Txt("Profile", Modifier.weight(1f), 19f, s.bright, FontWeight.Black); IconBtn(Ic.x, "Close", tint = s.bright) { u.back() } }
    Line()
    Box(Modifier.fillMaxWidth().height(224.dp), Alignment.BottomStart) { if (b.p.banner.isNotEmpty() || b.p.bannerUrl.isNotEmpty()) BannerOf(b.p, Modifier.fillMaxWidth().height(130.dp).align(Alignment.TopStart)); Avatar(b.p, 164.dp, Modifier.padding(start = 20.dp, bottom = 6.dp), animate = true) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 9.dp), Arrangement.spacedBy(5.dp)) {
        Name(b.p, size = 25f, weight = FontWeight.Black); if (b.friend?.nick?.isNotEmpty() == true) Txt(b.friend.name, color = s.soft); if (b.p.pronouns.isNotEmpty()) Txt(b.p.pronouns, color = s.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { StatusDot(b.status, 14.dp); Txt(b.line, color = s.text) }
        if (b.person != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.clock, null, Modifier.size(14.dp), s.muted); Txt("${Clock.theirs(b.person, x.now)} local time") }
        Badges(b.p.badges, Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 9.dp), Arrangement.spacedBy(8.dp)) { for (a in b.actions) Row(Modifier.weight(1f).clip(RoundedCornerShape(7.dp)).border(1.dp, Color(0xFF565856), RoundedCornerShape(7.dp)).clickable(onClick = a.go).padding(vertical = 10.dp), Arrangement.Center, Alignment.CenterVertically) { Txt(a.label, size = 14.5f, color = s.bright, weight = FontWeight.Black, lines = 1) } }
    }
    Line(Modifier.padding(vertical = 8.dp))
    Part("Contact information") { Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(38.dp).background(s.card, RoundedCornerShape(8.dp)), Alignment.Center) { Icon(Ic.user, null, Modifier.size(20.dp), s.soft) }; Column { Txt("Username", size = 13f, color = s.muted); Txt(b.p.username, color = s.link) } } }
    BioPart(b); NowPart(b); MediaPart(b); Line(Modifier.padding(vertical = 8.dp)); PeoplePart(b); SincePart(b); ManagePart(b)
}

@Composable
private fun LanternProfile(b: Bits) {
    val s = skin; val lit = b.status != "offline"
    Box(Modifier.fillMaxWidth()) {
        if (b.p.banner.isNotEmpty() || b.p.bannerUrl.isNotEmpty()) { BannerOf(b.p, Modifier.fillMaxWidth().height(250.dp)); Box(Modifier.fillMaxWidth().height(250.dp).background(Brush.verticalGradient(listOf(Color.Transparent, if (b.p.theme.isEmpty()) s.deep else profileColors(b.p).first())))) }
        Column(Modifier.fillMaxWidth().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(1.5.dp).height(58.dp).background(Color(0xFF6D8B88)))
            // The picture hangs inside a lantern that is lit while they are around.
            Box(Modifier.size(178.dp).background(if (lit) Brush.radialGradient(listOf(Color(0xB3FF9A3C), Color(0x00FF9A3C))) else Brush.radialGradient(listOf(Color(0x22FFFFFF), Color.Transparent))), Alignment.Center) { Box(Modifier.background(if (lit) Color(0xFF8A4B1C) else s.card, RoundedCornerShape(48, 48, 40, 40)).padding(15.dp)) { Avatar(b.p, 104.dp, status = b.status, ring = if (lit) Color(0xFF8A4B1C) else s.card, animate = true) } }
            Name(b.p, size = 30f, weight = FontWeight.ExtraBold); Under(b, TextAlign.Center); Badges(b.p.badges, Modifier.padding(top = 6.dp)); Txt(b.line, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = if (b.presence?.rich != null) s.link else s.soft, align = TextAlign.Center)
        }
        TopIcons()
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)) { b.actions.forEachIndexed { i, a -> Row(Modifier.clip(RoundedCornerShape(22.dp, 22.dp, 22.dp, 7.dp)).background(if (i == 0) s.accent else s.button).clickable(onClick = a.go).padding(horizontal = 17.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(a.icon, null, Modifier.size(19.dp), Color.White); Txt(a.label, size = 15f, color = Color.White, weight = FontWeight.Bold, lines = 1) } } }
    NowPart(b); BioPart(b); TimePart(b); PeoplePart(b); MediaPart(b); SincePart(b); ManagePart(b)
}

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
    val lore by produceState(emptyList<Lore>(), id) { value = g.repo.db.vault().lore().filter { it.a == id || it.b == id }.take(6) }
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
            Sec("Place") { Kv("Country", country.name); Kv("Native language", country.lang); Kv("Time zone", f.tz); Kv("Slang", country.note); Kv("Today", Life.holiday(f, minute)?.name ?: "") }
            Sec("Right now") {
                Meter("Mood", Life.mood(f, minute), Idle); Meter("Energy", Life.energy(f, minute).toDouble(), Online)
                Kv("Sleep", Life.sleep(f, minute).label + if (minute < f.afkUntil) ", away" else ""); Kv("Sleeps", "${Life.clock(f.bed)} to ${Life.clock(f.wake)}"); Kv("Doing", Life.busy(f, minute).ifEmpty { x.presence(f).line(minute).ifEmpty { "Nothing in particular" } }); Kv("Condition", f.cond.ifEmpty { "None" }); Kv("Under the surface", Life.offDay(f, minute) ?: "Nothing")
                Kv("Reply", if (f.holdUntil > minute && f.awaiting) "${if (f.readHold) "Left you on read, back" else "Waiting"} around ${Clock.time(f.holdUntil)}" else if (f.awaiting) "About to answer" else "Nothing pending")
            }
            Sec("Week, in their time") { val days = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"); Life.week(f).forEachIndexed { i, l -> Kv(days[i] + if (i == Life.day(f, minute)) " (today)" else "", l.joinToString("\n") { "${Life.clock(it.from)}–${Life.clock(it.to)} ${it.what}" }.ifEmpty { "Free" }) } }
            Sec("Trust") { val t = f.tier; val next = TIER_XP.getOrNull(t + 1); Txt("**${TIERS[t]}**", rich = true); Bar(if (next == null) 1f else (f.xp - TIER_XP[t]) / (next - TIER_XP[t]).toFloat(), s.accent); Txt((if (next != null) "${next - f.xp} points to ${TIERS[t + 1]}." else "As close as it gets.") + " Attachment: ${f.attach}.", size = 14f, color = s.soft) }
            Sec("Life events and follow-ups") {
                Txt(Life.event(f, minute)?.note ?: "No active event.", size = 14f)
                Lines(plans.map { "\"${it.text}\", asks ${if (it.at > minute) "around ${Clock.soon(it.at)}" else "next time"}" }, "No follow-ups planned.")
                if (f.relation == Relation.FRIEND) Txt(if (x.settings.pings && !f.blocked) "May text first after ${Clock.soon(f.nextPingAt)}." else "Won't text first.", size = 14f, color = s.soft)
            }
            Sec("Memory vault, " + (mapOf("sharp" to "sharp", "normal" to "ordinary", "scatter" to "scatterbrained")[f.memory] ?: f.memory)) { for (k in VAULT + SELF) { Txt(if (k == SELF) "said about themselves" else k, Modifier.padding(top = 4.dp), 13f, s.soft, FontWeight.Bold); Lines(vault.filter { it.kind == k }.map { it.text }, "Empty") } }
            Sec("Connections") {
                val mu = x.mutuals(f)
                if (mu.isEmpty()) Txt("No mutual friends.", size = 14f, color = s.muted) else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (m in mu) Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .08f)).clickable { u.dossier(m.id) }.padding(start = 4.dp, end = 13.dp, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Avatar(m, 26.dp, deco = false); Txt(m.shown, size = 14f, color = s.bright) } }
                for (l in lore) Txt((if (l.tell) "${x.name(l.a)} told ${x.name(l.b)}: " else "") + l.text, size = 14f, color = s.soft)
            }
            Sec("System prompt") { Txt(if (open) "Hide the full prompt" else "Show the full hidden prompt", Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 5.dp), color = s.bright, weight = FontWeight.SemiBold); if (open) SelectionContainer { Text(prompt, color = s.soft, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace) } }
        }
    }
}
