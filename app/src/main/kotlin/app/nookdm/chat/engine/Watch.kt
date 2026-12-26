package app.nookdm.chat.engine

import androidx.compose.runtime.Immutable

/** Only Discord has it, inside a call. */
fun watchIn(theme: String) = theme == "discord"

/** Something that happens in a video, [at] so many seconds. [big] goes from 1 to 3. */
data class Beat(val at: Int, val what: String, val big: Int)

enum class Eyes { LOADING, READY, /** They only know the title. */ BLIND }

/** The video that is on in a call. */
@Immutable
data class Film(val id: String, val title: String = "", val by: String = "", val at: Int = 0, val length: Int = 0, val playing: Boolean = false, val over: Boolean = false, val eyes: Eyes = Eyes.LOADING)

private val ID = Regex("^[A-Za-z0-9_-]{11}$")
private val SITES = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com")
/** The video a link leads to, or nothing. Shared text around the link is fine. */
fun videoIn(text: String): String {
    val link = Regex("(?<![a-z0-9.-])(?:https?://)?((?:[a-z0-9-]+\\.)*(?:youtube(?:-nocookie)?\\.com|youtu\\.be))/([^\\s\"'<>]+)", RegexOption.IGNORE_CASE).find(text) ?: return ""
    val host = link.groupValues[1].lowercase(); val rest = link.groupValues[2]
    val path = rest.substringBefore('?').substringBefore('#').split('/').filter { it.isNotEmpty() }
    val id = when {
        host == "youtu.be" -> path.firstOrNull()
        host !in SITES -> null
        path.firstOrNull() == "watch" -> rest.substringAfter('?', "").substringBefore('#').split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
        path.firstOrNull() in setOf("shorts", "live", "embed", "v") -> path.getOrNull(1)
        else -> null
    }
    return id?.takeIf { ID.matches(it) }.orEmpty()
}

/**
 * Follows a video and decides when a friend has something to say about it. People on a couch don't comment on
 * everything, so the bigger the moment, the sooner it is worth a word.
 */
class Reel {
    private val beats = java.util.TreeMap<Int, Beat>()
    private var last = 0
    private var spoke = 0L
    private val passed = ArrayDeque<Beat>()

    fun add(list: List<Beat>) { for (b in list) if ((beats[b.at]?.big ?: 0) < b.big) beats[b.at] = b }

    /** What to tell them now that the video is [at] so far, or null. [free] is false while somebody is talking. */
    fun next(at: Int, now: Long, free: Boolean): String? {
        // Somebody skipped. Nothing they missed is worth talking about.
        if (at < last - 1 || at > last + 8) { last = at; passed.clear(); return null }
        if (at > last) { passed.addAll(beats.subMap(last, false, at, true).values); last = at; while (passed.size > 6) passed.removeFirst() }
        if (!free) return null
        val top = passed.filter { at - it.at <= 9 }.maxByOrNull { it.big } ?: return null
        if (now - spoke < when (top.big) { 3 -> 9_000L; 2 -> 22_000L; else -> 55_000L }) return null
        spoke = now
        val before = passed.filter { it.at < top.at }.joinToString("; ") { it.what }
        passed.clear()
        return "(on the screen${if (before.isEmpty()) "" else ", a moment ago: $before. Just"} now: ${top.what}. You both see it, so don't describe it. ${if (top.big == 3) "React the way you would, a few words or a laugh." else "One short remark, or just a small sound."})"
    }
    /** Somebody else just talked, so there is no rush. */
    fun hush(now: Long) { spoke = maxOf(spoke, now - 5_000) }
}

/** Videos are looked at in pieces this long, in seconds, so a long one doesn't use up a day's limit at once. */
const val PIECE = 600
/** The pieces that are needed soon. */
fun pieces(at: Int, length: Int): List<Int> = buildList { add(at / PIECE); if (at % PIECE > PIECE - 100 && (length <= 0 || (at / PIECE + 1) * PIECE < length)) add(at / PIECE + 1) }

fun startsFilm(f: Film) = "(they put on a video for the two of you: \"${f.title}\"${if (f.by.isEmpty()) "" else " by ${f.by}"}. You're watching it together on this call from now on. Talk less than before, like people do while they watch. If you have something to say about the pick, say it in a few words.)"
