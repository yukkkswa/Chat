package app.nookdm.chat

import app.nookdm.chat.data.*
import app.nookdm.chat.engine.World
import java.time.ZoneId

/** A small, made-up set of friends that every test starts from. */
object Demo {
    val now get() = System.currentTimeMillis()
    private val zone = ZoneId.systemDefault().id
    private val hour get() = java.time.LocalTime.now().hour.toDouble()

    fun person(id: String, persona: String, name: String, more: Person.() -> Person = { this }) = Person(
        id = id, persona = persona, name = name, username = "$id.exe", pronouns = "", bio = "**$name** here\nprobably online 🎧", hue = id.length, country = World.data.countries.first().name, tz = zone,
        // Awake at any hour, so the shots don't depend on when they are taken.
        bed = (hour + 11) % 24, wake = (hour + 11) % 24 + 8, workdays = emptyList(), created = now - 40 * DAY, greeted = true, asked = true, nextPingAt = now + 30 * DAY, xp = 100, moodTs = now, mood = 72.0, onlineUntil = now + 2 * HOUR,
    ).more()

    fun backup(theme: String = "discord", withKeys: Boolean = false): Backup {
        val a = person("maya", "gdplayer", "Maya") { copy(deco = "neon", banner = "aurora", plate = "holo", badges = listOf("gem", "game"), theme = "nebula", unread = 2, seenTs = now) }
        val b = person("theo", "bassist", "Theo") { copy(nick = "teo 🎸", deco = "stars", custom = "new strings", seenTs = now) }
        val c = person("rin", "ghoster", "Rin") { copy(muted = true) }
        val d = person("jonah", "linecook", "Jonah") { copy(blocked = false, banner = "forge") }
        val r = person("sasha", "chess", "Sasha") { copy(relation = Relation.INCOMING, requestAt = now - HOUR, knows = listOf("maya"), intro = "maya said you play chess") }
        val g = Group("gc", "no plans club", listOf("maya", "theo", "rin"), "maya", now - 9 * DAY, unread = 1, nextPingAt = now + 30 * DAY)
        var t = now - 26 * HOUR; var n = 0
        fun m(chat: String, who: String, text: String = "", gap: Long = 40_000, media: Media? = null, more: Message.() -> Message = { this }): Message { t += gap; n++; return Message("m$n", chat, who, text, t, media).more() }
        val list = buildList {
            add(m("maya", "maya", "ok so i beat it")); add(m("maya", "maya", "93% twice in a row before that")); add(m("maya", ME, "NO WAY 🔥🔥", 90_000)); add(m("maya", ME, "which level"))
            t = now - 35 * MINUTE
            add(m("maya", "maya", "the one i sent you like a month ago. you said it looked impossible and then you made fun of my click pattern for ten minutes")); val asked = m("maya", ME, "you deserved that") { copy(reactions = listOf(Reaction("💀", listOf("maya")))) }; add(asked)
            add(m("maya", "maya", "rude", 60_000) { copy(reply = Reply(asked.id, ME, asked.text), edited = true) }); add(m("maya", "maya", "", 20_000, Media(Media.VOICE, title = "okay but listen, listen, I was SO tired and it still happened", w = 14)))
            add(m("maya", ME, "😭😭", 60_000)); add(m("maya", ME, "send the video"))
            add(m("maya", "maya", "", 50_000, Media(Media.MUSIC, title = "Midnight City", by = "M83"))); add(m("maya", "maya", "ok watch this", 30_000, Media(Media.LINK, title = "93% fail then GG, live reaction", by = "maya clips", kind = "YouTube", w = 214))); add(m("maya", "maya", "cant send a pic rn, my phone is at 4%", 30_000) { copy(pinned = true) })
            t = now - 5 * HOUR
            add(m("theo", ME, "how was practice")); add(m("theo", "theo", "Long. Good though")); add(m("theo", ME, "🎸", 60_000) { copy(reactions = listOf(Reaction("❤️", listOf("theo")))) })
            t = now - 3 * DAY; add(m("rin", "rin", "lol")); t = now - 2 * HOUR; add(m("jonah", "jonah", "just got off. my feet are gone")); add(m("jonah", "jonah", "", 1000) { copy(deleted = true) })
            t = now - 12 * MINUTE; add(m("gc", SYS, "Maya added you to the group.")); add(m("gc", "theo", "who named it this")); add(m("gc", "maya", "me and im not sorry")); add(m("gc", "maya", "**proud** actually")); add(m("gc", ME, "it's perfect", 60_000)); add(m("gc", "rin", "k", 60_000))
        }
        return Backup(worlds = listOf(AccountData(
            people = listOf(a, b, c, d, r), groups = listOf(g), links = listOf(Link("maya", "theo"), Link("maya", "rin")), messages = list,
            memories = listOf(Memory(0, "maya", "facts", "They have an older sister.", now), Memory(0, "maya", "inside_jokes", "The click pattern thing.", now)), plans = listOf(Plan(0, "maya", "i have an exam tomorrow", now + 20 * HOUR)),
            lore = listOf(Lore(0, now, "maya", "theo", "Maya and Theo argued about pineapple.")), owned = listOf("deco:arc", "banner:aurora", "plate:magma"),
            prefs = Prefs(me = Profile("Sam", "samwise", "they/them", "hi 👋 I like *quiet* games", "eating toast", deco = "arc", banner = "aurora", plate = "magma", badges = listOf("bolt", "coffee"), created = now - 90 * DAY), settings = Settings(theme = theme, pings = false), lastRoll = java.time.LocalDate.now().toString(), lastLore = now),
        )), keys = if (withKeys) ApiKeys(gemini = "test-gemini", klipy = "test-klipy") else null)
    }
}
