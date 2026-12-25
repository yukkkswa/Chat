package app.nookdm.chat.net

import app.nookdm.chat.data.ApiKeys
import app.nookdm.chat.engine.Call
import app.nookdm.chat.engine.Dev
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Reads text out loud with Gemini. The answer is raw sound: 16 bit, mono, [RATE] samples a second. */
class Speech(private val http: Http, private val hosts: Hosts, private val keys: () -> ApiKeys) {
    companion object {
        const val RATE = 24_000
        /** The better voice first. The second one is quicker and has free use of its own. */
        val MODELS = listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts")
        private val JSON = "application/json".toMediaType()
    }

    /** Models this key can't use, for as long as the app runs. */
    private val refused = ConcurrentHashMap.newKeySet<String>()

    /** [style] says how it should sound, in plain words. */
    suspend fun say(text: String, voice: String, style: String): ByteArray {
        if (keys().gemini.isBlank()) throw ApiError("nokey", "Add your Gemini API key to hear voice notes.")
        var last: ApiError? = null
        for (m in MODELS.filter { it !in refused }.ifEmpty { MODELS }) try { return call(m, text, voice, style) } catch (e: ApiError) {
            if (e.code == "nomodel" || e.code == "denied") refused += m
            if (e.code == "badkey" || e.code == "offline") throw e
            last = e
        }
        throw if (last?.code == "limit") ApiError("limit", "Gemini's free limit for voices is used up. Try again later, or read the transcript.") else last!!
    }

    private suspend fun call(m: String, text: String, voice: String, style: String): ByteArray {
        val body = buildJsonObject {
            put("model", m)
            // Google keeps these requests for a while unless it is told not to.
            put("store", false)
            putJsonArray("input") {
                addJsonObject {
                    put("type", "user_input")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "text"); put("text", text)
                            putJsonArray("annotations") { addJsonObject { put("type", "speech_metadata"); put("style", style) } }
                        }
                    }
                }
            }
            putJsonObject("response_format") { put("type", "audio"); put("mime_type", "audio/l16"); put("sample_rate", RATE) }
            putJsonObject("generation_config") { putJsonArray("speech_config") { addJsonObject { put("voice", voice) } } }
        }
        val url = hosts.gemini.toHttpUrl().newBuilder().addPathSegments("v1beta/interactions").build()
        val from = System.currentTimeMillis()
        fun log(status: Int, reply: String) = Dev.log { Call(from, m, status, System.currentTimeMillis() - from, 0, 0, 0, "VOICE $voice\nSTYLE $style\n\n$text", reply) }
        val r = try { http.send(Request.Builder().url(url).header("x-goog-api-key", headerSafe(keys().gemini)).post(body.toString().toRequestBody(JSON)).build(), 45_000) }
        catch (e: ApiError) { log(0, "${e.code}: ${e.message}"); throw e }
        val sound = if (r.ok) r.body.at("steps").items().filter { it.at("type").str() == "model_output" }.flatMap { it.at("content").items() }.lastOrNull { it.at("type").str() == "audio" }.at("data").str() else ""
        log(r.status, if (sound.isEmpty()) r.body.toString() else "Sound, ${sound.length * 3 / 4} bytes")
        if (!r.ok) throw when (r.status) { 403 -> ApiError("denied", "This Gemini key isn't allowed to make voices."); 404 -> ApiError("nomodel", "Gemini's voices aren't available right now."); else -> refusal(r, m) }
        val pcm = runCatching { bare(Base64.getMimeDecoder().decode(sound)) }.getOrDefault(ByteArray(0))
        if (pcm.size < RATE / 5) throw ApiError("empty", "Gemini sent no sound. Try again, or read the transcript.")
        return pcm
    }
}

/** Takes the header off a WAV file. Sound without one is left as it is. */
fun bare(b: ByteArray): ByteArray {
    fun tag(at: Int) = String(b, at, 4, Charsets.US_ASCII)
    if (b.size < 44 || tag(0) != "RIFF") return b
    var at = 12
    while (at + 8 <= b.size) {
        val n = (0..3).sumOf { (b[at + 4 + it].toInt() and 0xFF) shl (8 * it) }
        if (tag(at) == "data") return b.copyOfRange(at + 8, if (n <= 0 || at + 8 + n > b.size) b.size else at + 8 + n)
        if (n < 0) break
        at += 8 + n + n % 2
    }
    return b.copyOfRange(44, b.size)
}
