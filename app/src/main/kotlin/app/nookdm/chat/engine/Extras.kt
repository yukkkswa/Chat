package app.nookdm.chat.engine

import app.nookdm.chat.data.DAY
import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Media
import kotlin.random.Random

/**
 * Things only one of the real apps has. New ones are made only in that theme. What is already in a chat still shows
 * after the theme changes, and a message that was meant to disappear still does.
 */
fun burstsIn(theme: String) = theme == "discord"
/** Videos you watch together are in [watchIn]. */
fun timersIn(theme: String) = theme == "signal"
fun onceIn(theme: String) = theme == "signal"
/** Dice, gifts and video messages. */
fun playIn(theme: String) = theme == "telegram"
/** Telegram plays effects in chats between two people, not in groups. */
fun effectsIn(theme: String, group: Boolean) = theme == "telegram" && !group

// ---------- Signal: disappearing messages ----------
val TIMERS = listOf(28 * DAY, 7 * DAY, DAY, 8 * HOUR, HOUR, 5 * MINUTE, 30_000L)
fun timerName(ms: Long): String {
    fun n(x: Long, unit: String) = "$x $unit${if (x == 1L) "" else "s"}"
    return when { ms <= 0 -> "Off"; ms >= 7 * DAY -> n(ms / (7 * DAY), "week"); ms >= DAY -> n(ms / DAY, "day"); ms >= HOUR -> n(ms / HOUR, "hour"); ms >= MINUTE -> n(ms / MINUTE, "minute"); else -> n(ms / 1000, "second") }
}
fun timerShort(ms: Long): String = when { ms >= 7 * DAY -> "${ms / (7 * DAY)}w"; ms >= DAY -> "${ms / DAY}d"; ms >= HOUR -> "${ms / HOUR}h"; ms >= MINUTE -> "${ms / MINUTE}m"; else -> "${ms / 1000}s" }

// ---------- Telegram: effects ----------
val EFFECTS = listOf("👍", "👎", "❤️", "🔥", "🎉", "💩")
/** The effect [s] stands for, or nothing. Emoji come with and without the sign that asks for color. */
fun effectOf(s: String): String = s.trim().removeSuffix("\uFE0F").let { e -> EFFECTS.find { it.removeSuffix("\uFE0F") == e } }.orEmpty()

// ---------- Telegram: dice ----------
private val SIDES = mapOf("🎲" to 6, "🎯" to 6, "🏀" to 5, "⚽" to 5, "🎳" to 6, "🎰" to 64)
val DICE = SIDES.keys.toList()
/** The game a message starts when it is nothing but one of these emoji. */
fun diceOf(text: String): String = text.trim().removeSuffix("\uFE0F").takeIf { it in SIDES }.orEmpty()
fun sides(emoji: String) = SIDES[emoji] ?: 6
fun toss(emoji: String) = Media(Media.DICE, title = emoji, w = Random.nextInt(sides(emoji)) + 1)
/** The three wheels of a slot machine: 0 bar, 1 grapes, 2 lemon, 3 seven. Telegram counts all 64 outcomes the same way. */
fun reels(n: Int): List<Int> = (n - 1).coerceIn(0, 63).let { v -> listOf(v % 4, v / 4 % 4, v / 16) }
/** What came out, in a few words. */
fun outcome(emoji: String, n: Int): String = when (emoji) {
    "🎯" -> when (n) { 1 -> "missed the board"; 6 -> "hit the bullseye"; 5 -> "just missed the bullseye"; else -> "hit an outer ring" }
    "🏀" -> if (n > 3) "scored" else if (n == 3) "got stuck on the rim" else "missed"
    "⚽" -> if (n > 2) "scored" else if (n == 2) "hit the post" else "missed the goal"
    "🎳" -> when (n) { 1 -> "threw a gutter ball"; 2 -> "knocked over 1 pin"; 6 -> "threw a strike"; else -> "knocked over $n pins" }
    "🎰" -> if (n == 64) "hit the jackpot, 777" else if (reels(n).distinct().size == 1) "got three of a kind" else "won nothing"
    else -> "rolled a $n"
}

// ---------- Telegram: gifts ----------
/** A small thing you send into a chat. It stays on the profile of whoever got it. */
class Present(val id: String, val emoji: String, val name: String, val from: Long, val to: Long)
val PRESENTS = listOf(
    Present("heart", "💝", "Heart", 0xFFE8638C, 0xFF8E2A55), Present("bear", "🧸", "Teddy bear", 0xFFC98A52, 0xFF6B4226), Present("rose", "🌹", "Rose", 0xFFD9485F, 0xFF6E1B35), Present("box", "🎁", "Gift box", 0xFFF0B04A, 0xFF9A4A1E),
    Present("cake", "🎂", "Cake", 0xFFF08FB0, 0xFF87406E), Present("flowers", "💐", "Bouquet", 0xFF8CC474, 0xFF35683F), Present("rocket", "🚀", "Rocket", 0xFF6C8EF0, 0xFF2C3E8A), Present("trophy", "🏆", "Trophy", 0xFFE9BE45, 0xFF8A6217),
    Present("ring", "💍", "Ring", 0xFF7FC7E8, 0xFF2F6587), Present("gem", "💎", "Diamond", 0xFF58C9E0, 0xFF235E94), Present("champagne", "🍾", "Champagne", 0xFF9BBF62, 0xFF45632B),
)
fun presentOf(id: String): Present? = PRESENTS.find { it.id == id }
