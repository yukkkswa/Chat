package app.nookdm.chat.engine

import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.SYS
import java.time.Instant
import java.time.ZoneId

/** Words people pick up from each other. Anything outside this list is just a word. */
private val SLANG_WORDS = ("bruh fr frfr ngl lowkey highkey tbh ong bet deadass finna sus mid based cooked goated oof yikes pog kek lmao lmfao rofl xd ikr idc idk istg smh wtv tysm ily bestie bro broski dude mate bud wild insane valid " +
    "slay aight hella peak rn imo iykyk npc yap yapping delulu crazy banger sheesh welp eh meh yo yoo ayo hehe hihi haha hahaha kekw digga alter krass junge lol lel omg omfg bffr nah yeahh yessir fire gg wp skibidi rizz vibe vibes").split(" ").toSet()
private val WORD = Regex("[\\p{L}']+")

private fun words(m: Message): Set<String> = WORD.findAll(m.text.lowercase()).mapTo(HashSet()) { it.value }

/** What a friend can't help noticing about how you text, from the chat itself. [log] runs from old to new. */
fun habits(log: List<Message>): List<String> {
    val chat = log.filter { it.sender != SYS && !it.deleted }
    val mine = chat.filter { it.mine }
    if (mine.size < 15) return emptyList()
    val zone = ZoneId.systemDefault()
    val n = mine.size.toDouble()
    val typed = mine.filter { it.text.isNotBlank() }
    return buildList {
        if (mine.count { Instant.ofEpochMilli(it.ts).atZone(zone).hour < 5 } / n > .3) add("they are often still up in the middle of the night")
        val runs = ArrayList<Int>(); var run = 0
        for (m in chat) if (m.mine) run++ else { if (run > 0) runs += run; run = 0 }
        if (run > 0) runs += run
        if (runs.size > 3 && runs.average() >= 2.8) add("they split one thought into a row of tiny messages")
        val gaps = chat.zipWithNext().filter { (a, b) -> !a.mine && b.mine }.map { (a, b) -> b.ts - a.ts }.sorted()
        if (gaps.size > 5 && gaps[gaps.size / 2] > 3 * HOUR) add("they take hours to answer")
        if (typed.size > 10) {
            val t = typed.size.toDouble()
            typed.flatMap(::words).filter { it in SLANG_WORDS }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.let { (w, c) -> if (c / t > .22) add("they say \"$w\" all the time") }
            if (typed.count { it.text.trimEnd().endsWith("?") } / t > .4) add("nearly everything they send is a question")
            if (typed.count { "sorry" in words(it) || "sry" in words(it) } / t > .12) add("they apologise for nothing")
            if (typed.map { it.text.length }.sorted()[typed.size / 2] < 9) add("they answer in one or two words")
            if (typed.count { it.text.any(Char::isLetter) && it.text.length > 3 && it.text == it.text.uppercase() } / t > .15) add("they type in capitals when they get excited")
        }
    }
}

/** A word of yours that would rub off on [p] next, or null. It takes a lot of hearing. */
fun rubsOff(p: Person, log: List<Message>, has: Set<String>): String? {
    val mine = log.filter { it.mine && !it.deleted && it.text.isNotBlank() }
    if (mine.size < 25) return null
    val own = (p.role.voice + " " + p.role.ex.joinToString(" ") + " " + p.role.fp.laugh).lowercase()
    val used = mine.flatMap(::words).filter { it in SLANG_WORDS && it !in has && !Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(own) }.groupingBy { it }.eachCount()
    return used.filter { it.value >= 5 && it.value >= mine.size * .06 }.maxByOrNull { it.value * (.5 + hash(p.id + it.key)) }?.key
}

val WISHES = Regex("\\b(happy (birth|b) ?-?day|birthday|bday|b-day|hbd|geburtstag|cumple\\w*|anniversaire)\\b|🎂|🎉", RegexOption.IGNORE_CASE)

/** "nvm" and its cousins, each in the way one person would put it. */
fun dropped(p: Person): String = fingerprint(p, listOf("nvm", "nvm", "eh nvm", "forget it", "wait nvm", "nah nvm", "nothing", "its nothing").pick(), System.currentTimeMillis())
val DROPPED = Regex("^(eh |wait |nah )?(nvm|never ?mind|forget it|nothing|it'?s nothing)[.]?$", RegexOption.IGNORE_CASE)
val DROP_ASKED = Regex("^(what|wat|wut|wdym|huh|hm+|hu|\\?+|say it|tell me|what is it|nvm what|come on|cmon|no tell me|what were you.*)\\b.*|^\\?+$", RegexOption.IGNORE_CASE)
