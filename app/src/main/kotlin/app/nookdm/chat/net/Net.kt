package app.nookdm.chat.net

import app.nookdm.chat.data.ApiKeys
import app.nookdm.chat.data.NookJson
import app.nookdm.chat.data.Settings
import app.nookdm.chat.engine.Call
import app.nookdm.chat.engine.Dev
import app.nookdm.chat.engine.Persona
import app.nookdm.chat.engine.pick
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call as HttpCall
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** [code] is one of nokey, badkey, nomodel, limit, busy, empty, offline, timeout, klipy, photo, nophoto, thoughts or bad. */
class ApiError(val code: String, message: String) : Exception(message)

data class Turn(val role: String, val text: String, val images: List<String> = emptyList(), val video: Footage? = null)
data class HttpReply(val status: Int, val body: JsonElement?) { val ok get() = status in 200..299 }

fun JsonElement?.at(key: String): JsonElement? = (this as? JsonObject)?.get(key)
fun JsonElement?.at(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)
fun JsonElement?.items(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
fun JsonElement?.str(): String = (this as? JsonPrimitive)?.contentOrNull ?: ""
fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toDoubleOrNull()?.toInt() }
fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong()
fun JsonElement?.double(): Double? = (this as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull

/** Reads JSON even when the model wrapped it in a code fence or a sentence. */
fun looseJson(t: String): JsonElement? {
    val s = t.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    fun read(x: String) = runCatching { NookJson.parseToJsonElement(x) }.getOrNull()?.takeIf { it is JsonObject || it is JsonArray }
    return read(s) ?: Regex("[\\[{][\\s\\S]*[\\]}]").find(s)?.let { read(it.value) }
}

fun okImage(u: String) = Regex("^https://[^\\s\"'<>\\\\]+$", RegexOption.IGNORE_CASE).matches(u)

/** Where the services live. Tests point these at a local server. */
data class Hosts(val gemini: String = "https://generativelanguage.googleapis.com", val klipy: String = "https://api.klipy.com", val pexels: String = "https://api.pexels.com", val unsplash: String = "https://api.unsplash.com", val youtube: String = "https://www.youtube.com")

class Http(val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()) {
    /** [limit] is how many milliseconds the whole call may take, answer included. */
    suspend fun send(request: Request, limit: Long = 0): HttpReply {
        val r = client.newCall(request).also { if (limit > 0) it.timeout().timeout(limit, TimeUnit.MILLISECONDS) }.await()
        return withContext(Dispatchers.IO) {
            try { r.use { res -> HttpReply(res.code, runCatching { NookJson.parseToJsonElement(res.body.string()) }.getOrElse { if (it is IOException) throw it else null }) } }
            catch (e: IOException) { throw offline(e) }
        }
    }

    private fun offline(e: IOException) = if (e is InterruptedIOException) ApiError("timeout", "That took too long. Check your connection.") else ApiError("offline", "You're offline or the service can't be reached.")

    private suspend fun HttpCall.await(): Response = suspendCancellableCoroutine { c ->
        c.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: HttpCall, response: Response) { if (c.isActive) c.resume(response) else response.close() }
            override fun onFailure(call: HttpCall, e: IOException) { if (c.isActive) c.resumeWith(Result.failure(offline(e))) }
        })
    }
}

class Gemini(private val http: Http, private val hosts: Hosts, private val keys: () -> ApiKeys, private val settings: () -> Settings) {
    companion object {
        const val LITE = "gemini-flash-lite-latest"
        val MODELS = listOf("gemini-flash-latest" to "Gemini Flash (newest)", LITE to "Gemini Flash-Lite (newest, fastest)", "gemini-3.8-flash" to "Gemini 3.8 Flash", "gemini-3.5-flash-lite" to "Gemini 3.5 Flash-Lite")
        private val JSON = "application/json".toMediaType()
    }

    /** Models that turned down a thinking setting while the app has been running. */
    private val noThink = ConcurrentHashMap.newKeySet<String>()
    /** Models that were too slow, and until when they are left alone. */
    private val slow = ConcurrentHashMap<String, Long>()
    private fun thinking(m: String): JsonObject? = when {
        m in noThink || !m.startsWith("gemini") -> null
        "2.5" in m -> if ("pro" in m) null else buildJsonObject { put("thinkingBudget", 0) }
        "2.0" in m || "1.5" in m -> null
        else -> buildJsonObject { put("thinkingLevel", if ("flash-lite" in m) "MINIMAL" else "LOW") }
    }

    fun model(): String = settings().let { s -> s.customModel.trim().removePrefix("models/").ifEmpty { s.model } }

    /** How long the picked model gets before the fast one steps in. Tests shorten it. */
    var patience = 22_000L

    suspend fun ask(system: String = "", contents: List<Turn>, json: Boolean = false, max: Int = 2048, model: String? = null): String {
        if (keys().gemini.isBlank()) throw ApiError("nokey", "Add your Gemini API key to start chatting.")
        val first = model ?: model()
        val spare = settings().fallback && first != LITE
        // A model that just kept someone waiting would do it again, so for a few minutes the fast one answers.
        if (spare && (slow[first] ?: 0) > System.currentTimeMillis()) try { return call(LITE, system, contents, json, max, 0) } catch (_: ApiError) { slow.remove(first) }
        return try { call(first, system, contents, json, max, if (spare) patience else 0) }
        catch (e: ApiError) {
            if (e.code == "timeout") slow[first] = System.currentTimeMillis() + 5 * 60_000
            if (!spare || e.code !in setOf("limit", "busy", "nomodel", "timeout", "thoughts")) throw e
            try { call(LITE, system, contents, json, max, 0) } catch (_: ApiError) { throw e }
        }
    }

    suspend fun askJson(contents: String, max: Int = 1024, model: String? = null): JsonElement? = looseJson(ask(contents = listOf(Turn("user", contents)), json = true, max = max, model = model))

    private suspend fun call(m: String, system: String, contents: List<Turn>, json: Boolean, max: Int, limit: Long): String {
        val think = thinking(m)
        val body = buildJsonObject {
            putJsonArray("contents") {
                for (t in contents) addJsonObject {
                    put("role", t.role)
                    putJsonArray("parts") {
                        if (t.video != null) add(footage(t.video))
                        addJsonObject { put("text", t.text) }
                        for (i in t.images) addJsonObject { putJsonObject("inlineData") { put("mimeType", "image/jpeg"); put("data", i) } }
                    }
                }
            }
            // Thinking counts as output, so it gets room of its own. Without that a long thought leaves nothing for the reply.
            putJsonObject("generationConfig") { put("maxOutputTokens", max + if ("2.0" in m || "1.5" in m) 0 else 6144); if (json) put("responseMimeType", "application/json"); if (think != null) put("thinkingConfig", think); if (contents.any { it.video?.plain == false }) put("mediaResolution", "MEDIA_RESOLUTION_LOW") }
            if (system.isNotEmpty()) putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", system) } } }
        }
        val url = hosts.gemini.toHttpUrl().newBuilder().addPathSegments("v1beta/models").addPathSegment("$m:generateContent").build()
        val from = System.currentTimeMillis()
        fun log(status: Int, answer: JsonElement?, reply: String) = Dev.log {
            val u = answer.at("usageMetadata")
            Call(from, m, status, System.currentTimeMillis() - from, u.at("promptTokenCount").int() ?: 0, u.at("thoughtsTokenCount").int() ?: 0, u.at("candidatesTokenCount").int() ?: 0, (if (system.isEmpty()) "" else "SYSTEM\n$system\n\n") + contents.joinToString("\n") { "${it.role.uppercase()}: ${it.text}${if (it.images.isEmpty()) "" else " [${it.images.size} photo]"}" }, reply)
        }
        val r = try { http.send(Request.Builder().url(url).header("x-goog-api-key", headerSafe(keys().gemini)).post(body.toString().toRequestBody(JSON)).build(), limit) }
        catch (e: ApiError) { log(0, null, "${e.code}: ${e.message}"); throw if (e.code == "timeout") ApiError("timeout", "Gemini took too long to answer. Try again, or pick Flash-Lite in Settings.") else e }
        log(r.status, r.body, r.body.toString())
        if (!r.ok) {
            if (r.status == 400 && think != null && r.body.at("error").toString().contains("think", true)) { noThink += m; return call(m, system, contents, json, max, limit) }
            throw refusal(r, m)
        }
        val c = r.body.at("candidates").at(0)
        val parts = c.at("content").at("parts").items()
        val text = withoutThoughts(parts.filter { it.at("thought").bool() != true }.joinToString("") { it.at("text").str() })
        if (text.isEmpty()) {
            val refused = r.body.at("promptFeedback").at("blockReason").str().isNotEmpty() || Regex("SAFETY|PROHIBITED|BLOCKLIST").containsMatchIn(c.at("finishReason").str())
            if (refused) throw ApiError("empty", "Gemini declined to answer that one.")
            // It thought and never got to the answer.
            if (parts.isNotEmpty() || c.at("finishReason").str() == "MAX_TOKENS") throw ApiError("thoughts", "Gemini got lost in thought. Try again.")
            throw ApiError("empty", "No reply came through.")
        }
        return text
    }

    /** Checks the key and returns the chat models it can use. */
    suspend fun models(): List<String> {
        val url = hosts.gemini.toHttpUrl().newBuilder().addPathSegments("v1beta/models").addQueryParameter("pageSize", "200").build()
        val r = http.send(Request.Builder().url(url).header("x-goog-api-key", headerSafe(keys().gemini)).build())
        if (!r.ok) throw ApiError("badkey", if (r.status == 429) "Rate limited. Try again in a minute." else "That Gemini key didn't work.")
        return r.body.at("models").items().filter { m -> m.at("supportedGenerationMethods").items().any { it.str() == "generateContent" } }.map { it.at("name").str().removePrefix("models/") }
            .filter { Regex("^(gemini|gemma)").containsMatchIn(it) && !Regex("image|tts|audio|live|robotics|computer|embedding").containsMatchIn(it) }
    }
}

/** Why Gemini said no, in words for the person. */
fun refusal(r: HttpReply, m: String): ApiError = when {
    Regex("API_KEY_INVALID|API key not valid|API key expired", RegexOption.IGNORE_CASE).containsMatchIn(r.body.at("error").toString()) || r.status == 401 -> ApiError("badkey", "Your Gemini API key isn't valid.")
    r.status == 403 -> ApiError("badkey", "This Gemini key isn't allowed to use that model.")
    r.status == 404 -> ApiError("nomodel", "The model \"$m\" wasn't found. Pick another in Settings.")
    r.status == 429 -> ApiError("limit", "Gemini's rate limit was reached. Wait a little, then retry.")
    r.status >= 500 -> ApiError("busy", "Gemini is busy right now.")
    else -> ApiError("bad", r.body.at("error").at("message").str().take(160).ifEmpty { "Gemini returned error ${r.status}." })
}

private val THOUGHT_TAG = Regex("<(think|thinking|thought|thoughts|reasoning)>[\\s\\S]*?(</\\1>|$)", RegexOption.IGNORE_CASE)
private val THOUGHT_START = Regex("^\\s*(\\*\\*)?(thoughts?|thinking( process)?|reasoning|analysis)(\\*\\*)?\\s*(:|\\n)", RegexOption.IGNORE_CASE)

/**
 * Some models write their thinking into the answer instead of marking it. None of that may reach a chat. What comes
 * back is the answer alone, or nothing when there was only thinking.
 */
fun withoutThoughts(raw: String): String {
    var t = THOUGHT_TAG.replace(raw, "").replace(Regex("</(think|thinking|thought|thoughts|reasoning)>", RegexOption.IGNORE_CASE), "").trim()
    if (THOUGHT_START.containsMatchIn(t)) {
        val tag = Regex("\\[\\s*VIBE", RegexOption.IGNORE_CASE).findAll(t).lastOrNull()
        val gap = Regex("\\n\\s*\\n").findAll(t).lastOrNull()
        val json = Regex("(?m)^\\s*[\\[{]").find(t)
        t = when { tag != null -> t.substring(tag.range.first); json != null -> t.substring(json.range.first); gap != null -> t.substring(gap.range.last + 1); else -> "" }
    }
    return t.trim()
}

/** A pasted key can carry spaces or odd characters that OkHttp would refuse with a crash. */
fun headerSafe(k: String) = k.filter { it.code in 33..126 }

data class GifItem(val thumb: String, val url: String, val w: Int, val h: Int, val title: String)
data class GifPage(val items: List<GifItem>, val more: Boolean)

class Klipy(private val http: Http, private val hosts: Hosts, private val keys: () -> ApiKeys, private val customer: () -> String) {
    /** [kind] is gifs or stickers. An empty [q] shows what is trending. */
    suspend fun load(kind: String, q: String, page: Int): GifPage {
        val key = keys().klipy.trim()
        if (key.isEmpty()) throw ApiError("nokey", "Add a free KLIPY key to use GIFs and stickers.")
        val url = hosts.klipy.toHttpUrl().newBuilder().addPathSegments("api/v1").addPathSegment(key).addPathSegment(kind).addPathSegment(if (q.isEmpty()) "trending" else "search")
            .addQueryParameter("page", "$page").addQueryParameter("per_page", "20").apply { if (q.isNotEmpty()) addQueryParameter("q", q) }.addQueryParameter("customer_id", customer()).build()
        val r = http.send(Request.Builder().url(url).build())
        if (!r.ok || r.body.at("result").bool() == false) throw ApiError("klipy", when (r.status) { 429 -> "KLIPY's rate limit was reached. Try again soon."; 401, 403, 404 -> "KLIPY didn't accept that API key."; else -> "KLIPY couldn't load right now." })
        val d = r.body.at("data")
        val list = if (d is JsonArray) d else d.at("data").items()
        fun find(file: JsonElement?, sizes: List<String>): JsonElement? { for (s in sizes) for (f in listOf("webp", "gif")) file.at(s).at(f)?.let { if (okImage(it.at("url").str())) return it }; return null }
        val items = list.mapNotNull { it ->
            val f = it.at("file")
            val small = find(f, listOf("sm", "xs", "md", "hd")) ?: return@mapNotNull null
            val full = find(f, listOf("md", "hd", "sm", "xs")) ?: return@mapNotNull null
            GifItem(small.at("url").str(), full.at("url").str(), full.at("width").int() ?: 200, full.at("height").int() ?: 200, it.at("title").str().take(120))
        }
        return GifPage(items, d.at("has_next").bool() ?: (items.size >= 20))
    }
}

/** A short clip without sound, for a video message. */
class Film(val url: String, val thumb: String, val credit: String, val seconds: Int)

data class Photo(val url: String, val credit: String, val report: String = "")

/** Optional profile pictures from Pexels or Unsplash. */
class Photos(private val http: Http, private val hosts: Hosts, private val keys: () -> ApiKeys) {
    val ready: Boolean get() = keys().run { pexels.isNotBlank() || unsplash.isNotBlank() }

    /** Pictures come cut to [w] by [h]. */
    suspend fun search(query: String, page: Int = Random.nextInt(1, 4), w: Int = 256, h: Int = 256): List<Photo> {
        val k = keys()
        return if (k.pexels.isNotBlank()) pexels(query, page, w, h) else if (k.unsplash.isNotBlank()) unsplash(query, page, w, h) else throw ApiError("nophoto", "Add a free Pexels or Unsplash key in Settings to use photos.")
    }

    /** Tries one key, whichever service searches normally use. */
    suspend fun check(service: String) { if (service == "pexels") pexels("sky", 1, 256, 256) else unsplash("sky", 1, 256, 256) }

    private suspend fun pexels(query: String, page: Int, w: Int, h: Int): List<Photo> {
        val url = "${hosts.pexels}/v1/search".toHttpUrl().newBuilder().addQueryParameter("query", query).addQueryParameter("per_page", "30").addQueryParameter("page", "$page").build()
        val r = http.send(Request.Builder().url(url).header("Authorization", headerSafe(keys().pexels)).build())
        if (!r.ok) throw ApiError("photo", if (r.status == 401) "Pexels didn't accept that key." else "Pexels couldn't load right now.")
        return r.body.at("photos").items().map { Photo("${it.at("src").at("original").str()}?auto=compress&cs=tinysrgb&fit=crop&w=$w&h=$h", "Photo by ${it.at("photographer").str()} on Pexels") }.filter { okImage(it.url) }
    }

    /** Only Pexels has videos. */
    val films: Boolean get() = keys().pexels.isNotBlank()

    suspend fun film(query: String): Film? {
        val url = "${hosts.pexels}/v1/videos/search".toHttpUrl().newBuilder().addQueryParameter("query", query).addQueryParameter("per_page", "20").build()
        val r = http.send(Request.Builder().url(url).header("Authorization", headerSafe(keys().pexels)).build())
        if (!r.ok) throw ApiError("photo", if (r.status == 401) "Pexels didn't accept that key." else "Pexels couldn't load right now.")
        return r.body.at("videos").items().mapNotNull { v ->
            // The smallest one that still looks fine in a circle. These load over somebody's mobile data.
            val f = v.at("video_files").items().filter { it.at("file_type").str() == "video/mp4" && okFilm(it.at("link").str()) }.sortedBy { minOf(it.at("width").int() ?: 9999, it.at("height").int() ?: 9999) }
            val best = f.firstOrNull { minOf(it.at("width").int() ?: 0, it.at("height").int() ?: 0) >= 320 } ?: f.lastOrNull() ?: return@mapNotNull null
            Film(best.at("link").str(), v.at("image").str().takeIf(::okImage).orEmpty(), "Video by ${v.at("user").at("name").str().ifEmpty { "unknown" }} on Pexels", v.at("duration").int() ?: 0)
        }.let { l -> l.filter { it.seconds in 4..40 }.ifEmpty { l } }.take(8).randomOrNull()
    }

    private suspend fun unsplash(query: String, page: Int, w: Int, h: Int): List<Photo> {
        val url = "${hosts.unsplash}/search/photos".toHttpUrl().newBuilder().addQueryParameter("query", query).addQueryParameter("per_page", "30").addQueryParameter("page", "$page").addQueryParameter("content_filter", "high").build()
        val r = http.send(Request.Builder().url(url).header("Authorization", "Client-ID ${headerSafe(keys().unsplash)}").build())
        if (!r.ok) throw ApiError("photo", if (r.status == 401) "Unsplash didn't accept that key." else "Unsplash couldn't load right now.")
        return r.body.at("results").items().map { Photo("${it.at("urls").at("raw").str()}&w=$w&h=$h&fit=crop&q=80&fm=jpg", "Photo by ${it.at("user").at("name").str().ifEmpty { "unknown" }} on Unsplash", it.at("links").at("download_location").str()) }.filter { okImage(it.url) }
    }

    suspend fun forPersona(p: Persona, used: Set<String>): Photo? {
        val list = search(p.pq.pick()).ifEmpty { search(p.pq.first(), 1) }
        val x = list.filter { it.url !in used }.randomOrNull() ?: list.firstOrNull() ?: return null
        used(x)
        return x
    }

    /** Unsplash asks apps to report when a photo is actually used. */
    suspend fun used(x: Photo) {
        if (x.report.startsWith("${hosts.unsplash}/")) runCatching { http.send(Request.Builder().url(x.report).header("Authorization", "Client-ID ${headerSafe(keys().unsplash)}").build()) }
    }
}
