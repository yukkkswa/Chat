package app.nookdm.chat.net

import app.nookdm.chat.data.NookJson
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

sealed interface LiveEvent {
    data object Ready : LiveEvent
    /** 16 bit mono PCM at [LiveSocket.OUT_RATE]. */
    class Sound(val pcm: ByteArray) : LiveEvent
    /** You talked over them, so whatever hasn't played yet is dropped. */
    data object Interrupted : LiveEvent
    data class Heard(val text: String) : LiveEvent
    data class Said(val text: String) : LiveEvent
    data class Ended(val code: Int, val reason: String) : LiveEvent
}

/**
 * One voice call with Gemini over its Live API. Sends what the microphone hears, hands back what to play.
 * The key is only ever part of the address of the connection, which is never logged or shown.
 */
class LiveSocket(
    client: OkHttpClient, hosts: Hosts, key: String, private val model: String, private val voice: String, private val system: String,
    private val on: (LiveEvent) -> Unit,
) {
    companion object {
        const val IN_RATE = 16_000
        const val OUT_RATE = 24_000
        /** Tried in this order, for keys that can't use the first one. */
        val MODELS = listOf("gemini-live-1", "gemini-4-live")
        private const val PATH = "ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }
    @Volatile private var ready = false
    @Volatile private var over = false

    // A call is one long answer, so none of the usual time limits apply to it.
    private val socket: WebSocket = client.newBuilder().callTimeout(0, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).pingInterval(20, TimeUnit.SECONDS).build().newWebSocket(
        Request.Builder().url(hosts.gemini.toHttpUrl().newBuilder().addPathSegments(PATH).addQueryParameter("key", headerSafe(key)).build()).build(),
        object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(setup().toString()) }
            override fun onMessage(webSocket: WebSocket, text: String) = read(text)
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = read(bytes.utf8())
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); end(code, reason) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = end(response?.code ?: 0, "")
        },
    )

    private fun setup() = buildJsonObject {
        putJsonObject("setup") {
            put("model", "models/$model")
            putJsonObject("generationConfig") {
                putJsonArray("responseModalities") { add("AUDIO") }
                putJsonObject("speechConfig") { putJsonObject("voiceConfig") { putJsonObject("prebuiltVoiceConfig") { put("voiceName", voice) } } }
            }
            putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", system) }) } }
            putJsonObject("inputAudioTranscription") {}
            putJsonObject("outputAudioTranscription") {}
        }
    }

    private fun read(raw: String) {
        if (over) return
        val j = runCatching { NookJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return
        if (j.containsKey("setupComplete")) { ready = true; on(LiveEvent.Ready); return }
        val c = j.at("serverContent") ?: return
        if (c.at("interrupted").bool() == true) on(LiveEvent.Interrupted)
        for (p in c.at("modelTurn").at("parts").items()) {
            val data = p.at("inlineData").at("data").str().ifEmpty { continue }
            runCatching { Base64.getDecoder().decode(data) }.getOrNull()?.let { on(LiveEvent.Sound(it)) }
        }
        c.at("inputTranscription").at("text").str().let { if (it.isNotEmpty()) on(LiveEvent.Heard(it)) }
        c.at("outputTranscription").at("text").str().let { if (it.isNotEmpty()) on(LiveEvent.Said(it)) }
    }

    /** A moment of microphone, 16 bit mono PCM at [IN_RATE]. */
    fun send(pcm: ByteArray) {
        if (!ready || over) return
        // A slow connection drops sound instead of piling it up and falling further behind.
        if (socket.queueSize() > 256_000) return
        socket.send(buildJsonObject { putJsonObject("realtimeInput") { putJsonObject("audio") { put("data", Base64.getEncoder().encodeToString(pcm)); put("mimeType", "audio/pcm;rate=$IN_RATE") } } }.toString())
    }

    /** Has them say the first word, the way whoever picks up does. */
    fun prompt(text: String) { if (ready && !over) socket.send(buildJsonObject { putJsonObject("realtimeInput") { put("text", text) } }.toString()) }

    private fun end(code: Int, reason: String) { if (over) return; over = true; on(LiveEvent.Ended(code, reason)) }

    /** Hangs up from this side, which isn't reported back. */
    fun close() { over = true; socket.close(1000, "bye") }
}
