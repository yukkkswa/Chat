package app.nookdm.chat.engine

import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.SYS
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The year you can look back on right now: this one in December, the last one in January, otherwise none. */
fun recapYear(now: Long, zone: ZoneId = ZoneId.systemDefault()): Int? = Instant.ofEpochMilli(now).atZone(zone).let { if (it.monthValue == 12) it.year else if (it.monthValue == 1) it.year - 1 else null }
fun yearSpan(year: Int, zone: ZoneId = ZoneId.systemDefault()): LongRange = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() until LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()

/** Below this many messages of your own there is nothing to look back on. */
const val RECAP_MIN = 20

/** A year in numbers. Everything is counted on the phone from the chats that are still there. */
class Recap(
    val year: Int, val sent: Int, val got: Int, val days: Int, val best: Pair<LocalDate, Int>?, /** When you write the most. */ val hour: Int,
    /** Friends you talked to most, with the number of messages between you. */ val top: List<Pair<String, Int>>,
    val emoji: List<Pair<String, Int>>, val word: Pair<String, Int>?,
    /** The latest you were still up writing, and with whom. */ val late: Pair<LocalDateTime, String>?,
    val calls: Int, val minutes: Int, val longest: Pair<String, Int>?, val films: Int, val voices: Int, val met: Int,
) { val enough get() = sent >= RECAP_MIN }

fun recapOf(year: Int, all: List<Message>, people: Collection<Person>, zone: ZoneId = ZoneId.systemDefault()): Recap {
    val span = yearSpan(year, zone); val friends = people.associateBy { it.id }
    val list = all.filter { it.ts in span && it.sender != SYS && !it.deleted }
    val calls = list.filter { it.media?.type == Media.CALL && it.media.kind == Media.TALKED }
    val said = list.filter { it.media?.type != Media.CALL }
    val mine = said.filter { it.mine }
    fun at(m: Message): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(m.ts), zone)
    val perDay = mine.groupingBy { at(it).toLocalDate() }.eachCount()
    val emoji = HashMap<String, Int>(); val words = HashMap<String, Int>()
    for (m in mine) {
        for (h in Emoji.find(m.text)) emoji.merge(h.text, 1, Int::plus)
        for (w in m.text.lowercase().replace(Regex("https?://\\S+"), " ").replace('\u2019', '\'').split(Regex("[^\\p{L}']+"))) { val x = w.trim('\''); if (x.length in 3..20 && x !in COMMON) words.merge(x, 1, Int::plus) }
    }
    for (m in list) for (r in m.reactions) if (app.nookdm.chat.data.ME in r.by) emoji.merge(r.emoji, 1, Int::plus)
    fun <T : Comparable<T>> most(m: Map<T, Int>, n: Int) = m.entries.sortedWith(compareBy({ -it.value }, { it.key })).take(n).map { it.key to it.value }
    return Recap(
        year, mine.size, said.size - mine.size, perDay.size, most(perDay, 1).firstOrNull(), most(mine.groupingBy { at(it).hour }.eachCount(), 1).firstOrNull()?.first ?: 0,
        most(said.filter { it.chatId in friends }.groupingBy { it.chatId }.eachCount(), 5), most(emoji, 5), most(words, 1).firstOrNull()?.takeIf { it.second >= 5 },
        mine.filter { at(it).hour < 6 }.maxByOrNull { at(it).toLocalTime() }?.let { at(it) to it.chatId },
        calls.size, calls.sumOf { it.media!!.w } / 60, calls.filter { it.chatId in friends }.maxByOrNull { it.media!!.w }?.let { it.chatId to it.media!!.w }, calls.sumOf { it.media!!.h },
        said.count { !it.mine && it.media?.type == Media.VOICE }, people.count { it.relation == app.nookdm.chat.data.Relation.FRIEND && it.since in span },
    )
}

/** Words everybody uses all the time say nothing about anybody. */
private val COMMON = ("the and you that was for are with his they this have from one had word but not what all were when your can said there use each which she how their will other about out many then them these some her would make like him into time has look two more write see number way could people my than first been call who its now find long down day did get come made may part just know yeah yes okay dont don't " +
    "i'm im it's that's thats what's whats you're youre i'll i've ive can't cant didn't didnt isn't isnt won't wont doesn't doesnt wasn't wasnt he's she's we're they're there's let's got too also here where why really good think want need going gonna still back much very well only even because over after before again off our any ever never something anything nothing " +
    "und der die das ist ich nicht ein eine einen mit auch auf für den dem des sich aber wie was war bin hab habe hast hat haben sind wir ihr sie von noch nur schon mal dann wenn mir mich dir dich kann doch denn oder als aus bei nach").split(' ').toSet()

/** What your closest friend hears after you looked at it. */
fun recapNote(r: Recap, mutual: Boolean) = "(app information: the app just showed everyone a look back at ${r.year}. ${if (mutual) "You two were each other's top friend" else "You were the friend they wrote with the most"}, ${r.top.first().second} messages between you. Say something about that in one or two short texts, the way you would. Don't list numbers and don't get sentimental unless that's how you are.)"
