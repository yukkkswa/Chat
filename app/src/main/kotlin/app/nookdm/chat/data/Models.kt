package app.nookdm.chat.data

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

const val ME = "me"
/** The account of everything that was made before there were accounts, until somebody claims it. */
const val GUEST = ""
const val SYS = "sys"
const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE
const val DAY = 24 * HOUR

val VAULT = listOf("facts", "likes_dislikes", "inside_jokes", "life_events", "user_mentions", "birthday")
/** What a friend has said about their own life, so they stay consistent. */
const val SELF = "self"
/** Words of yours that rubbed off on a friend. */
const val SLANG = "slang"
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
    /** How long new messages last in Signal, in milliseconds. 0 keeps them. */
    val timer: Long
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
    /** When they last changed their picture and their bio. */
    @ColumnInfo(defaultValue = "0") val picAt: Long = 0,
    @ColumnInfo(defaultValue = "0") val bioAt: Long = 0,
    val wantsPic: Boolean = true,
    // Friend requests
    val requestAt: Long = 0,
    val requestDue: Long = 0,
    val verdict: String = "",
    val requestSeen: Boolean = false,
    /** People this stranger says they know. Becomes real links once you are friends. */
    val knows: List<String> = emptyList(),
    @ColumnInfo(defaultValue = "0") override val timer: Long = 0,
    /** The account this belongs to. A backup groups by account instead of repeating it. */
    @ColumnInfo(defaultValue = "") @Transient val accountId: String = GUEST,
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
    @ColumnInfo(defaultValue = "0") override val timer: Long = 0,
    @ColumnInfo(defaultValue = "") @Transient val accountId: String = GUEST,
) : Chat {
    override val title: String get() = name
    override val since: Long get() = created
}

/** One answer in a poll, and who picked it. */
@Immutable
@Serializable
data class Choice(val text: String, val by: List<String> = emptyList())

/** What makes a [Media.POLL]. The question is the title of the media. */
@Immutable
@Serializable
data class Poll(val options: List<Choice>, val many: Boolean = false) {
    val voters: Set<String> get() = options.flatMapTo(LinkedHashSet()) { it.by }

    /** [who] picks option [i], or takes the vote back. */
    fun toggle(who: String, i: Int) = copy(options = options.mapIndexed { k, o -> if (k == i) o.copy(by = if (who in o.by) o.by - who else o.by + who) else if (many) o else o.copy(by = o.by - who) })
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
    val poll: Poll? = null,
    /** A still from a video. */
    val thumb: String = "",
    val credit: String = "",
    /** [SEALED] for a photo that can be looked at once, [OPENED] when that has happened and the photo is gone. */
    val once: Int = 0,
) {
    companion object {
        const val SEALED = 1
        const val OPENED = 2
        const val GIF = "gif"
        const val STICKER = "sticker"
        const val IMAGE = "image"
        const val VOICE = "voice"
        const val GIFT = "gift"
        const val MUSIC = "music"
        /** A share card. [kind] is the service, [title] and [by] are made up, and there is no address behind it. */
        const val LINK = "link"
        const val POLL = "poll"
        /** One of Telegram's games. [title] is the emoji and [w] what came out. */
        const val DICE = "dice"
        /** A small gift that stays in the chat. [title] is which one, [by] the words with it. */
        const val PRESENT = "present"
        /** A round video message. [title] is what they say, [url] the clip they say it over, [w] its length in seconds. */
        const val ROUND = "round"
        /** A call. Whoever sent it called. [kind] says how it went, [w] how many seconds it lasted, and [by] is the hidden line about what was said. */
        const val CALL = "call"
        const val TALKED = "talked"
        const val MISSED = "missed"
        const val DECLINED = "declined"
        val PICTURES = setOf(GIF, STICKER, IMAGE)
    }
}

@Immutable
@Serializable
data class Reply(val id: String, val sender: String, val text: String)

@Immutable
@Serializable
data class Reaction(val emoji: String, val by: List<String>, /** Whoever of them made it a super reaction. */ val burst: List<String> = emptyList())

@Immutable
@Serializable
@Entity(tableName = "messages", indices = [Index("chatId", "ts"), Index("accountId")])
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
    /** When it reaches the other phone. Until then it is only sent. */
    @ColumnInfo(defaultValue = "0") val arrives: Long = 0,
    /** What an edited message said first. */
    @ColumnInfo(defaultValue = "") val was: String = "",
    /** The emoji that flies across the screen with it. */
    @ColumnInfo(defaultValue = "") val effect: String = "",
    /** How long it lasts once it was sent or read, and when that is over. 0 is never. */
    @ColumnInfo(defaultValue = "0") val lasts: Long = 0,
    @ColumnInfo(defaultValue = "0") val goneAt: Long = 0,
    @ColumnInfo(defaultValue = "") @Transient val accountId: String = GUEST,
) {
    val mine: Boolean get() = sender == ME
    val isPicture: Boolean get() = media != null && media.type in Media.PICTURES && media.once == 0
}

/** Something shown for a day in the themes whose app has stories. [author] is [ME] or a friend. */
@Immutable
@Serializable
@Entity(tableName = "stories", indices = [Index("author"), Index("accountId")])
data class Story(
    @PrimaryKey val id: String,
    val author: String,
    val kind: String = TEXT,
    /** The words on it, or the caption, or the name of the song. */
    val text: String = "",
    val url: String = "",
    /** Who sings the song, or what a friend's photo shows. */
    val by: String = "",
    val credit: String = "",
    val hue: Int = 0,
    val ts: Long,
    /** Whether you have seen it. */
    val seen: Boolean = false,
    /** The friends who have seen yours. */
    val views: List<String> = emptyList(),
    val likes: List<Reaction> = emptyList(),
    @ColumnInfo(defaultValue = "") @Transient val accountId: String = GUEST,
) {
    val mine: Boolean get() = author == ME
    companion object {
        const val TEXT = "text"
        const val PHOTO = "photo"
        const val SONG = "song"
        const val LIFE = DAY
        /** An answer to a story quotes it under this name, so nothing looks for a message. */
        const val REF = "story:"
    }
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
    @ColumnInfo(defaultValue = "") @Transient val accountId: String = GUEST,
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
    @ColumnInfo(defaultValue = "") @Transient val accountId: String = GUEST,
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
    @ColumnInfo(defaultValue = "") @Transient val accountId: String = GUEST,
)

/** Two friends who know each other. [a] always sorts before [b]. */
@Serializable
@Entity(tableName = "links", primaryKeys = ["a", "b"])
data class Link(val a: String, val b: String, @ColumnInfo(defaultValue = "") @Transient val accountId: String = GUEST)

/** A store item you own, for example `deco:arc`. */
@Entity(tableName = "owned", primaryKeys = ["accountId", "item"])
data class Owned(val item: String, val at: Long, val accountId: String)

/** One account on this phone. The password itself is never stored, only [hash], made from it with [salt] and [rounds]. */
@Immutable
@Serializable
@Entity(tableName = "accounts", indices = [Index("email", unique = true)])
data class Account(
    @PrimaryKey val id: String,
    val email: String,
    val username: String,
    val name: String,
    val avatar: String = "",
    val hue: Int = 0,
    val salt: String,
    val hash: String,
    val rounds: Int,
    val created: Long,
) {
    override fun toString() = "Account($id)"
}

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
    /** Notifications and banners say "New message" instead of what was written. */
    val hideText: Boolean = false,
    val dndQuiet: Boolean = true,
    val dndPings: Boolean = false,
    val pings: Boolean = true,
    /** Close friends may call you now and then. */
    val calls: Boolean = true,
    val pingMin: Int = 20,
    val pingMax: Int = 360,
    val typing: Boolean = true,
    val showSearch: Boolean = true,
    val showPins: Boolean = true,
)

/** Everything small about one account that isn't a table: you and your settings. */
@Immutable
@Serializable
data class Prefs(
    val me: Profile = Profile(),
    val settings: Settings = Settings(),
    val lastRoll: String = "",
    val lastLore: Long = 0,
    val recentEmoji: List<String> = emptyList(),
    val models: List<String> = emptyList(),
    /** The last year whose look back was opened or put away. */
    val recap: Int = 0,
)

/** What this phone remembers, whoever is logged in. */
@Immutable
@Serializable
data class Device(
    val installId: String = "",
    /** The account that is logged in, [GUEST] for chats nobody has claimed yet, or null when nobody is. */
    val session: String? = null,
    /** Accounts you can switch to without a password, because you haven't logged out of them. */
    val remembered: List<String> = emptyList(),
    val sharedKeys: Boolean = true,
    /** The look of the login screens: the last theme somebody used. */
    val theme: String = "discord",
    val lastSeenVersion: String = "",
    val restoreChecked: Boolean = false,
    val autosave: Boolean = true,
    val backupKeys: Boolean = true,
    val exportKeys: Boolean = false,
    val backupUri: String = "",
    val backupAt: Long = 0,
    val backupDay: String = "",
    val backupError: String = "",
    /** A call has worked with the key on this phone, so friends may call too. */
    val talked: Boolean = false,
    val lastCall: Long = 0,
)

@Immutable
@Serializable
data class ApiKeys(val gemini: String = "", val klipy: String = "", val pexels: String = "", val unsplash: String = "") {
    override fun toString() = "ApiKeys(hidden)"
}
