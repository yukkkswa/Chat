package app.nookdm.chat.net

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Only the places Pexels serves its videos from, so a file from elsewhere can't make the phone call anybody. */
fun okFilm(u: String): Boolean = okImage(u) && u.substring(8).substringBefore('/').substringBefore('?').lowercase().let { h -> '@' !in h && listOf("pexels.com", "vimeo.com", "vimeocdn.com").any { h == it || h.endsWith(".$it") } }

/** Keeps the clips of video messages in the phone's cache, so each one is loaded once. */
class Reels(private val client: OkHttpClient, private val dir: File) {
    private companion object { const val MOST = 30L * 1024 * 1024; const val ROOM = 120L * 1024 * 1024 }
    private val turn = Mutex()

    /** The clip as a file, or null when it can't be loaded. */
    suspend fun get(url: String): File? = if (!okFilm(url)) null else withContext(Dispatchers.IO) { turn.withLock { runCatching { load(url) }.getOrNull() } }

    private fun load(url: String): File {
        dir.mkdirs()
        val name = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
        val f = File(dir, "$name.mp4")
        if (f.exists()) { f.setLastModified(System.currentTimeMillis()); return f }
        val part = File(dir, "$name.part")
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful || r.body.contentLength() > MOST) throw IOException("No clip")
            part.outputStream().use { o -> r.body.byteStream().use { i -> val b = ByteArray(16_384); var all = 0L; while (true) { val n = i.read(b); if (n < 0) break; all += n; if (all > MOST) throw IOException("Too big"); o.write(b, 0, n) } } }
        }
        if (!part.renameTo(f)) throw IOException("No room")
        var room = ROOM
        for (x in dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }) { room -= x.length(); if (room < 0) x.delete() }
        return f
    }
}
