package app.nookdm.chat.data

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

const val ME = "me"
const val SYS = "sys"
const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE
const val DAY = 24 * HOUR

val VAULT = listOf("facts", "likes_dislikes", "inside_jokes", "life_events", "user_mentions")
/** What a friend has said about their own life, so they stay consistent. */
const val SELF = "self"
val TIERS = listOf("Stranger", "Acquaintance", "Friend", "Close Friend")
val TIER_XP = listOf(0, 25, 90, 220)

object Relation {
    const val FRIEND = "friend"
    const val INCOMING = "incoming"
    const val OUTGOING = "outgoing"
}

/** The store items somebody is wearing. */
interface Wearer {
    val name: String
    val username: String
    val avatar: String
    val hue: Int
    val deco: String
    val banner: String
    val bannerUrl: String
    val plate: String
    val theme: String
    val fx: String
    val badges: List<String>
    val bio: String
    val pronouns: String
    val custom: String
}

/** Anything that has a row in the chat list. */
sealed interface Chat {
    val id: String
    val title: String
    val muted: Boolean
    val unread: Int
    val awaiting: Boolean
    val holdUntil: Long
    val seenTs: Long
    val nextPingAt: Long
    val pings: Int
    val since: Long
}

@Immutable
@Serializable
@Entity(tableName = "people")
data class Person(
    @PrimaryKey override val id: String,
    val persona: String,
    val relation: String = Relation.FRIEND,
    override val name: String,
    override val username: String,
    override val pronouns: String = "",
    override val bio: String = "",
    override val custom: String = "",
    override val avatar: String = "",
    val credit: String = "",
    override val hue: Int = 0,
    override val deco: String = "",
    override val banner: String = "",
    override val bannerUrl: String = "",
    override val plate: String = "",
    override val theme: String = "",
    override val fx: String = "",
    override val badges: List<String> = emptyList(),
    // Where and how they live
    val country: String,
    val tz: String,
    val bed: Double,
    val wake: Double,
    val cond: String = "",
    val memory: String = "normal",
    val attach: String = "normal",
    val typo: Double = .06,
    val workdays: List<Int> = listOf(1, 2, 3, 4, 5),
    val gym: Int = -1,
    val created: Long,
    override val since: Long = created,
    // How things stand between you
    val nick: String = "",
    override val muted: Boolean = false,
    val blocked: Boolean = false,
    val xp: Int = 0,
    val xpDay: String = "",
    val xpToday: Int = 0,
    override val unread: Int = 0,
    override val pings: Int = 0,
    override val nextPingAt: Long = 0,
    override val awaiting: Boolean = false,
    override val seenTs: Long = 0,
    override val holdUntil: Long = 0,
    val readHold: Boolean = false,
    val greeted: Boolean = false,
    val asked: Boolean = false,
    val intro: String = "",
    val sinceMem: Int = 0,
    val memAt: Int = 8,
    // What is going on with them
    val mood: Double = 60.0,
    val moodTs: Long = 0,
    val onlineUntil: Long = 0,
    val afkUntil: Long = 0,
    val afkWhy: String = "",
    val gnUntil: Long = 0,
    val wokenUntil: Long = 0,
    val back: String = "",
    val eventId: String = "",
    val eventUntil: Long = 0,
    val offWhy: String = "",
    val offUntil: Long = 0,
    val lookAt: Long = 0,
    val customAt: Long = 0,
    val wantsPic: Boolean = true,
    // Friend requests
    val requestAt: Long = 0,
    val requestDue: Long = 0,
    val verdict: String = "",
    val requestSeen: Boolean = false,
    /** People this stranger says they know. Becomes real links once you are friends. */
    val knows: List<String> = emptyList(),
) : Chat, Wearer {
    val shown: String get() = nick.ifBlank { name }
    override val title: String get() = shown
}

@Immutable
@Serializable
@Entity(tableName = "groups")
data class Group(
    @PrimaryKey override val id: String,
    val name: String,
    val members: List<String>,
    val by: String = "",
    val created: Long,
    override val muted: Boolean = false,
    override val unread: Int = 0,
    override val pings: Int = 0,
    override val nextPingAt: Long = 0,
    override val awaiting: Boolean = false,
    override val seenTs: Long = 0,
    override val holdUntil: Long = 0,
) : Chat {
    override val title: String get() = name
    override val since: Long get() = created
}

@Immutable
@Serializable
data class Media(
    val type: String,
    val url: String = "",
    val title: String = "",
    val by: String = "",
    val kind: String = "",
    val w: Int = 0,
    val h: Int = 0,
) {
    companion object {
        const val GIF = "gif"
        const val STICKER = "sticker"
        const val IMAGE = "image"
        const val VOICE = "voice"
        const val GIFT = "gift"
        const val MUSIC = "music"
        val PICTURES = setOf(GIF, STICKER, IMAGE)
    }
}

@Immutable
@Serializable
data class Reply(val id: String, val sender: String, val text: String)

@Immutable
@Serializable
data class Reaction(val emoji: String, val by: List<String>)

@Immutable
@Serializable
@Entity(tableName = "messages", indices = [Index("chatId", "ts")])
data class Message(
    @PrimaryKey val id: String,
    val chatId: String,
    /** [ME], [SYS] or the id of a person. */
    val sender: String,
    val text: String = "",
    val ts: Long,
    val media: Media? = null,
    val reply: Reply? = null,
    val reactions: List<Reaction> = emptyList(),
    val edited: Boolean = false,
    val pinned: Boolean = false,
    val deleted: Boolean = false,
) {
    val mine: Boolean get() = sender == ME
    val isPicture: Boolean get() = media != null && media.type in Media.PICTURES
}

/** One line in the hidden memory vault. [kind] is a name from [VAULT], or [SELF]. */
@Immutable
@Serializable
@Entity(tableName = "memories", indices = [Index("personId")])
data class Memory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: String,
    val kind: String,
    val text: String,
    val ts: Long,
)

/** Something you said you would do. They ask about it after [at]. */
@Immutable
@Serializable
@Entity(tableName = "plans", indices = [Index("personId")])
data class Plan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: String,
    val text: String,
    val at: Long,
)

/** The background event feed. With [tell] set, [a] told [b] something about you. */
@Immutable
@Serializable
@Entity(tableName = "lore")
data class Lore(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val a: String,
    val b: String,
    val text: String,
    val tell: Boolean = false,
)

/** Two friends who know each other. [a] always sorts before [b]. */
@Serializable
@Entity(tableName = "links", primaryKeys = ["a", "b"])
data class Link(val a: String, val b: String)

/** A store item you own, for example `deco:arc`. */
@Serializable
@Entity(tableName = "owned")
data class Owned(@PrimaryKey val item: String, val at: Long)

@Immutable
@Serializable
data class Profile(
    override val name: String = "you",
    override val username: String = "you",
    override val pronouns: String = "",
    override val bio: String = "",
    override val custom: String = "",
    override val avatar: String = "",
    override val hue: Int = 0,
    override val deco: String = "",
    override val banner: String = "",
    override val bannerUrl: String = "",
    override val plate: String = "",
    override val theme: String = "",
    override val fx: String = "",
    override val badges: List<String> = emptyList(),
    val status: String = "online",
    val statusSince: Long = 0,
    val created: Long = 0,
) : Wearer

@Immutable
@Serializable
data class Settings(
    val model: String = "gemini-flash-latest",
    val customModel: String = "",
    val fallback: Boolean = true,
    val theme: String = "discord",
    val wallpaper: Boolean = true,
    val motion: Boolean = true,
    val compact: Boolean = false,
    val scale: Int = 100,
    val sounds: Boolean = true,
    val vibration: Boolean = true,
    val notifications: Boolean = true,
    val dndQuiet: Boolean = true,
    val dndPings: Boolean = false,
    val pings: Boolean = true,
    val pingMin: Int = 20,
    val pingMax: Int = 360,
    val typing: Boolean = true,
    val showSearch: Boolean = true,
    val showPins: Boolean = true,
    val autosave: Boolean = true,
    val backupKeys: Boolean = true,
    val exportKeys: Boolean = false,
)

/** Everything small that isn't a table: you, your settings and the app's own bookkeeping. */
@Immutable
@Serializable
data class Prefs(
    val me: Profile = Profile(),
    val settings: Settings = Settings(),
    val installId: String = "",
    val lastRoll: String = "",
    val lastLore: Long = 0,
    val recentEmoji: List<String> = emptyList(),
    val models: List<String> = emptyList(),
    val lastSeenVersion: String = "",
    val restoreChecked: Boolean = false,
    val backupUri: String = "",
    val backupAt: Long = 0,
    val backupDay: String = "",
    val backupError: String = "",
)

@Immutable
@Serializable
data class ApiKeys(val gemini: String = "", val klipy: String = "", val pexels: String = "", val unsplash: String = "") {
    override fun toString() = "ApiKeys(hidden)"
}
