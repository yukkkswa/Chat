package app.nookdm.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nookdm.chat.engine.Emoji
import app.nookdm.chat.net.GifItem
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** GIFs, stickers and emoji under the message box. */
@Composable
fun PickerPanel(tab: String, onTab: (String) -> Unit, modifier: Modifier, onEmoji: (String) -> Unit, onSend: (GifItem, Boolean) -> Unit) {
    val s = skin
    Column(modifier.fillMaxWidth().background(s.card)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).background(s.deep, RoundedCornerShape(11.dp)).padding(3.dp)) {
            for ((k, n) in listOf("gifs" to "GIFs", "stickers" to "Stickers", "emoji" to "Emoji")) Box(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (k == tab) s.button else Color.Transparent).clickable { onTab(k) }.height(33.dp), Alignment.Center) { Txt(n, size = 14f, color = if (k == tab) Color.White else s.muted, weight = FontWeight.SemiBold) }
        }
        if (tab == "emoji") EmojiPane(Modifier.weight(1f), onEmoji) else GifPane(tab, Modifier.weight(1f)) { onSend(it, tab == "stickers") }
    }
}

@Composable
fun EmojiPane(modifier: Modifier, onPick: (String) -> Unit) {
    val s = skin; val recent = snap.prefs.recentEmoji
    var q by remember { mutableStateOf("") }
    var group by remember { mutableIntStateOf(if (recent.isEmpty()) 0 else -1) }
    // The recent list is taken once, so emoji don't move under your thumb.
    val first = remember { recent }
    val list = remember(q, group) { if (q.isNotBlank()) Emoji.groups.flatMap { it.list }.filter { q.trim().lowercase() in it[1] }.map { it[0] }.distinct().take(160) else if (group < 0) first else Emoji.groups[group].list.map { it[0] } }
    val state = rememberLazyGridState()
    LaunchedEffect(q, group) { state.scrollToItem(0) }
    Column(modifier) {
        SearchField(q, { q = it }, Modifier.padding(horizontal = 12.dp), "Search emoji")
        if (list.isEmpty()) Txt("No emoji called \"$q\".", Modifier.fillMaxWidth().weight(1f).padding(30.dp), color = s.muted, align = TextAlign.Center)
        else LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.weight(1f), state, PaddingValues(10.dp)) { items(list, { it }) { e -> Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(9.dp)).clickable { onPick(e) }, Alignment.Center) { Twemoji(e, 29.dp) } } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)) {
            @Composable fun Cat(i: Int, icon: String, name: String) = Box(Modifier.clip(RoundedCornerShape(10.dp)).background(if (group == i && q.isBlank()) s.hover else Color.Transparent).clickable { q = ""; group = i }.semantics { contentDescription = name }.padding(8.dp)) { Twemoji(icon, 23.dp) }
            if (first.isNotEmpty()) Cat(-1, "🕒", "Recent")
            Emoji.groups.forEachIndexed { i, g -> Cat(i, g.icon, g.name) }
        }
    }
}

@Composable
private fun GifPane(kind: String, modifier: Modifier, onPick: (GifItem) -> Unit) {
    val s = skin; val u = ui; val key = snap.keys.klipy; val what = if (kind == "gifs") "GIFs" else "stickers"
    if (key.isBlank()) { Box(modifier.fillMaxWidth(), Alignment.Center) { Column(Modifier.padding(30.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) { Txt("Add a free KLIPY key to search $what.", color = s.soft, align = TextAlign.Center); Btn("Open Settings", small = true) { u.page("keys") } } }; return }
    var q by remember { mutableStateOf("") }
    var items by remember(kind) { mutableStateOf<List<GifItem>>(emptyList()) }
    var page by remember(kind) { mutableIntStateOf(1) }
    var more by remember(kind) { mutableStateOf(false) }
    var busy by remember(kind) { mutableStateOf(true) }
    var error by remember(kind) { mutableStateOf("") }
    var again by remember { mutableIntStateOf(0) }
    val state = rememberLazyStaggeredGridState()
    LaunchedEffect(kind, q, again) {
        busy = true; error = ""; items = emptyList(); page = 1
        if (q.isNotEmpty()) delay(380)
        try { val r = u.graph.klipy.load(kind, q.trim(), 1); items = r.items.distinctBy { it.url }; more = r.more } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "KLIPY couldn't load right now." }
        busy = false
    }
    LaunchedEffect(page) {
        if (page < 2) return@LaunchedEffect
        try { val r = u.graph.klipy.load(kind, q.trim(), page); items = (items + r.items).distinctBy { it.url }; more = r.more && r.items.isNotEmpty() } catch (e: CancellationException) { throw e } catch (e: Exception) { more = false; u.say(e.message ?: "KLIPY couldn't load right now.") }
        busy = false
    }
    Column(modifier) {
        SearchField(q, { q = it }, Modifier.padding(horizontal = 12.dp), "Search KLIPY")
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            when {
                error.isNotEmpty() -> Column(Modifier.padding(26.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { Txt(error, color = s.soft, align = TextAlign.Center); Btn("Try again", small = true) { again++ } }
                busy && items.isEmpty() -> CircularProgressIndicator(Modifier.size(28.dp), s.accent)
                items.isEmpty() -> Txt("No $what found for \"$q\".", color = s.muted, align = TextAlign.Center)
                else -> LazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(if (kind == "gifs") 2 else 4), Modifier.fillMaxSize(), state, PaddingValues(10.dp), verticalItemSpacing = 6.dp, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(items, { _, g -> g.url }) { i, g ->
                        if (more && !busy && i >= items.size - 6) LaunchedEffect(items.size) { busy = true; page++ }
                        AsyncImage(g.thumb, g.title.ifEmpty { "Send" }, Modifier.fillMaxWidth().aspectRatio((g.w.toFloat() / g.h.coerceAtLeast(1)).coerceIn(.5f, 2.2f)).clip(RoundedCornerShape(8.dp)).background(if (kind == "gifs") s.deep else Color.Transparent).clickable { onPick(g) }, contentScale = if (kind == "gifs") ContentScale.Crop else ContentScale.Fit)
                    }
                }
            }
        }
        Txt("Powered by **KLIPY**", Modifier.fillMaxWidth().padding(vertical = 6.dp), 12f, s.muted, align = TextAlign.Center, rich = true)
    }
}
