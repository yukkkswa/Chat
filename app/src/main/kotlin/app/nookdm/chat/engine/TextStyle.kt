package app.nookdm.chat.engine

import app.nookdm.chat.data.Choice
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Poll
import app.nookdm.chat.net.withoutThoughts
import kotlin.random.Random

private val IC = RegexOption.IGNORE_CASE

/** Words that mean somebody may need help. These switch off every joke, delay and bit of laziness. */
val HEAVY = Regex("\\b(suicid\\w*|kill(ing)? my ?self|end (it all|my life)|want(ed)? to die|wanna die|don'?t want to (live|be here)|hurt(ing)? my ?self|self.?harm\\w*|cutting my ?self|overdos\\w*|not safe|being abused|he hit me|she hit me|they hit me|emergency)\\b", IC)
val SERIOUS = Regex("\\b(died|passed away|funeral|hospital|cancer|panic attack|crying|broke up|breakup|depress\\w*|scared|lost my job|got fired|miscarr\\w*)\\b", IC)
/** Never passed on from one friend to another. */
val PRIVATE = Regex("\\b(secret|don'?t tell|private|between us|health|ill|sick|therap\\w*|medic\\w*|diagnos\\w*|depress\\w*|anxi\\w*|pregnan\\w*|gay|lesbian|bi|trans|relig\\w*|debt|money|salary|broke|abus\\w*|address|password|died|death)\\b", IC)
/** "ok", "lol", "yeah true": a chat that is allowed to be over. */
val CLOSER = Regex("^(o?k(ay)?|kk?|lol|lmao|haha+|ye(ah|a|p|s)?( true| fr)?|true|fr|bet|al?r(ight)?( bet)?|nice|cool|same|mhm|fair( enough)?|word|gn|good ?night|cya|bye|ttyl|👍|😂|💀|😭)[\\s.!]*$", IC)
private val PIC_ASK = Regex("\\b(send|show|post|take|drop|got|see|have)\\b[^.!?]{0,24}\\b(a |ur |your |the |some )?(pics?|photos?|pictures?|selfies?|snap|video)\\b|\\bpic(s|ture)? ?\\?|\\b(pics?|picture|photo) (of|or it)\\b|\\bwhat (do|does) (you|u|it|he|she|they) look like\\b|\\bshow me\\b", IC)
fun asksForPicture(t: String) = PIC_ASK.containsMatchIn(t)

// ---------- a song somebody shared ----------
enum class SongTake { LOVES, HATES, KNOWS }
private val SONG_HATE = Regex("\\b(hate|trash|garbage|mid|awful|ass|terrible|worst|sucks?|boring|overrated|annoying|don'?t (really )?like|not (really )?(my|for me|a fan|into|good|great)|can'?t stand|skip(ped)?|bad)\\b|👎|🤮", IC)
private val SONG_LOVE = Regex("\\b(love|obsessed|banger|fire|favou?rite|goated|so good|great|amazing|slaps?|on repeat|best|good (song|taste|one)|like (it|this|that))\\b|🔥|❤️|😍", IC)
private val SONG_KNOW = Regex("\\b(know (this|that|it|them|the)|heard (this|that|it|of|them)|listen to (this|that|it|them)|used to|i know|seen them live)\\b", IC)
private val SONG_NEW = Regex("\\b(never heard|don'?t know|who (is|are)|whats? (this|that))\\b", IC)
fun songTake(t: String): SongTake? = when {
    SONG_NEW.containsMatchIn(t) -> null
    SONG_HATE.containsMatchIn(t) && !Regex("\\b(don'?t|not) (hate|bad)|not (bad|terrible|awful)\\b", IC).containsMatchIn(t) -> SongTake.HATES
    SONG_LOVE.containsMatchIn(t) -> SongTake.LOVES
    SONG_KNOW.containsMatchIn(t) -> SongTake.KNOWS
    else -> null
}

// ---------- the way one person types, forever ----------
val DEVICE = mapOf("pc" to "a PC", "phone" to "a phone")
val CAPS = mapOf("lower" to "all lowercase", "auto" to "phone auto-capitals", "mixed" to "capitals only sometimes")
fun typingNote(p: Person): String = p.role.fp.run {
    "${CAPS[caps]}, ${if (apos) "uses apostrophes" else "skips apostrophes (dont, im)"}${if (u) ", writes u and ur" else ""}${if (dbl) ", double space after a sentence" else ""}${if (dot) ", a full stop only when annoyed" else ""}. Laughs as \"$laugh\"."
}

fun fingerprint(p: Person, raw: String, now: Long): String {
    val f = p.role.fp
    val links = ArrayList<String>()
    var t = Regex("https?://\\S+").replace(raw) { links += it.value; "\u0003${links.size - 1}\u0004" }
    if (!f.apos) t = t.replace(Regex("(\\p{L})['’](?=\\p{L})"), "$1")
    if (f.u) t = t.replace(Regex("\\byou'?re\\b", IC), "ur").replace(Regex("\\byour\\b", IC), "ur").replace(Regex("\\byou\\b", IC), "u")
    val lower = f.caps == "lower" || f.caps == "mixed" && hash(p.id + t) < .5
    // A word in capitals is shouting on purpose, so it stays.
    t = if (lower) Regex("\\p{L}+").replace(t) { m -> m.value.let { w -> if (w.length > 2 && w == w.uppercase() && w != w.lowercase()) w else w.lowercase() } }
    else Regex("(^|[.!?]\\s+)(\\p{Ll})").replace(t) { it.groupValues[1] + it.groupValues[2].uppercase() }.replace(Regex("\\bi\\b(?!['’.]?\\w)"), "I").replace(Regex("\\bi(?=['’](m|ll|ve|d)\\b)"), "I")
    if (f.dbl) t = t.replace(Regex("([.!?]) (?=\\S)"), "$1  ")
    if (f.dot && t.length < 60 && Life.mood(p, now) < 40 && t.lastOrNull()?.isLetterOrDigit() == true) t += "."
    return Regex("\u0003(\\d+)\u0004").replace(t) { links[it.groupValues[1].toInt()] }
}

// ---------- lines that give a chatbot away ----------
private val TELLS = listOf(
    Regex("^(that sounds (like )?(so |really |pretty |super )?(fun|great|amazing|awesome|nice|tough|hard|frustrating|exciting|rough|lovely|interesting|cool)|i (totally |completely |really )?(understand|get) (how|that|what)|great question|good question|absolutely|of course|certainly|no worries at all|i'?m here (for you|if you)|i appreciate|thanks for (sharing|telling))\\b[^.!?]*[.!?]*\\s*", IC),
    Regex("\\s*(let me know (if|how|what)|feel free to|i'?m always here|happy to (help|chat|listen))\\b[^.!?]*[.!?]*$", IC),
)
private val ASKBACK = Regex("^(and )?(hbu|wbu|how about (you|u)|what about (you|u)|how'?s your day( going| been)?|what are you up to|whats up with you|you)\\s*\\??$", IC)

fun humanize(p: Person, bubbles: List<String>, before: Message?, now: Long, heavy: Boolean = false): List<String> {
    // Someone in trouble gets every word, "I'm here for you" included.
    if (heavy) return bubbles.map { fingerprint(p, it, now) }
    val asked = before?.text?.trimEnd()?.endsWith("?") == true
    var l = bubbles.map { b -> TELLS.fold(b) { t, r -> r.replace(t, "").trim().let { if (it.length > 1) it else t } } }
    // Two questions in a row is an interview. Drop the reflexive one if something else was said.
    if (l.size > 1 && (ASKBACK.matches(l.last()) || asked && l.last().trimEnd().endsWith("?")) && chance(.7)) l = l.dropLast(1)
    return l.filter { it.isNotEmpty() }.map { fingerprint(p, it, now) }
}

/** A believable slip in one word, with the fix: the wrong text and the right word. */
fun slip(t: String): Pair<String, String>? {
    if ("http" in t || "www" in t) return null
    val w = Regex("[A-Za-z][a-z]{3,}").findAll(t).toList().ifEmpty { return null }.pick()
    val s = w.value
    val i = 1 + Random.nextInt(s.length - 2)
    val bad = if (s[i] != s[i + 1] && chance(.65)) s.substring(0, i) + s[i + 1] + s[i] + s.substring(i + 2) else s.removeRange(i, i + 1)
    return if (bad == s) null else t.replaceRange(w.range, bad) to s
}

// ---------- reading what Gemini wrote ----------
data class Parsed(val react: String = "", val bubbles: List<String> = emptyList(), val vibe: Int = 0, val gn: Boolean = false, val voice: String = "", val unsend: String = "", /** The number of the answer they pick in a poll, from 1. */ val vote: Int = 0, val poll: Media? = null, val effect: String = "", /** What a photo they send shows. */ val photo: String = "", /** What they say in a video message, and what it shows. */ val video: Pair<String, String>? = null) {
    val empty get() = react.isEmpty() && bubbles.isEmpty() && voice.isEmpty() && unsend.isEmpty() && vote == 0 && poll == null && photo.isEmpty() && video == null
}

fun cleanBubble(p: Person, raw: String): String {
    val nm = listOf(p.name, p.username).joinToString("|") { Regex.escape(it) }
    var b = raw.trim().replace(Regex("^(?:$nm)\\s*:\\s*", IC), "").replace(Regex("^[-*•]\\s+"), "")
        .replace(Regex("^\\((?:app information|you deleted|shared the song|shared a|sent a|made a poll|voted|replying to|reacted|chat opened|continue the|gifted|voice note|threw|round video)[^)]*\\)\\s*", IC), "")
    b = b.replace(Regex("\\s*[—―]\\s*"), ", ").replace(Regex("\\s+–\\s+"), ", ").replace(Regex("\\*\\*(.+?)\\*\\*"), "$1").replace(Regex("^#+\\s+"), "")
    if (Regex("^[\"“][^\"“”]*[\"”]$").matches(b)) b = b.substring(1, b.length - 1)
    if (b.length < 160 && Regex("[^.]\\.$").containsMatchIn(b)) b = b.dropLast(1)
    return b.trimStart(',', ' ', '\n').trimEnd().take(1500)
}

fun parseReply(p: Person, raw: String, before: Message?, now: Long, heavy: Boolean = false): Parsed {
    var react = ""; var vibe = 0; var gn = false; var voice = ""; var unsend = ""; var vote = 0; var poll: Media? = null; var effect = ""; var photo = ""; var video: Pair<String, String>? = null
    var t = Regex("\\[\\s*REACT\\s*:?\\s*([^\\]]*)\\]", IC).replace(withoutThoughts(raw)) { m -> if (react.isEmpty()) react = Emoji.first(m.groupValues[1]); " " }
    t = Regex("\\[\\s*VIBE\\s*:?\\s*([+-]?\\d)?[^\\]]*\\]", IC).replace(t) { m -> vibe = (m.groupValues[1].toIntOrNull() ?: 0).coerceIn(-2, 2); " " }
    t = Regex("\\[\\s*VOTE\\s*:?\\s*(\\d+)?[^\\]]*\\]", IC).replace(t) { m -> if (vote == 0) vote = m.groupValues[1].toIntOrNull() ?: 0; " " }
    t = Regex("\\[\\s*POLL\\s*:?\\s*([^\\]]*)\\]", IC).replace(t) { m -> val l = m.groupValues[1].split('|'); if (poll == null) poll = pollOf(p, l.first(), l.drop(1), now); " ||| " }
    t = Regex("\\[\\s*EFFECT\\s*:?\\s*([^\\]]*)\\]", IC).replace(t) { m -> if (effect.isEmpty()) effect = effectOf(m.groupValues[1]); " " }
    t = Regex("\\[\\s*PHOTO\\s*:?\\s*([^\\]]*)\\]", IC).replace(t) { m -> if (photo.isEmpty()) photo = m.groupValues[1].trim().take(60); " ||| " }
    t = Regex("\\[\\s*VIDEO\\s*:?\\s*([^\\]|]*)\\|?([^\\]]*)\\]", IC).replace(t) { m -> val said = cleanBubble(p, m.groupValues[1]); if (video == null && said.isNotEmpty()) video = said to m.groupValues[2].trim().take(60); " ||| " }
    t = Regex("\\[\\s*GN\\s*\\]", IC).replace(t) { gn = true; " " }
    t = Regex("\\[\\s*UNSEND\\s*:?\\s*([^\\]]*)\\]", IC).replace(t) { m -> if (unsend.isEmpty()) unsend = cleanBubble(p, m.groupValues[1]); " ||| " }
    t = Regex("\\[\\s*VOICE\\s*:?\\s*([^\\]]*)\\]", IC).replace(t) { m -> if (voice.isEmpty()) voice = cleanBubble(p, m.groupValues[1]); " ||| " }
    var bubbles = t.split(Regex("\\s*\\|{3,}\\s*|\\n+")).map { cleanBubble(p, it) }.filter { it.isNotEmpty() }
    if (bubbles.size > 5) bubbles = bubbles.take(4) + bubbles.drop(4).joinToString(" ")
    return Parsed(react, humanize(p, bubbles, before, now, heavy), vibe, gn, voice, if (unsend.isEmpty()) "" else fingerprint(p, unsend, now), vote, poll, effect, photo, video)
}

/** A poll in somebody's own way of typing, or null when there is nothing to choose between. */
fun pollOf(p: Person, question: String, options: List<String>, now: Long): Media? {
    fun own(t: String, n: Int) = cleanBubble(p, t).let { if (it.isEmpty()) "" else fingerprint(p, it, now) }.take(n)
    val q = own(question, 160); val l = options.map { own(it, 60) }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(6)
    return if (q.isEmpty() || l.size < 2) null else Media(Media.POLL, title = q, poll = Poll(l.map { Choice(it) }))
}

// ---------- plans you mention ----------
private val PLAN_WHAT = Regex("\\b(exam|test|quiz|interview|presentation|appointment|dentist|doctor|date|gym|shift|flight|trip|party|match|game|tournament|practice|rehearsal|concert|wedding|meeting|deadline|essay|driving test|recital|audition|haircut|first day|moving)\\b", IC)
private val PLAN_WHEN = Regex("\\b(tomorrow|tmrw?|tmw|tonight|later|this (evening|afternoon|weekend)|after (work|school)|next week|(on |this |next )?(monday|tuesday|wednesday|thursday|friday|saturday|sunday))\\b", IC)
private val PLAN_NOT = Regex("\\b(yesterday|last (week|night)|used to|cancel+ed|no )\\b", IC)
private val WEEK = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

/** What you said you would do, and the moment a friend would ask about it. */
fun planFrom(text: String, now: Long): Pair<String, Long>? {
    if (text.length > 400 || text.trimEnd().endsWith("?") || PLAN_NOT.containsMatchIn(text) || !PLAN_WHAT.containsMatchIn(text)) return null
    val w = PLAN_WHEN.find(text)?.value?.lowercase() ?: return null
    val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val dow = today.dayOfWeek.value - 1
    val named = WEEK.indexOfFirst { it in w }
    val days = when {
        named >= 0 -> Math.floorMod(named - dow, 7).let { if (it == 0) 7 else it }
        w.startsWith("tom") || w.startsWith("tm") -> 1
        "next week" in w -> 7
        "weekend" in w -> Math.floorMod(6 - dow, 7).let { if (it == 0) 7 else it }
        else -> 0
    }
    val at = if (days > 0) dayAt(today, days, between(17.0, 21.0)) else dayAt(today, 1, between(11.0, 15.0))
    return text.replace(Regex("\\s+"), " ").take(120) to at
}
fun dayAt(day: java.time.LocalDate, plus: Int, hour: Double): Long = day.plusDays(plus.toLong()).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() + (hour * 3_600_000).toLong()
