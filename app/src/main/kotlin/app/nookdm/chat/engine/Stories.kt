package app.nookdm.chat.engine

import app.nookdm.chat.data.HOUR
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.MINUTE
import app.nookdm.chat.data.Person
import app.nookdm.chat.data.Reaction
import app.nookdm.chat.data.Repo
import app.nookdm.chat.data.Story
import app.nookdm.chat.data.newId
import app.nookdm.chat.net.Gemini
import app.nookdm.chat.net.Photos
import app.nookdm.chat.net.at
import app.nookdm.chat.net.str
import kotlin.random.Random
import kotlinx.coroutines.CancellationException

/** Discord has no stories, so with that look there are none. */
val STORY_THEMES = setOf("signal", "telegram")

/** Discord has polls in every chat. Signal and Telegram only have them in groups. */
fun pollsIn(theme: String, group: Boolean) = group || theme == "discord"

/** What a story shows, in a few words, for a prompt. */
fun tell(s: Story): String = when (s.kind) {
    Story.PHOTO -> "a photo" + (if (s.by.isEmpty()) "" else " of ${s.by}") + if (s.text.isEmpty()) "" else " with the words \"${s.text}\""
    Story.SONG -> "the song \"${s.text}\" by ${s.by}"
    else -> "just the words \"${s.text}\""
}

/** What a quote of a story says. */
fun storyLine(s: Story): String = when (s.kind) { Story.PHOTO -> s.text.ifEmpty { "Photo" }; Story.SONG -> "${s.text}, ${s.by}"; else -> s.text }.replace('\n', ' ').take(160)

private val PLAIN = listOf("cant sleep", "this day needs to end", "why is it so loud here", "ok that was actually good", "food > everything", "not today", "long day", "i need a holiday", "who else is up", "finally home", "no thoughts", "well. that happened", "coffee number 3", "new week same me", "its so quiet rn", "do not ask")

/** Stories: friends post them, and look at yours, on their own time. */
class Stories(private val repo: Repo, private val gemini: Gemini, private val photos: Photos, private val engine: ChatEngine) {
    val on: Boolean get() = repo.settings.theme in STORY_THEMES
    private fun now() = System.currentTimeMillis()

    /** [wait] keeps going until an answer is written, for when Android gives the app only a moment. */
    suspend fun sweep(wait: Boolean = false) {
        val now = now()
        repo.dropStories(now - Story.LIFE)
        if (!on) return
        post(now)
        look(now, wait)
    }

    // ---------- theirs ----------
    /** The chance that somebody posts on a given day. A quarter of all people never do. */
    fun habit(p: Person): Double = hash(p.id + "stories").let { if (it < .25) .0 else .1 + (it - .25) * .6 }

    /**
     * When somebody posts today and yesterday, or null. It comes from the date alone, so it needs no storage and
     * nothing is missed or posted twice when the app was closed.
     */
    private fun plan(p: Person, now: Long): List<Pair<String, Long>> = (0L..1L).mapNotNull { back ->
        val day = p.local(now).toLocalDate().minusDays(back)
        if (hash("${p.id}story$day") >= habit(p)) return@mapNotNull null
        val at = day.atStartOfDay(p.zoneAt(now)).toInstant().toEpochMilli() + ((9 + hash("${p.id}storyat$day") * 14.5) * HOUR).toLong()
        if (at > now || now - at > 16 * HOUR || at < p.since || Life.sleep(p, at) == Sleep.ASLEEP) null else "st${p.id}${day.toEpochDay()}" to at
    }

    private suspend fun post(now: Long) {
        val have = repo.liveStories(now).mapTo(HashSet()) { it.id }
        val (p, id, at) = repo.friends.filter { !it.blocked }.flatMap { p -> plan(p, now).filter { it.first !in have }.map { Triple(p, it.first, it.second) } }.minByOrNull { it.third } ?: return
        write(p, id, at)
    }

    private suspend fun write(p: Person, id: String, at: Long): Story {
        val track = Life.presence(p, at).rich?.track
        var s = Story(id, p.id, text = PLAIN.pick(), hue = Random.nextInt(6), ts = at)
        if (track != null && chance(.35)) s = s.copy(kind = Story.SONG, text = track.title, by = track.by)
        else if (repo.keys.value.gemini.isNotBlank()) try {
            val o = gemini.askJson(engine.prompts.story(p, at, photos.ready), 512, Gemini.LITE)
            val text = o.at("text").str().trim().let { if (it.isEmpty()) "" else fingerprint(p, cleanBubble(p, it), at).take(140) }
            val shows = o.at("photo").str().trim().take(60)
            val pic = if (shows.isNotEmpty() && photos.ready) photos.search(shows, 1, 720, 1280).take(12).randomOrNull() else null
            if (pic != null) { photos.used(pic); s = s.copy(kind = Story.PHOTO, text = text, url = pic.url, credit = pic.credit, by = shows) }
            else if (text.isNotEmpty()) s = s.copy(text = text)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { /* a plain line is fine */ }
        repo.addStory(s)
        return s
    }

    /** Developer Mode: this friend posts now. */
    suspend fun force(id: String): Boolean { val p = repo.friend(id) ?: return false; if (!on) return false; write(p, newId(), now()); return true }

    // ---------- yours ----------
    suspend fun postMine(text: String, url: String, hue: Int) { if (text.isNotBlank() || url.isNotEmpty()) repo.addStory(Story(newId(), ME, if (url.isEmpty()) Story.TEXT else Story.PHOTO, text.trim().take(300), url, hue = hue, ts = now(), seen = true)) }

    /** Friends come across your story over the next hours. Most only look. */
    private suspend fun look(now: Long, wait: Boolean) {
        val mine = repo.liveStories(now).filter { it.mine }
        if (mine.isEmpty()) return
        for (s in mine) for (p in repo.friends) {
            if (p.blocked || p.id in s.views || hash(s.id + p.id) > listOf(.45, .7, .85, .95)[p.tier]) continue
            val h = hash(s.id + p.id + "when")
            val at = s.ts + ((MINUTE + h * h * 9 * HOUR) * Dev.pace / Dev.boost).toLong()
            if (now < at || Life.sleep(p, now) == Sleep.ASLEEP) continue
            repo.editStory(s.id) { it.copy(views = (it.views + p.id).distinct()) }
            if (chance(.12 + p.tier * .06)) engine.likeStory(p.id, s, listOf("❤️", "❤️", "😂", "🔥", "😭", "💀").pick())
            else if (p.tier > 0 && chance(.04 + p.tier * .07)) engine.answerStory(p.id, s).also { if (wait) it.join() }
        }
    }
}

/** Adds [who] to an emoji on a story, or takes them off when it is the same one again. */
fun Story.like(who: String, emoji: String): Story {
    val had = likes.any { it.emoji == emoji && who in it.by }
    val rest = likes.mapNotNull { r -> r.copy(by = r.by - who).takeIf { it.by.isNotEmpty() } }
    if (had) return copy(likes = rest)
    return copy(likes = if (rest.any { it.emoji == emoji }) rest.map { if (it.emoji == emoji) it.copy(by = it.by + who) else it } else rest + Reaction(emoji, listOf(who)))
}
