package app.nookdm.chat.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import app.nookdm.chat.data.NookJson
import app.nookdm.chat.data.Person
import app.nookdm.chat.engine.Eyes
import app.nookdm.chat.engine.Film
import app.nookdm.chat.engine.Ongoing
import app.nookdm.chat.engine.videoIn
import app.nookdm.chat.net.at
import app.nookdm.chat.net.int
import app.nookdm.chat.net.str
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** YouTube's own player on a page of ours. [look] tells how far it is, and nothing on the page can call into the app. */
private fun page(id: String, from: Int) = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{width:100%;height:100%}</style></head><body><div id="p"></div><script>
var p=null,ready=false,error=0;
function onYouTubeIframeAPIReady(){p=new YT.Player('p',{width:'100%',height:'100%',videoId:'$id',playerVars:{autoplay:1,playsinline:1,fs:0,rel:0,start:$from,origin:location.origin},events:{onReady:function(){ready=true;p.playVideo()},onError:function(e){error=e.data}}})}
function look(){if(error||!ready)return JSON.stringify({error:error});return JSON.stringify({state:p.getPlayerState(),at:Math.floor(p.getCurrentTime()||0),length:Math.floor(p.getDuration()||0)})}
function volume(v){if(ready)p.setVolume(v)}
</script><script src="https://www.youtube.com/iframe_api" onerror="error=-1"></script></body></html>"""

private fun wrong(code: Int) = when (code) { -1 -> "YouTube can't be reached. Check your connection."; 100 -> "This video is gone or private."; 101, 150 -> "This video can only be played on YouTube. Pick another one."; else -> "YouTube couldn't play this video ($code)." }

@SuppressLint("SetJavaScriptEnabled")
private fun web(context: android.content.Context): WebView? = runCatching { WebView(context) }.getOrNull()?.apply { settings.javaScriptEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false; setBackgroundColor(android.graphics.Color.BLACK) }

/** Plays the video and reports to the call. Leaving the screen stops it, coming back goes on from the same second. */
@Composable
private fun Player(f: Film, quiet: Boolean, modifier: Modifier) {
    val u = ui; val context = LocalContext.current; val calls = u.graph.calls
    val view = remember(f.id) {
        web(context)?.apply {
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = object : WebViewClient() {
                // A tap on YouTube's logo opens YouTube, not a second page in here.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean { if (request.isForMainFrame && request.url.scheme == "https") runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }; return request.isForMainFrame }
            }
            // YouTube wants to know which app a player belongs to, and reads that from the address.
            loadDataWithBaseURL("https://${context.packageName.lowercase()}/", page(f.id, if (f.over) 0 else f.at), "text/html", "utf-8", null)
        }
    }
    if (view == null) { LaunchedEffect(Unit) { u.say("This phone has no web view, which YouTube needs"); calls.unwatch() }; return }
    LaunchedEffect(view) {
        while (true) {
            delay(500)
            view.evaluateJavascript("window.look?look():''") { raw ->
                val o = runCatching { NookJson.parseToJsonElement(NookJson.parseToJsonElement(raw).str()) }.getOrNull() ?: return@evaluateJavascript
                val e = o.at("error").int() ?: 0; val state = o.at("state").int()
                if (e != 0) { u.say(wrong(e)); calls.unwatch() } else if (state != null) calls.seen(f.id, o.at("at").int() ?: 0, o.at("length").int() ?: 0, state == 1, state == 0)
            }
        }
    }
    // The video steps back while somebody talks.
    LaunchedEffect(view, quiet) { if (!quiet) delay(600); view.evaluateJavascript("window.volume&&volume(${if (quiet) 25 else 100})", null) }
    androidx.lifecycle.compose.LifecycleResumeEffect(view) { view.onResume(); onPauseOrDispose { view.evaluateJavascript("window.p&&p.pauseVideo&&p.pauseVideo()", null); view.onPause(); calls.seen(f.id, calls.state.value?.film?.at ?: 0, calls.state.value?.film?.length ?: 0, false) } }
    AndroidView({ view }, modifier, onRelease = { it.destroy() })
}

/** The video and what your friend sees of it. */
@Composable
fun Screening(c: Ongoing, f: Film, p: Person) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF151619))) {
    val s = skin
    Player(f, c.mine || c.theirs, Modifier.fillMaxWidth().aspectRatio(16 / 9f).background(Color.Black))
    Row(Modifier.fillMaxWidth().padding(start = 13.dp, end = 3.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(f.title, size = 14.5f, color = s.bright, weight = FontWeight.SemiBold, lines = 1)
            Txt(when (f.eyes) { Eyes.LOADING -> "${p.shown} is loading the video"; Eyes.READY -> "Watching with ${p.shown}"; Eyes.BLIND -> "${p.shown} can only see the title" }, size = 12.5f, color = if (f.eyes == Eyes.READY) Online else s.muted, lines = 1)
        }
        val calls = ui.graph.calls; IconBtn(Ic.x, "Stop watching", tint = s.soft, size = 20.dp, box = 42.dp) { calls.unwatch() }
    }
}

/** Picks a video: paste a link, or look for one on YouTube itself. */
@Composable
fun VideoPicker(p: Person, close: () -> Unit) {
    val u = ui; val s = skin; val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var browse by remember { mutableStateOf(false) }
    fun start(id: String) { if (busy) return; if (id.isEmpty()) { note = "That isn't a link to a YouTube video."; return }; busy = true; note = ""; scope.launch { note = u.graph.calls.watch(id); busy = false; if (note.isEmpty()) close() } }
    BackHandler { if (browse) browse = false else close() }
    Column(Modifier.fillMaxSize().background(Color(0xFF0E0F13)).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.back, "Back", tint = Color.White, box = 46.dp) { if (browse) browse = false else close() }; Txt(if (browse) "Tap a video" else "Watch Together", Modifier.padding(start = 6.dp), 18f, Color.White, FontWeight.Bold, 1) }
        if (browse) Browser(Modifier.weight(1f).fillMaxWidth()) { browse = false; start(it) }
        else Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp)) {
            Txt("Put on a YouTube video and watch it with ${p.shown} without leaving the call.", size = 15f, color = s.soft)
            Field(text, { text = it; note = "" }, hint = "Paste a YouTube link", note = note, noteColor = Danger, onDone = { start(videoIn(text)) })
            Btn(if (busy) "Starting..." else "Start watching", Modifier.fillMaxWidth(), enabled = !busy && text.isNotBlank()) { start(videoIn(text)) }
            Btn("Search on YouTube", Modifier.fillMaxWidth(), Tone.SOFT, Ic.search, enabled = !busy) { note = ""; browse = true }
            Txt("Google looks at the video for ${p.shown}, ten minutes at a time. That uses your Gemini key. Only public videos work, and headphones sound best.", size = 13f, color = s.muted)
        }
    }
}

private fun youtube(host: String?) = host != null && listOf("youtube.com", "google.com").any { host == it || host.endsWith(".$it") }

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Browser(modifier: Modifier, pick: (String) -> Unit) {
    val context = LocalContext.current; val u = ui; val chosen by rememberUpdatedState(pick)
    var back by remember { mutableStateOf(false) }
    val view = remember {
        web(context)?.apply {
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                var done = false
                fun check(url: String?): Boolean { val x = url?.toUri() ?: return false; if (x.path != "/watch") return false; val id = videoIn(url); if (id.isEmpty()) return false; if (!done) { done = true; post { chosen(id) } }; return true }
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame && (check(request.url.toString()) || request.url.scheme != "https" || !youtube(request.url.host))
                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { back = view.canGoBack(); check(url) }
                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { check(url) }
            }
            loadUrl("https://m.youtube.com/")
        }
    }
    if (view == null) { LaunchedEffect(Unit) { u.say("This phone has no web view, which YouTube needs") }; return }
    BackHandler(back) { view.goBack() }
    AndroidView({ view as View }, modifier, onRelease = { (it as WebView).destroy() })
}
