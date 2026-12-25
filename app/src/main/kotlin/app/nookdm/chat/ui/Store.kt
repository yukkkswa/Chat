package app.nookdm.chat.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nookdm.chat.data.Profile
import app.nookdm.chat.engine.Case
import app.nookdm.chat.engine.Catalog
import app.nookdm.chat.engine.Item
import app.nookdm.chat.engine.Rarity
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

fun Profile.wears(i: Item) = when (i.kind) { Catalog.DECO -> deco == i.id; Catalog.BANNER -> banner == i.id && bannerUrl.isEmpty(); Catalog.PLATE -> plate == i.id; Catalog.THEME -> theme == i.id; Catalog.FX -> fx == i.id; else -> i.id in badges }
fun Profile.with(i: Item, on: Boolean = true): Profile { val v = if (on) i.id else ""; return when (i.kind) { Catalog.DECO -> copy(deco = v); Catalog.BANNER -> copy(banner = v, bannerUrl = ""); Catalog.PLATE -> copy(plate = v); Catalog.THEME -> copy(theme = v); Catalog.FX -> copy(fx = v); else -> copy(badges = if (on) (badges + i.id).distinct() else badges - i.id) } }

private fun Ui.claim(i: Item) { model.run { graph.repo.own(i.key) }; sound("claim"); buzz(15) }
private fun Ui.wear(i: Item, on: Boolean) { model.run { graph.repo.editMe { it.with(i, on) } }; buzz() }
private fun Ui.gift(i: Item) {
    val to = graph.repo.friend(giftFor)
    if (to != null) { giftFor = ""; giveTo(i, to.id) } else if (graph.repo.friends.isEmpty()) say("You need a friend to gift this to") else show(Sheet.Gift(i))
}
fun Ui.giveTo(i: Item, friend: String) { giftFor = ""; model.run { graph.social.gift(friend, i) }; sound("claim"); open(friend) }

@Composable
fun StoreTab() {
    val s = skin; val u = ui; val x = snap
    val list = Catalog.of(u.storeTab)
    val friend = x.friend(u.giftFor)
    LazyVerticalGrid(GridCells.Adaptive(152.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = endSpace.calculateBottomPadding()), horizontalArrangement = Arrangement.spacedBy(11.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        if (friend != null) item("gift", { GridItemSpan(maxLineSpan) }) { Row(Modifier.background(s.card, RoundedCornerShape(s.corner)).padding(start = 13.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { Avatar(friend, 32.dp, deco = false); Txt("Picking a gift for **${friend.shown}**", Modifier.weight(1f), rich = true); IconBtn(Ic.x, "Stop gifting", size = 18.dp) { u.giftFor = "" } } }
        item("cases", { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 4.dp)) {
                Txt("Everything here is free.", Modifier.padding(bottom = 10.dp), color = s.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(11.dp)) {
                    for (c in Catalog.cases) Column(Modifier.width(196.dp).clip(RoundedCornerShape(s.corner.coerceAtLeast(10.dp))).background(Brush.linearGradient(c.colors.map { Color(it) })).clickable { u.show(Sheet.Spin(c)) }.padding(15.dp)) {
                        Icon(Ic.box, null, Modifier.size(30.dp), Color.White); Spacer(Modifier.height(24.dp)); Txt(c.name, size = 17f, color = Color.White, weight = FontWeight.ExtraBold, lines = 1); Txt(c.note, size = 13f, color = Color.White.copy(alpha = .85f), lines = 2)
                    }
                }
            }
        }
        item("kinds", { GridItemSpan(maxLineSpan) }) { Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 5.dp), Arrangement.spacedBy(8.dp)) { for ((k, n) in Catalog.KINDS) Chip(n, u.storeTab == k) { u.storeTab = k } } }
        items(list, { it.key }) { ItemCard(it, it.key in x.owned, x.me.wears(it)) }
    }
}

@Composable
private fun ItemCard(i: Item, own: Boolean, worn: Boolean) {
    val s = skin; val u = ui; val me = snap.me; val r = Color(i.rarity.color); val gifting = u.giftFor.isNotEmpty()
    // Only the rare ones move in the grid, which keeps scrolling light.
    val moves = i.rarity >= Rarity.EPIC
    Column(Modifier.clip(RoundedCornerShape(s.corner.coerceIn(8.dp, 16.dp))).background(s.card).clickable(onClickLabel = "Inspect ${i.name}") { u.show(Sheet.Inspect(i)) }) {
        Box(Modifier.fillMaxWidth().height(108.dp).background(Brush.verticalGradient(listOf(r.copy(alpha = .3f), Color.Black.copy(alpha = .25f)))), Alignment.Center) { ItemPreview(i, if (i.kind == Catalog.DECO) Modifier.size(96.dp) else Modifier.fillMaxSize(), moves, me.name) }
        Box(Modifier.fillMaxWidth().height(2.5.dp).background(r))
        Column(Modifier.padding(11.dp), Arrangement.spacedBy(2.dp)) {
            Txt(i.name, size = 15f, color = s.bright, weight = FontWeight.Bold, lines = 1); Txt(i.rarity.label, size = 12.5f, color = lerp(r, Color.White, .2f), weight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            if (gifting) Btn("Gift", Modifier.fillMaxWidth(), icon = Ic.gift, small = true) { u.giveTo(i, u.giftFor) }
            else if (!own) Btn("Claim", Modifier.fillMaxWidth(), Tone.GOOD, small = true) { u.claim(i) }
            else Btn(if (worn) "Unequip" else "Equip", Modifier.fillMaxWidth(), if (worn) Tone.SOFT else Tone.MAIN, small = true) { u.wear(i, !worn) }
        }
    }
}

/** A burst of paper in the item's color. Runs once for every new [shot]. */
@Composable
fun Burst(shot: Int, color: Color, count: Int, modifier: Modifier) {
    if (shot == 0 || !LocalMotion.current) return
    val t = remember(shot) { Animatable(0f) }
    LaunchedEffect(shot) { t.animateTo(1.5f, tween(1500, easing = androidx.compose.animation.core.LinearEasing)) }
    val bits = remember(shot) { val r = Random(shot); List(count) { floatArrayOf(r.nextFloat() * 6.283f, 90 + r.nextFloat() * 340, 2 + r.nextFloat() * 4, .7f + r.nextFloat() * .7f, r.nextFloat() * 360) } }
    Canvas(modifier) {
        val now = t.value
        for ((i, b) in bits.withIndex()) { if (now > b[3]) continue; val at = Offset(center.x + cos(b[0]) * b[1] * now * density, size.height * .42f + (sin(b[0]) * b[1] * now - 90 * now + 210 * now * now) * density); val z = b[2] * density; rotate(b[4] + now * 340, at) { drawRect(if (i % 3 == 0) Color.White else color, Offset(at.x - z / 2, at.y - z / 2), Size(z, z), 1 - now / b[3]) } }
    }
}

/** A profile card wearing the item. Drag it to tilt it, and the light moves with it. */
@Composable
fun InspectScreen(i: Item, close: () -> Unit) {
    val s = skin; val u = ui; val x = snap; val scope = rememberCoroutineScope()
    val own = i.key in x.owned; val worn = x.me.wears(i); val r = Color(i.rarity.color)
    val p = x.me.with(i)
    val tx = remember { Animatable(0f) }; val ty = remember { Animatable(0f) }; val lift = remember { Animatable(1f) }
    var shot by remember { mutableIntStateOf(0) }
    val colors = profileColors(p)
    Box(Modifier.fillMaxSize().background(Color(0xF20B0B10)).background(Brush.radialGradient(listOf(r.copy(alpha = .34f), Color.Transparent), radius = 1300f)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(4.dp)) { IconBtn(Ic.x, "Close", tint = Color.White, onClick = close) }
            Box(Modifier.weight(1f).fillMaxWidth().pointerInput(i) {
                awaitEachGesture {
                    val d = awaitFirstDown(); scope.launch { lift.animateTo(1.04f, spring(.6f, 400f)) }
                    fun to(o: Offset) { scope.launch { tx.snapTo((o.x / size.width * 2 - 1).coerceIn(-1f, 1f)) }; scope.launch { ty.snapTo((o.y / size.height * 2 - 1).coerceIn(-1f, 1f)) } }
                    to(d.position)
                    while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed) break; to(c.position); c.consume() }
                    scope.launch { tx.animateTo(0f, spring(.45f, 120f)) }; scope.launch { ty.animateTo(0f, spring(.45f, 120f)) }; scope.launch { lift.animateTo(1f) }
                }
            }, Alignment.Center) {
                Box(Modifier.width(300.dp).graphicsLayer { rotationY = tx.value * 19; rotationX = -ty.value * 15; scaleX = lift.value; scaleY = lift.value; cameraDistance = 9 * density; shadowElevation = 26.dp.toPx(); shape = RoundedCornerShape(22.dp); clip = true }.drawWithContent {
                    drawContent()
                    // Foil shifts through the rainbow, and a soft light follows your finger.
                    val a = kotlin.math.max(kotlin.math.abs(tx.value), kotlin.math.abs(ty.value)); val o = tx.value * size.width * .6f
                    if (i.rarity >= Rarity.RARE) drawRect(Brush.linearGradient(listOf(Color(0xFFFF7AD9), Color(0xFF7AE7FF), Color(0xFFFFF59A), Color(0xFFB08CFF), Color(0xFFFF7AD9)), Offset(o, ty.value * 200), Offset(o + size.width, size.height)), alpha = .05f + a * .2f, blendMode = BlendMode.Screen)
                    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = .1f + a * .28f), Color.Transparent), Offset(size.width * (.5f + tx.value * .5f), size.height * (.5f + ty.value * .5f)), size.width * .8f), blendMode = BlendMode.Screen)
                }.background(Brush.verticalGradient(colors)).border(1.5.dp, r.copy(alpha = .7f), RoundedCornerShape(22.dp))) {
                    Column {
                        Box(Modifier.fillMaxWidth().height(158.dp)) { BannerOf(p, Modifier.fillMaxWidth().height(116.dp)); Box(Modifier.align(Alignment.BottomStart).padding(start = 16.dp).background(colors.first(), CircleShape).padding(5.dp)) { Avatar(p, 78.dp, ring = colors.first(), animate = true) } }
                        Column(Modifier.padding(horizontal = 18.dp, vertical = 9.dp), Arrangement.spacedBy(5.dp)) {
                            Name(p, size = 23f, weight = FontWeight.ExtraBold); Txt(p.username, size = 14f, color = s.soft); Badges(p.badges, size = 23.dp)
                            Column(Modifier.padding(top = 7.dp, bottom = 9.dp).fillMaxWidth().background(Color.Black.copy(alpha = .24f), RoundedCornerShape(13.dp)).padding(13.dp).heightIn(min = 58.dp), Arrangement.spacedBy(4.dp)) { Txt("About me", size = 13f, color = s.soft, weight = FontWeight.Bold); Txt(p.bio.ifEmpty { "Drag the card to tilt it." }, size = 14.5f, lines = 4, rich = true) }
                        }
                    }
                    ProfileEffect(p.fx, Modifier.matchParentSize())
                }
                Burst(shot, r, 80, Modifier.matchParentSize())
            }
            Txt("${i.rarity.label} ${Catalog.KINDS.first { it.first == i.kind }.second.lowercase().removeSuffix("s")}", size = 14f, color = lerp(r, Color.White, .25f), weight = FontWeight.SemiBold); Txt(i.name, size = 24f, color = Color.White, weight = FontWeight.ExtraBold)
            Row(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(9.dp)) {
                if (own) Btn(if (worn) "Unequip" else "Equip", Modifier.weight(1.4f), if (worn) Tone.SOFT else Tone.MAIN) { u.wear(i, !worn); if (!worn) shot++ } else Btn("Claim for free", Modifier.weight(1.4f), Tone.GOOD) { u.claim(i); shot++ }
                Btn("Gift", Modifier.weight(1f), Tone.SOFT, Ic.gift) { u.gift(i) }
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)).background(s.button).clickable(onClickLabel = "Particle burst") { shot++; u.buzz(8) }, Alignment.Center) { Icon(Ic.spark, "Particle burst", Modifier.size(22.dp), Color.White) }
            }
        }
    }
}

private const val STOP = 36

/** Items race past the marker, slow down and stop on the one you got. */
@Composable
fun CaseScreen(c: Case, close: () -> Unit) {
    val u = ui; val scope = rememberCoroutineScope(); val motion = LocalMotion.current; val name = snap.me.name; val owned = snap.owned
    val pool = remember(c) { c.kinds.flatMap { Catalog.of(it) } }
    var reel by remember { mutableStateOf(List(STOP + 6) { Catalog.roll(pool) }) }
    var busy by remember { mutableStateOf(false) }
    var won by remember { mutableStateOf<Item?>(null) }
    var again by remember { mutableStateOf(false) }
    var shot by remember { mutableIntStateOf(0) }
    val cell = 118.dp; val step = with(LocalDensity.current) { cell.toPx() }
    val at = remember { Animatable(2 * step) }
    LaunchedEffect(Unit) { snapshotFlow { at.value }.map { floor(it / step + .5f).toInt() }.distinctUntilChanged().collect { if (busy) u.sound("tick") } }
    fun spin() {
        if (busy) return
        val win = Catalog.roll(c); busy = true; won = null
        reel = List(STOP + 6) { if (it == STOP) win else Catalog.roll(pool) }
        scope.launch {
            at.snapTo(2 * step)
            at.animateTo(STOP * step + (Random.nextFloat() - .5f) * step * .64f, tween(if (motion) 5600 else 60, easing = CubicBezierEasing(.08f, .72f, .12f, 1f)))
            again = win.key in u.graph.repo.owned.value
            if (!again) u.model.run { u.graph.repo.own(win.key) }
            busy = false; won = win; shot++; u.sound("claim"); u.buzz(if (win.rarity == Rarity.COMMON) 10 else 30)
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xF20B0B10)).background(Brush.radialGradient(listOf(Color(c.colors.first()).copy(alpha = .35f), Color.Transparent), radius = 1200f)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}, Alignment.Center) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Txt(c.name, size = 26f, color = Color.White, weight = FontWeight.ExtraBold, align = TextAlign.Center)
            Txt("${c.note}. Free, as often as you like.", Modifier.padding(horizontal = 30.dp), color = Color.White.copy(alpha = .7f), align = TextAlign.Center)
            BoxWithConstraints(Modifier.padding(vertical = 18.dp).fillMaxWidth().height(150.dp).clipToBounds().background(Color.Black.copy(alpha = .4f)), Alignment.CenterStart) {
                val half = with(LocalDensity.current) { maxWidth.toPx() / 2 }
                Row(Modifier.wrapContentWidth(Alignment.Start, true).requiredWidth(cell * reel.size).graphicsLayer { translationX = half - step / 2 - at.value }) {
                    reel.forEachIndexed { k, it -> val r = Color(it.rarity.color); val hit = won != null && k == STOP
                        Column(Modifier.width(cell).padding(4.dp).clip(RoundedCornerShape(12.dp)).background(Brush.verticalGradient(listOf(Color(0xFF23242C), r.copy(alpha = if (hit) .75f else .4f)))).border(if (hit) 2.dp else 0.dp, if (hit) Color.White else Color.Transparent, RoundedCornerShape(12.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
                            ItemPreview(it, Modifier.height(100.dp).fillMaxWidth(), hit, name.take(8)); Txt(it.name, Modifier.padding(6.dp), 12.5f, Color.White, FontWeight.SemiBold, 1)
                        }
                    }
                }
                Box(Modifier.align(Alignment.Center).width(3.dp).fillMaxHeight().background(Color.White))
            }
            Column(Modifier.height(60.dp), horizontalAlignment = Alignment.CenterHorizontally) { won?.let { Txt(it.name, size = 21f, color = lerp(Color(it.rarity.color), Color.White, .2f), weight = FontWeight.ExtraBold); Txt(it.rarity.label + if (again) ", you already had this one" else ", added to your collection", color = Color.White.copy(alpha = .75f)) } }
            Row(Modifier.padding(horizontal = 24.dp).widthIn(max = 420.dp), Arrangement.spacedBy(10.dp)) {
                Btn(if (busy) "Opening..." else if (won != null) "Open another" else "Open case", Modifier.weight(1f), enabled = !busy) { spin() }
                val w = won; if (w != null) Btn("Inspect", Modifier.weight(1f), Tone.SOFT) { u.show(Sheet.Inspect(w)) }
                else Btn("Close", Modifier.weight(1f), Tone.SOFT, enabled = !busy, onClick = close)
            }
            if (won != null) Btn("Close", tone = Tone.SOFT, small = true, onClick = close)
        }
        won?.let { Burst(shot, Color(it.rarity.color), if (it.rarity == Rarity.RELIC) 170 else if (it.rarity == Rarity.LEGENDARY) 120 else 70, Modifier.matchParentSize()) }
    }
}
