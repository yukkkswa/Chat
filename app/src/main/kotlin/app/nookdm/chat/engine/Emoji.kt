package app.nookdm.chat.engine

import android.content.Context
import app.nookdm.chat.data.NookJson
import kotlinx.serialization.Serializable

@Serializable
data class EmojiGroup(val name: String, val icon: String, val list: List<List<String>>)

/** Finds emoji in text and turns them into Twemoji file names. */
object Emoji {
    const val CDN = "https://cdn.jsdelivr.net/gh/jdecked/twemoji@17.0.3/assets"
    lateinit var groups: List<EmojiGroup> private set

    fun load(context: Context) { if (!::groups.isInitialized) groups = NookJson.decodeFromString(context.assets.open("emoji.json").bufferedReader().use { it.readText() }) }

    data class Hit(val start: Int, val end: Int, val text: String)

    // These have an emoji form but are normally plain text, so they only count when a variation selector follows.
    private fun textFirst(c: Int) = c in setOf(0xA9, 0xAE, 0x203C, 0x2049, 0x2122, 0x2139) || c in 0x2194..0x21AA || c in 0x25AA..0x25FC || c in 0x2934..0x2935 || c in 0x2B05..0x2B07 || c in setOf(0x24C2, 0x2600, 0x2601, 0x2611, 0x2660, 0x2663, 0x2665, 0x2666, 0x2713, 0x2714, 0x2716, 0x271D, 0x2721, 0x2733, 0x2734, 0x2744, 0x2747, 0x27A1, 0x3030, 0x303D, 0x3297, 0x3299)
    private val SYMBOLS = setOf(
        0x231A, 0x231B, 0x2328, 0x23CF, 0x2602, 0x2603, 0x2604, 0x260E, 0x2614, 0x2615, 0x2618, 0x261D, 0x2620, 0x2622, 0x2623, 0x2626, 0x262A, 0x262E, 0x262F, 0x2638, 0x2639, 0x263A, 0x2640, 0x2642, 0x265F, 0x2668, 0x267B, 0x267E, 0x267F,
        0x26A0, 0x26A1, 0x26A7, 0x26AA, 0x26AB, 0x26B0, 0x26B1, 0x26BD, 0x26BE, 0x26C4, 0x26C5, 0x26C8, 0x26CE, 0x26CF, 0x26D1, 0x26D3, 0x26D4, 0x26E9, 0x26EA, 0x26FA, 0x26FD, 0x2702, 0x2705, 0x270F, 0x2712, 0x2728, 0x274C, 0x274E, 0x2757, 0x2763, 0x2764, 0x27B0, 0x27BF, 0x25FD, 0x25FE, 0x2B1B, 0x2B1C, 0x2B50, 0x2B55,
    )
    private fun base(c: Int) = c in 0x1F000..0x1FAFF && c !in 0x1F1E6..0x1F1FF && c !in 0x1F3FB..0x1F3FF || c in SYMBOLS || c in 0x23E9..0x23F3 || c in 0x23F8..0x23FA || c in 0x2648..0x2653 || c in 0x2692..0x2697 || c in 0x2699..0x269C || c in 0x26F0..0x26F5 || c in 0x26F7..0x26F9 || c in 0x2708..0x270D || c in 0x2753..0x2755 || c in 0x2795..0x2797
    private fun flag(c: Int) = c in 0x1F1E6..0x1F1FF
    private fun skin(c: Int) = c in 0x1F3FB..0x1F3FF

    fun find(s: CharSequence): List<Hit> {
        val out = ArrayList<Hit>()
        var i = 0
        fun at(k: Int) = if (k < s.length) Character.codePointAt(s, k) else -1
        while (i < s.length) {
            val c = at(i)
            val n = Character.charCount(c)
            if (c < 0xA9) {
                if ((c in 0x30..0x39 || c == 0x23 || c == 0x2A) && at(i + 1).let { it == 0x20E3 || it == 0xFE0F && at(i + 2) == 0x20E3 }) {
                    val e = if (at(i + 1) == 0x20E3) i + 2 else i + 3
                    out += Hit(i, e, s.substring(i, e)); i = e
                } else i += n
                continue
            }
            if (flag(c)) {
                if (flag(at(i + n))) { out += Hit(i, i + 4, s.substring(i, i + 4)); i += 4 } else i += n
                continue
            }
            val ok = if (textFirst(c)) at(i + n) == 0xFE0F else base(c) && at(i + n) != 0xFE0E
            if (!ok) { i += n; continue }
            var e = i + n
            while (true) {
                if (at(e) == 0xFE0F) e++
                if (skin(at(e))) e += 2
                while (at(e) in 0xE0020..0xE007F) e += 2 // the flags of England, Scotland and Wales
                val next = if (at(e) == 0x200D) at(e + 1) else -1
                if (next > 0 && (base(next) || textFirst(next))) e += 1 + Character.charCount(next) else break
            }
            out += Hit(i, e, s.substring(i, e)); i = e
        }
        return out
    }

    fun first(s: String): String = find(s).firstOrNull()?.text ?: ""

    /** How many emoji a message is made of, when it is nothing but emoji. Otherwise 0. */
    fun onlyCount(s: String): Int { val h = find(s); return if (h.isNotEmpty() && s.filterIndexed { i, c -> !c.isWhitespace() && h.none { i in it.start until it.end } }.isEmpty()) h.size else 0 }

    /** The file name Twemoji uses: hex code points, without the variation selector unless the sequence is joined. */
    fun code(e: String): String {
        val cps = e.codePoints().toArray().toList()
        val c = (if (0x200D in cps) cps else cps.filter { it != 0xFE0F }).joinToString("-") { Integer.toHexString(it) }
        return if (c.startsWith("1f441-fe0f-200d")) "1f441-200d-1f5e8" else c
    }

    fun url(e: String, big: Boolean = false) = if (big) "$CDN/svg/${code(e)}.svg" else "$CDN/72x72/${code(e)}.png"
}
