package app.nookdm.chat

import app.nookdm.chat.data.NookJson
import app.nookdm.chat.engine.CallPhase
import app.nookdm.chat.engine.By
import app.nookdm.chat.engine.Leash
import app.nookdm.chat.engine.Talk
import app.nookdm.chat.engine.voiceFor
import app.nookdm.chat.net.Hosts
import app.nookdm.chat.net.at
import app.nookdm.chat.net.str
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    private val audio = PretendPhone()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Before fun up() = server.start()
    @After fun down() { scope.cancel(); server.close() }
    private fun call(key: String = "secret-key", leash: Leash? = null) = Talk(OkHttpClient(), Hosts(gemini = server.url("/").toString().trimEnd('/')), key, audio, "Puck", "be maya", scope, leash = leash)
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
        repeat(4) { refuses(1007, "bad secret-key") }; call().let { c -> c.start(); wait("the end") { c.state.value.phase == CallPhase.ENDED }; assertFalse("secret-key" in c.state.value.note) }
        call("").let { c -> c.start(); assertTrue("API key" in c.state.value.note) }
        audio.works = false; picksUp(); call().let { c -> c.start(); wait("the end") { c.state.value.phase == CallPhase.ENDED }; assertTrue("microphone" in c.state.value.note) }
    }

    @Test fun `a setup Google doesn't know is tried again in short`() {
        refuses(1007, "Unknown name"); refuses(1007, "Unknown name"); picksUp(); val c = call(); c.start(); wait("the call") { c.state.value.phase == CallPhase.LIVE }
        assertTrue("sessionResumption" !in got.first { "setup" in it } && "gemini-live-1" in got.first { "setup" in it }); c.hangUp()
    }
    @Test fun `a broken connection is made again and the talk goes on`() {
        picksUp(); picksUp(); val c = call(); c.start(); wait("the call") { got.size >= 2 }
        line!!.say("""{"sessionResumptionUpdate":{"newHandle":"h-1","resumable":true}}"""); line!!.say("""{"serverContent":{"outputTranscription":{"text":"so anyway"}}}"""); wait("the words") { c.state.value.lines.size == 1 }
        val old = line; old!!.close(1011, "gone"); wait("the new line") { line !== old && !c.state.value.weak && got.count { "setup" in it } == 2 }
        assertTrue("h-1" in got.last { "setup" in it }); assertEquals(CallPhase.LIVE, c.state.value.phase); assertEquals("so anyway", c.state.value.lines.single().text); assertEquals(0, audio.stopped)
        // Nobody picks up a second time in the middle of a call.
        assertEquals(1, got.count { "picked up" in it }); c.hangUp()
    }
    @Test fun `a new connection is made before Google closes the old one`() {
        picksUp(); picksUp(); val c = call(); c.start(); wait("the call") { got.size >= 2 }
        line!!.say("""{"sessionResumptionUpdate":{"newHandle":"h-2","resumable":true}}"""); line!!.say("""{"goAway":{"timeLeft":"10s"}}"""); wait("the new line") { got.any { "h-2" in it } }; assertEquals(CallPhase.LIVE, c.state.value.phase); c.hangUp()
    }
    @Test fun `they hang up, but only after their last words`() {
        picksUp(); val c = call(); c.start(); wait("the call") { c.state.value.phase == CallPhase.LIVE && line != null }
        audio.rest = 900; line!!.say("""{"toolCall":{"functionCalls":[{"id":"1","name":"hang_up","args":{}}]}}"""); Thread.sleep(1300); assertEquals(CallPhase.LIVE, c.state.value.phase)
        audio.rest = 0; wait("the end") { c.state.value.phase == CallPhase.ENDED }; assertEquals(By.THEM, c.state.value.by); assertEquals("", c.state.value.note)
    }
    @Test fun `muted means silence, and both sides show who talks`() {
        picksUp(); val c = call(); c.start(); wait("the call") { c.state.value.phase == CallPhase.LIVE }
        fun shout() = ByteArray(320) { if (it % 2 == 1) 40 else 0 }
        audio.mic!!(shout()); wait("your edge") { c.state.value.mine }; audio.rest = 500; wait("their edge") { c.state.value.theirs }
        val n = got.size; c.muted = true; audio.mic!!(shout()); wait("the sound") { got.size > n }; assertTrue(Base64.getEncoder().encodeToString(ByteArray(320)) in got.last()); wait("no edge") { !c.state.value.mine }; c.hangUp()
    }
    @Test fun `they have to go at some point, and a real call wins`() {
        picksUp(); val c = call(leash = Leash(200, "Food is ready.")); c.start(); wait("the reason") { got.any { "Food is ready" in it } }
        audio.real = true; wait("the end") { c.state.value.phase == CallPhase.ENDED }; assertEquals(By.ME, c.state.value.by); assertEquals(1, audio.stopped)
    }
    @Test fun `nobody leaves while it is serious`() {
        picksUp(); val c = call(leash = Leash(900, "Food is ready.")); c.start(); wait("the call") { c.state.value.phase == CallPhase.LIVE && line != null }
        line!!.say("""{"serverContent":{"inputTranscription":{"text":"i want to die"}}}"""); Thread.sleep(1500); assertTrue(got.none { "Food is ready" in it }); c.hangUp()
    }
}
