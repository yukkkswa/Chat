package app.nookdm.chat

import app.nookdm.chat.audio.CallAudio
import app.nookdm.chat.data.NookJson
import app.nookdm.chat.engine.CallPhase
import app.nookdm.chat.engine.TestCall
import app.nookdm.chat.engine.voiceFor
import app.nookdm.chat.net.Hosts
import app.nookdm.chat.net.at
import app.nookdm.chat.net.str
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** A call with a pretend Google on the other end. The real one and a real microphone need a phone. */
class CallTest {
    private val server = MockWebServer()
    private val got = CopyOnWriteArrayList<String>()
    @Volatile private var line: WebSocket? = null
    private val audio = object : CallAudio {
        val played = CopyOnWriteArrayList<ByteArray>(); @Volatile var flushed = 0; @Volatile var stopped = 0; @Volatile var mic: ((ByteArray) -> Unit)? = null; var works = true
        override fun start(heard: (ByteArray) -> Unit): Boolean { mic = heard; return works }
        override fun play(pcm: ByteArray) { played += pcm }
        override fun flush() { flushed++ }
        override fun stop() { stopped++ }
    }
    @Before fun up() = server.start()
    @After fun down() = server.close()
    private fun call(key: String = "secret-key") = TestCall(OkHttpClient(), Hosts(gemini = server.url("/").toString().trimEnd('/')), key, audio, "Puck", "be maya")
    private fun wait(what: String, ok: () -> Boolean) { repeat(250) { if (ok()) return; Thread.sleep(20) }; fail("Waited too long: $what") }
    /** Google sends its JSON as binary frames. */
    private fun WebSocket.say(json: String) = send(json.encodeUtf8())
    private fun picksUp() = server.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) { got += text; if ("setup" in text) { line = webSocket; webSocket.say("""{"setupComplete":{}}""") } }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }
    }).build())
    private fun refuses(code: Int, reason: String) = server.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() { override fun onMessage(webSocket: WebSocket, text: String) { webSocket.close(code, reason) } }).build())

    @Test fun `a call talks both ways and hangs up`() {
        picksUp(); val c = call(); c.start(); wait("the call") { c.state.value.phase == CallPhase.LIVE && got.size >= 2 }
        val setup = NookJson.parseToJsonElement(got[0]).at("setup")
        assertEquals("models/gemini-live-1", setup.at("model").str()); assertEquals("Puck", setup.at("generationConfig").at("speechConfig").at("voiceConfig").at("prebuiltVoiceConfig").at("voiceName").str())
        assertTrue("be maya" in got[0]); assertTrue(got.none { "secret-key" in it })
        audio.mic!!(byteArrayOf(1, 2, 3, 4)); wait("the microphone") { got.any { "audio/pcm;rate=16000" in it && "AQIDBA==" in it } }
        val pcm = Base64.getEncoder().encodeToString(byteArrayOf(9, 8)); line!!.say("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"$pcm"}}]},"outputTranscription":{"text":"hey "}}}""")
        line!!.say("""{"serverContent":{"outputTranscription":{"text":"whats up"}}}"""); line!!.say("""{"serverContent":{"interrupted":true,"inputTranscription":{"text":"nothing"}}}""")
        wait("what was said") { c.state.value.lines.size == 2 }
        assertArrayEquals(byteArrayOf(9, 8), audio.played.single()); assertEquals(1, audio.flushed); assertEquals(listOf("hey whats up", "nothing"), c.state.value.lines.map { it.text })
        c.hangUp(); assertEquals(CallPhase.ENDED, c.state.value.phase); assertEquals(1, audio.stopped); c.hangUp(); assertEquals(1, audio.stopped)
    }
    @Test fun `a key without the first model gets the next one`() { refuses(1008, "model not found"); picksUp(); val c = call(); c.start(); wait("the call") { c.state.value.phase == CallPhase.LIVE }; assertEquals("gemini-4-live", c.state.value.model); c.hangUp() }
    @Test fun `what went wrong is said, and never with the key`() {
        refuses(1011, "RESOURCE_EXHAUSTED"); refuses(1011, "RESOURCE_EXHAUSTED"); call().let { c -> c.start(); wait("the end") { c.state.value.phase == CallPhase.ENDED }; assertTrue("free limit" in c.state.value.note) }
        refuses(1007, "bad secret-key"); refuses(1007, "bad secret-key"); call().let { c -> c.start(); wait("the end") { c.state.value.phase == CallPhase.ENDED }; assertFalse("secret-key" in c.state.value.note) }
        call("").let { c -> c.start(); assertTrue("API key" in c.state.value.note) }
        audio.works = false; picksUp(); call().let { c -> c.start(); wait("the end") { c.state.value.phase == CallPhase.ENDED }; assertTrue("microphone" in c.state.value.note) }
    }
}
