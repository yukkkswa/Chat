package app.nookdm.chat.net

import app.nookdm.chat.engine.Beat
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** What YouTube says about a video. */
data class Clip(val title: String, val by: String)

/** The part of a public YouTube video that Gemini looks at. Google fetches the video itself, it never passes through the phone. */
data class Footage(val video: String, val from: Int, val to: Int, /** Without the parts an older model might refuse. */ val plain: Boolean = false)

/** Knows YouTube videos, and what happens in them. */
class Cinema(http: Http, private val hosts: Hosts, keys: () -> app.nookdm.chat.data.ApiKeys, settings: () -> app.nookdm.chat.data.Settings) {
    // Looking at ten minutes of video takes much longer than answering a message.
    private val patient = Http(http.client.newBuilder().readTimeout(150, TimeUnit.SECONDS).callTimeout(170, TimeUnit.SECONDS).build())
    private val quick = http
    private val gemini = Gemini(patient, hosts, keys, settings)

    /** Null when the video doesn't exist, is private or may only be played on YouTube. */
    suspend fun look(id: String): Clip? {
        val url = hosts.youtube.toHttpUrl().newBuilder().addPathSegment("oembed").addQueryParameter("url", "https://www.youtube.com/watch?v=$id").addQueryParameter("format", "json").build()
        val r = quick.send(Request.Builder().url(url).build(), 12_000)
        if (r.status >= 500 || r.status == 429) throw ApiError("busy", "YouTube didn't answer. Try again.")
        return if (!r.ok || r.body.at("title").str().isEmpty()) null else Clip(tidy(r.body.at("title").str(), 120), tidy(r.body.at("author_name").str(), 60))
    }

    /** What happens between two moments, in seconds. Always asks the fast model: it is good enough and has the bigger limits. */
    suspend fun notes(id: String, from: Int, to: Int, plain: Boolean = false): List<Beat> {
        val ask = "Watch and listen to this part of a video. Write down what somebody on a couch would notice, laugh at or talk about, up to 45 moments spread over all of it, in order. " +
            "For each: \"at\" is the time it happens, as minutes:seconds counted from the start of the whole video. \"what\" is what is seen or said, in at most 18 plain words, with names or short quotes when they matter. " +
            "\"big\" is 3 for a moment everybody would react to, 2 for a good one, 1 for small things and changes of scene. Only what is really there, no guesses.\n" +
            "Answer with JSON only: {\"moments\":[{\"at\":\"1:05\",\"what\":\"\",\"big\":1}]}"
        val o = looseJson(gemini.ask(contents = listOf(Turn("user", ask, video = Footage(id, from, to, plain))), json = true, max = 6000, model = Gemini.LITE))
        val list = o.at("moments").items().mapNotNull { m ->
            val at = clock(m.at("at").str()) ?: return@mapNotNull null; val what = tidy(m.at("what").str(), 220)
            if (what.isEmpty()) null else Beat(at, what, (m.at("big").int() ?: 1).coerceIn(1, 3))
        }
        // Some answers count from the start of the part instead of the video.
        val shift = if (from > 0 && list.isNotEmpty() && list.all { it.at <= to - from } && list.any { it.at < from }) from else 0
        return list.map { it.copy(at = it.at + shift) }.filter { it.at in from..to }.sortedBy { it.at }
    }

    private fun tidy(s: String, max: Int) = s.replace(Regex("\\s+"), " ").replace('(', '[').replace(')', ']').trim().take(max)
}

/** Seconds from 1:05, 1:02:03 or 65. */
fun clock(s: String): Int? = s.trim().split(':').map { it.trim().toDoubleOrNull()?.toInt() ?: return null }.let { l -> if (l.size > 3) null else l.fold(0) { a, b -> a * 60 + b } }

internal fun footage(f: Footage) = buildJsonObject {
    putJsonObject("fileData") { put("fileUri", "https://www.youtube.com/watch?v=${f.video}"); put("mimeType", "video/mp4") }
    if (!f.plain) putJsonObject("videoMetadata") { put("startOffset", "${f.from}s"); put("endOffset", "${f.to}s") }
}
