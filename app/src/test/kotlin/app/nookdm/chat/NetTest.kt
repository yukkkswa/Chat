package app.nookdm.chat

import app.nookdm.chat.data.ApiKeys
import app.nookdm.chat.data.Settings
import app.nookdm.chat.net.*
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class NetTest {
    private val server = MockWebServer()
    private lateinit var hosts: Hosts
    private var keys = ApiKeys("g key", "k", "p", "u")
    private var settings = Settings(model = "gemini-3.8-flash")
    @Before fun up() { server.start(); val u = server.url("/").toString().trimEnd('/'); hosts = Hosts(u, u, u, u) }
    @After fun down() = server.close()
    private fun say(code: Int, body: String) = server.enqueue(MockResponse.Builder().code(code).body(body).build())
    private val gemini get() = Gemini(Http(), hosts, { keys }, { settings })
    private fun ok(t: String) = """{"candidates":[{"content":{"parts":[{"thought":true,"text":"hmm"},{"text":"$t"}]}}]}"""
    private fun fails(code: String, f: suspend () -> Unit) { try { runBlocking { f() }; fail("Expected $code") } catch (e: ApiError) { assertEquals(code, e.code) } }

    @Test fun `gemini answers and thoughts stay out`() = runBlocking {
        say(200, ok("hey")); assertEquals("hey", gemini.ask("be maya", listOf(Turn("user", "hi"))))
        val r = server.takeRequest(); assertEquals("/v1beta/models/gemini-3.8-flash:generateContent", r.url.encodedPath); assertEquals("gkey", r.headers["x-goog-api-key"]); assertTrue(r.body!!.utf8().contains("systemInstruction"))
    }
    @Test fun `a busy model falls back to flash lite once`() = runBlocking { say(503, "{}"); say(200, ok("yo")); assertEquals("yo", gemini.ask(contents = listOf(Turn("user", "hi")))); server.takeRequest(); assertTrue(server.takeRequest().url.encodedPath.contains(Gemini.LITE)) }
    private fun sound(b: ByteArray) = """{"steps":[{"type":"thought"},{"type":"model_output","content":[{"type":"audio","data":"${java.util.Base64.getEncoder().encodeToString(b)}"}]}]}"""
    @Test fun `speech asks for a voice, tries the next model and takes the file header off`() = runBlocking {
        val s = Speech(Http(), hosts) { keys }; val pcm = ByteArray(9600) { it.toByte() }
        say(429, "{}"); say(200, sound(app.nookdm.chat.audio.wav(pcm))); assertArrayEquals(pcm, s.say("hey", "Puck", "tired"))
        val a = server.takeRequest(); assertEquals("/v1beta/interactions", a.url.encodedPath); assertEquals("gkey", a.headers["x-goog-api-key"]); val b = server.takeRequest().body!!.utf8()
        assertTrue(Speech.MODELS[1] in b && "\"Puck\"" in b && "\"store\":false" in b && "tired" in b); say(200, sound(pcm)); assertArrayEquals(pcm, s.say("hey", "Puck", "tired"))
        say(429, "{}"); say(429, "{}"); fails("limit") { s.say("a", "Puck", "") }; say(200, "{}"); say(200, "{}"); fails("empty") { s.say("a", "Puck", "") }; keys = ApiKeys(); fails("nokey") { s.say("a", "Puck", "") }
    }
    @Test fun `errors get a name`() {
        settings = settings.copy(fallback = false)
        say(400, """{"error":{"message":"API key not valid"}}"""); fails("badkey") { gemini.ask(contents = listOf(Turn("user", "a"))) }
        say(404, "{}"); fails("nomodel") { gemini.ask(contents = listOf(Turn("user", "a"))) }
        say(429, "{}"); fails("limit") { gemini.ask(contents = listOf(Turn("user", "a"))) }
        say(200, "{}"); fails("empty") { gemini.ask(contents = listOf(Turn("user", "a"))) }
        keys = ApiKeys(); fails("nokey") { gemini.ask(contents = listOf(Turn("user", "a"))) }
    }
    @Test fun `klipy lists gifs and explains a bad key`() = runBlocking {
        val k = Klipy(Http(), hosts, { keys }, { "me" })
        say(200, """{"result":true,"data":{"data":[{"title":"cat","file":{"sm":{"gif":{"url":"https://a.b/s.gif","width":10,"height":10}},"md":{"gif":{"url":"https://a.b/m.gif","width":200,"height":100}}}},{"title":"broken","file":{}}],"has_next":true}}""")
        val p = k.load("gifs", "cat", 1); assertEquals(1, p.items.size); assertEquals("https://a.b/m.gif", p.items[0].url); assertTrue(p.more)
        say(401, "{}"); fails("klipy") { k.load("gifs", "", 1) }; keys = ApiKeys(); fails("nokey") { k.load("gifs", "", 1) }
    }
    @Test fun `each photo key is checked on its own`() = runBlocking { val p = Photos(Http(), hosts) { keys }; say(200, """{"photos":[]}"""); p.check("pexels"); assertEquals("p", server.takeRequest().headers["Authorization"]); say(200, """{"results":[]}"""); p.check("unsplash"); assertEquals("Client-ID u", server.takeRequest().headers["Authorization"]); say(401, "{}"); fails("photo") { p.check("unsplash") } }
    @Test fun `a model that takes too long hands over to flash lite, and is skipped for a while`() = runBlocking {
        val g = Gemini(Http(), hosts, { keys }, { settings }).apply { patience = 400 }
        server.enqueue(MockResponse.Builder().code(200).body(ok("late")).headersDelay(3, java.util.concurrent.TimeUnit.SECONDS).build()); say(200, ok("quick")); say(200, ok("again"))
        assertEquals("quick", g.ask(contents = listOf(Turn("user", "hi")))); assertEquals("again", g.ask(contents = listOf(Turn("user", "hi"))))
        server.takeRequest(); assertTrue(server.takeRequest().url.encodedPath.contains(Gemini.LITE)); assertTrue(server.takeRequest().url.encodedPath.contains(Gemini.LITE))
    }
    @Test fun `thinking that leaks into the text is cut out`() {
        assertEquals("nah im good", withoutThoughts("<think>they want pizza, i should decline</think>nah im good")); assertEquals("yo", withoutThoughts("yo")); assertEquals("", withoutThoughts("<thinking>and then it was cut o"))
    }
    @Test fun `a model that only thought says so`() { settings = settings.copy(fallback = false); say(200, """{"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"thought":true,"text":"hmm"}]}}]}"""); fails("thoughts") { gemini.ask(contents = listOf(Turn("user", "a"))) } }
}
