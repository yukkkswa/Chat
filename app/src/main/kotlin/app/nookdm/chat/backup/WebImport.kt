package app.nookdm.chat.backup

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import app.nookdm.chat.data.Backup
import app.nookdm.chat.data.Legacy
import app.nookdm.chat.data.MediaFiles
import app.nookdm.chat.data.NookJson
import app.nookdm.chat.net.at
import app.nookdm.chat.net.items
import app.nookdm.chat.net.str
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Versions 1 and 2 ran inside a web view and kept everything in its local storage. Updating to this version keeps
 * that storage, so it is read once, through a web view that never touches the network.
 */
class WebImport(private val context: Context, private val files: MediaFiles) {
    val possible: Boolean get() = File(context.dataDir, "app_webview").walkTopDown().maxDepth(4).any { it.name == "Local Storage" }

    suspend fun read(): Backup? = withTimeoutOrNull(45_000) {
        withContext(Dispatchers.Main) {
            val web = runCatching { open() }.getOrNull() ?: return@withContext null
            try {
                fun parse(s: String?): JsonElement? = s?.let { runCatching { NookJson.parseToJsonElement(it) }.getOrNull() }
                suspend fun item(key: String): JsonElement? = parse(parse(web.run("localStorage.getItem(${JsonPrimitive(key)})")).str())
                val state = item("nook.state") as? JsonObject ?: return@withContext null
                val chats = (state.at("friends").items() + state.at("groups").items()).map { it.at("id").str() }.filter { it.isNotEmpty() }
                val messages = chats.associateWith { item("nook.msgs.$it") }.filterValues { it != null }.mapValues { it.value!! }
                val old = JsonObject(buildMap { put("state", state); put("messages", JsonObject(messages)); item("nook.keys")?.let { put("keys", it) }; put("version", JsonPrimitive("2.0.0")) })
                withContext(Dispatchers.Default) { Legacy(files).read(old).let { b -> Backup.parse(NookJson.encodeToString(Backup.serializer(), b), files) } }.takeIf { it.worthKeeping || !it.keys?.gemini.isNullOrEmpty() }
            } finally { web.destroy() }
        }
    }

    /** The old copy of your API keys wasn't encrypted, so it goes once the new one is stored. */
    suspend fun forgetKeys() { withTimeoutOrNull(10_000) { withContext(Dispatchers.Main) { runCatching { open() }.getOrNull()?.let { it.run("localStorage.removeItem('nook.keys')"); it.destroy() } } } }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun open(): WebView = suspendCancellableCoroutine { c ->
        val web = WebView(context)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.blockNetworkLoads = true
        web.webViewClient = object : WebViewClient() { override fun onPageFinished(view: WebView, url: String?) { if (c.isActive) c.resume(view) } }
        c.invokeOnCancellation { web.post { web.destroy() } }
        web.loadDataWithBaseURL("https://localhost/", "<!doctype html><title>Nook</title>", "text/html", "utf-8", null)
    }

    private suspend fun WebView.run(js: String): String? = suspendCancellableCoroutine { c -> evaluateJavascript(js) { if (c.isActive) c.resume(it) } }
}
