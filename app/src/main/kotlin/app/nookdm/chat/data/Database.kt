package app.nookdm.chat.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

val NookJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
    isLenient = true
    explicitNulls = false
}

class Converters {
    @TypeConverter fun strings(v: List<String>): String = NookJson.encodeToString(v)
    @TypeConverter fun toStrings(v: String): List<String> = NookJson.decodeFromString(v)
    @TypeConverter fun ints(v: List<Int>): String = v.joinToString(",")
    @TypeConverter fun toInts(v: String): List<Int> = v.split(",").mapNotNull { it.toIntOrNull() }
    @TypeConverter fun media(v: Media?): String? = v?.let { NookJson.encodeToString(it) }
    @TypeConverter fun toMedia(v: String?): Media? = v?.let { NookJson.decodeFromString<Media>(it) }
    @TypeConverter fun reply(v: Reply?): String? = v?.let { NookJson.encodeToString(it) }
    @TypeConverter fun toReply(v: String?): Reply? = v?.let { NookJson.decodeFromString<Reply>(it) }
    @TypeConverter fun reactions(v: List<Reaction>): String = NookJson.encodeToString(v)
    @TypeConverter fun toReactions(v: String): List<Reaction> = NookJson.decodeFromString(v)
}

@Dao
interface PeopleDao {
    @Query("SELECT * FROM people WHERE accountId = :account") suspend fun all(account: String): List<Person>
    @Upsert suspend fun put(p: Person)
    @Upsert suspend fun putAll(p: List<Person>)
    @Query("SELECT COUNT(*) FROM people WHERE avatar = :url OR bannerUrl = :url") suspend fun withFile(url: String): Int
    @Query("DELETE FROM people WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT * FROM links WHERE accountId = :account") suspend fun links(account: String): List<Link>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun link(l: List<Link>)
    @Query("DELETE FROM links WHERE a = :id OR b = :id") suspend fun unlink(id: String)
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM `groups` WHERE accountId = :account") suspend fun all(account: String): List<Group>
    @Upsert suspend fun put(g: Group)
    @Upsert suspend fun putAll(g: List<Group>)
    @Query("DELETE FROM `groups` WHERE id = :id") suspend fun delete(id: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chatId = :chat ORDER BY ts DESC LIMIT :limit") fun page(chat: String, limit: Int): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE chatId = :chat ORDER BY ts DESC LIMIT :limit") suspend fun recent(chat: String, limit: Int): List<Message>
    @Query("SELECT m.* FROM messages m JOIN (SELECT chatId AS c, MAX(ts) AS t FROM messages WHERE accountId = :account GROUP BY chatId) x ON m.chatId = x.c AND m.ts = x.t") fun lasts(account: String): Flow<List<Message>>
    @Query("SELECT COUNT(*) FROM messages WHERE chatId = :chat") fun count(chat: String): Flow<Int>
    @Query("SELECT COUNT(*) FROM messages WHERE chatId = :chat AND ts >= :ts") suspend fun countFrom(chat: String, ts: Long): Int
    @Query("SELECT * FROM messages WHERE chatId = :chat AND pinned = 1 ORDER BY ts DESC") fun pinned(chat: String): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE chatId = :chat AND sender != 'sys' AND deleted = 0 AND text LIKE '%' || :q || '%' ESCAPE '\\' ORDER BY ts DESC LIMIT 200") suspend fun find(chat: String, q: String): List<Message>
    @Query("SELECT * FROM messages WHERE accountId = :account AND sender != 'sys' AND deleted = 0 AND text LIKE '%' || :q || '%' ESCAPE '\\' ORDER BY ts DESC LIMIT 20") suspend fun findAll(account: String, q: String): List<Message>
    @Query("SELECT * FROM messages WHERE chatId = :chat AND pinned = 1 AND deleted = 0 ORDER BY ts DESC LIMIT 3") suspend fun pins(chat: String): List<Message>
    @Query("SELECT MAX(ts) FROM messages WHERE chatId = :chat AND sender = 'me'") suspend fun lastMine(chat: String): Long?
    @Query("SELECT * FROM messages WHERE chatId = :chat AND sender = 'me' AND deleted = 0 AND ts < :before AND length(text) BETWEEN 18 AND 200 ORDER BY RANDOM() LIMIT 12") suspend fun old(chat: String, before: Long): List<Message>
    @Query("SELECT * FROM messages WHERE chatId = :chat AND media IS NOT NULL ORDER BY ts DESC LIMIT 60") fun media(chat: String): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE accountId = :account AND ts > :since AND deleted = 0 AND media LIKE '%\"type\":\"poll\"%'") suspend fun polls(account: String, since: Long): List<Message>
    @Query("SELECT * FROM messages WHERE accountId = :account AND goneAt > 0 AND goneAt <= :now") suspend fun expired(account: String, now: Long): List<Message>
    @Query("SELECT MIN(goneAt) FROM messages WHERE accountId = :account AND goneAt > 0") suspend fun nextGone(account: String): Long?
    @Query("SELECT * FROM messages WHERE accountId = :account AND deleted = 0 AND media LIKE '%\"type\":\"call\"%' ORDER BY ts DESC LIMIT 100") fun calls(account: String): Flow<List<Message>>
    /** The time of what you got starts running when you read it. */
    @Query("UPDATE messages SET goneAt = :now + lasts WHERE chatId = :chat AND lasts > 0 AND goneAt = 0 AND sender != 'me'") suspend fun startTimers(chat: String, now: Long): Int
    /** Other accounts can't wait until somebody logs into them again. */
    @Query("DELETE FROM messages WHERE accountId != :account AND goneAt > 0 AND goneAt <= :now") suspend fun dropGone(account: String, now: Long): Int
    @Query("SELECT COUNT(*) FROM messages WHERE media LIKE '%' || :name || '%'") suspend fun withFile(name: String): Int
    @Query("SELECT * FROM messages WHERE chatId = :chat AND deleted = 0 AND media LIKE '%\"type\":\"present\"%' ORDER BY ts DESC LIMIT 60") fun presents(chat: String): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE accountId = :account AND sender != 'me' AND deleted = 0 AND media LIKE '%\"type\":\"present\"%' ORDER BY ts DESC LIMIT 60") fun myPresents(account: String): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE id = :id") fun watch(id: String): Flow<Message?>
    @Query("SELECT * FROM messages WHERE id = :id") suspend fun get(id: String): Message?
    @Query("SELECT COUNT(*) FROM messages WHERE accountId = :account AND sender = 'me' AND deleted = 0 AND ts >= :from AND ts < :to") suspend fun mineIn(account: String, from: Long, to: Long): Int
    @Query("SELECT * FROM messages WHERE accountId = :account AND ts >= :from AND ts < :to") suspend fun span(account: String, from: Long, to: Long): List<Message>
    @Query("SELECT * FROM messages WHERE accountId = :account ORDER BY ts") suspend fun all(account: String): List<Message>
    @Upsert suspend fun put(m: Message)
    @Upsert suspend fun putAll(m: List<Message>)
    @Query("DELETE FROM messages WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM messages WHERE chatId = :chat") suspend fun clear(chat: String)
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM memories WHERE personId = :id ORDER BY ts") fun watch(id: String): Flow<List<Memory>>
    @Query("SELECT * FROM memories WHERE personId = :id ORDER BY ts") suspend fun of(id: String): List<Memory>
    @Query("SELECT * FROM memories WHERE accountId = :account") suspend fun all(account: String): List<Memory>
    @Insert suspend fun add(m: List<Memory>)
    @Query("DELETE FROM memories WHERE personId = :id") suspend fun clear(id: String)
    @Query("DELETE FROM memories WHERE personId = :id AND kind = :kind AND id NOT IN (SELECT id FROM memories WHERE personId = :id AND kind = :kind ORDER BY ts DESC, id DESC LIMIT :keep)") suspend fun trim(id: String, kind: String, keep: Int)
    @Query("SELECT * FROM plans WHERE personId = :id ORDER BY at") fun watchPlans(id: String): Flow<List<Plan>>
    @Query("SELECT * FROM plans WHERE accountId = :account") suspend fun allPlans(account: String): List<Plan>
    @Query("SELECT * FROM plans WHERE personId = :id ORDER BY at") suspend fun plans(id: String): List<Plan>
    @Insert suspend fun addPlans(p: List<Plan>)
    @Query("DELETE FROM plans WHERE id = :id") suspend fun dropPlan(id: Long)
    @Query("DELETE FROM plans WHERE accountId = :account AND at < :before") suspend fun dropOldPlans(account: String, before: Long)
    @Query("DELETE FROM plans WHERE personId = :id") suspend fun clearPlans(id: String)
    @Query("SELECT * FROM lore WHERE accountId = :account ORDER BY ts DESC LIMIT 200") suspend fun lore(account: String): List<Lore>
    @Insert suspend fun addLore(l: List<Lore>)
    @Query("DELETE FROM lore WHERE a = :id OR b = :id") suspend fun clearLore(id: String)
    @Query("DELETE FROM lore WHERE accountId = :account AND ts < :before") suspend fun dropOldLore(account: String, before: Long)
}

@Dao
interface StoreDao {
    @Query("SELECT * FROM owned WHERE accountId = :account") fun watch(account: String): Flow<List<Owned>>
    @Query("SELECT * FROM owned WHERE accountId = :account") suspend fun all(account: String): List<Owned>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(o: List<Owned>)
}

@Dao
interface StoryDao {
    @Query("SELECT * FROM stories WHERE accountId = :account ORDER BY ts") fun watch(account: String): Flow<List<Story>>
    @Query("SELECT * FROM stories WHERE accountId = :account ORDER BY ts") suspend fun all(account: String): List<Story>
    @Query("SELECT * FROM stories WHERE id = :id") suspend fun get(id: String): Story?
    @Upsert suspend fun put(s: Story)
    @Upsert suspend fun putAll(s: List<Story>)
    @Query("SELECT COUNT(*) FROM stories WHERE url = :url") suspend fun withFile(url: String): Int
    @Query("DELETE FROM stories WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM stories WHERE author = :id") suspend fun clear(id: String)
    @Query("DELETE FROM stories WHERE accountId = :account AND ts < :before") suspend fun dropOld(account: String, before: Long): Int
}

/** Accounts, and moving or deleting everything one of them has. */
@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY created") fun watch(): Flow<List<Account>>
    @Query("SELECT * FROM accounts ORDER BY created") suspend fun all(): List<Account>
    @Query("SELECT * FROM accounts WHERE id = :id") suspend fun get(id: String): Account?
    @Query("SELECT * FROM accounts WHERE email = :email") suspend fun byEmail(email: String): Account?
    @Upsert suspend fun put(a: Account)
    @Query("DELETE FROM accounts WHERE id = :id") suspend fun delete(id: String)

    @Query("SELECT id FROM people WHERE accountId != :account UNION SELECT id FROM `groups` WHERE accountId != :account UNION SELECT id FROM messages WHERE accountId != :account UNION SELECT id FROM stories WHERE accountId != :account") suspend fun idsOutside(account: String): List<String>
    @Query("SELECT (SELECT COUNT(*) FROM people WHERE accountId = :account) + (SELECT COUNT(*) FROM messages WHERE accountId = :account)") suspend fun size(account: String): Int

    @Query("UPDATE OR IGNORE people SET accountId = :to WHERE accountId = :from") suspend fun movePeople(from: String, to: String)
    @Query("UPDATE OR IGNORE `groups` SET accountId = :to WHERE accountId = :from") suspend fun moveGroups(from: String, to: String)
    @Query("UPDATE OR IGNORE messages SET accountId = :to WHERE accountId = :from") suspend fun moveMessages(from: String, to: String)
    @Query("UPDATE OR IGNORE memories SET accountId = :to WHERE accountId = :from") suspend fun moveMemories(from: String, to: String)
    @Query("UPDATE OR IGNORE plans SET accountId = :to WHERE accountId = :from") suspend fun movePlans(from: String, to: String)
    @Query("UPDATE OR IGNORE lore SET accountId = :to WHERE accountId = :from") suspend fun moveLore(from: String, to: String)
    @Query("UPDATE OR IGNORE links SET accountId = :to WHERE accountId = :from") suspend fun moveLinks(from: String, to: String)
    @Query("UPDATE OR IGNORE owned SET accountId = :to WHERE accountId = :from") suspend fun moveOwned(from: String, to: String)
    @Query("UPDATE OR IGNORE stories SET accountId = :to WHERE accountId = :from") suspend fun moveStories(from: String, to: String)

    @Query("DELETE FROM people WHERE accountId = :account") suspend fun clearPeople(account: String)
    @Query("DELETE FROM `groups` WHERE accountId = :account") suspend fun clearGroups(account: String)
    @Query("DELETE FROM messages WHERE accountId = :account") suspend fun clearMessages(account: String)
    @Query("DELETE FROM memories WHERE accountId = :account") suspend fun clearMemories(account: String)
    @Query("DELETE FROM plans WHERE accountId = :account") suspend fun clearPlans(account: String)
    @Query("DELETE FROM lore WHERE accountId = :account") suspend fun clearLore(account: String)
    @Query("DELETE FROM links WHERE accountId = :account") suspend fun clearLinks(account: String)
    @Query("DELETE FROM owned WHERE accountId = :account") suspend fun clearOwned(account: String)
    @Query("DELETE FROM stories WHERE accountId = :account") suspend fun clearStories(account: String)

    /** Gives everything one account has to another. */
    @Transaction suspend fun move(from: String, to: String) { movePeople(from, to); moveGroups(from, to); moveMessages(from, to); moveMemories(from, to); movePlans(from, to); moveLore(from, to); moveLinks(from, to); moveOwned(from, to); clearOwned(from); moveStories(from, to) }
    @Transaction suspend fun clear(account: String) { clearPeople(account); clearGroups(account); clearMessages(account); clearMemories(account); clearPlans(account); clearLore(account); clearLinks(account); clearOwned(account); clearStories(account) }
}

/** Version 2 put an account on everything. What was there before belongs to nobody until it is claimed. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        for (t in listOf("people", "groups", "messages", "memories", "plans", "lore", "links")) connection.execSQL("ALTER TABLE `$t` ADD COLUMN `accountId` TEXT NOT NULL DEFAULT ''")
        connection.execSQL("ALTER TABLE `messages` ADD COLUMN `arrives` INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE `messages` ADD COLUMN `was` TEXT NOT NULL DEFAULT ''")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_accountId` ON `messages` (`accountId`)")
        // SQLite can't change a primary key, so this table is made again.
        connection.execSQL("CREATE TABLE IF NOT EXISTS `owned_new` (`item` TEXT NOT NULL, `at` INTEGER NOT NULL, `accountId` TEXT NOT NULL, PRIMARY KEY(`accountId`, `item`))")
        connection.execSQL("INSERT INTO `owned_new` (`item`, `at`, `accountId`) SELECT `item`, `at`, '' FROM `owned`")
        connection.execSQL("DROP TABLE `owned`")
        connection.execSQL("ALTER TABLE `owned_new` RENAME TO `owned`")
        connection.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` TEXT NOT NULL, `email` TEXT NOT NULL, `username` TEXT NOT NULL, `name` TEXT NOT NULL, `avatar` TEXT NOT NULL, `hue` INTEGER NOT NULL, `salt` TEXT NOT NULL, `hash` TEXT NOT NULL, `rounds` INTEGER NOT NULL, `created` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_accounts_email` ON `accounts` (`email`)")
    }
}

/** Version 3 has stories, and remembers when somebody last changed their picture or bio. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        for (c in listOf("picAt", "bioAt")) connection.execSQL("ALTER TABLE `people` ADD COLUMN `$c` INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("CREATE TABLE IF NOT EXISTS `stories` (`id` TEXT NOT NULL, `author` TEXT NOT NULL, `kind` TEXT NOT NULL, `text` TEXT NOT NULL, `url` TEXT NOT NULL, `by` TEXT NOT NULL, `credit` TEXT NOT NULL, `hue` INTEGER NOT NULL, `ts` INTEGER NOT NULL, `seen` INTEGER NOT NULL, `views` TEXT NOT NULL, `likes` TEXT NOT NULL, `accountId` TEXT NOT NULL DEFAULT '', PRIMARY KEY(`id`))")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_stories_author` ON `stories` (`author`)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_stories_accountId` ON `stories` (`accountId`)")
    }
}

/** Version 4 has message effects and messages that disappear. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        for (t in listOf("people", "groups")) connection.execSQL("ALTER TABLE `$t` ADD COLUMN `timer` INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE `messages` ADD COLUMN `effect` TEXT NOT NULL DEFAULT ''")
        for (c in listOf("lasts", "goneAt")) connection.execSQL("ALTER TABLE `messages` ADD COLUMN `$c` INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(entities = [Person::class, Group::class, Message::class, Memory::class, Plan::class, Lore::class, Link::class, Owned::class, Account::class, Story::class], version = 4)
@TypeConverters(Converters::class)
abstract class NookDatabase : RoomDatabase() {
    abstract fun people(): PeopleDao
    abstract fun groups(): GroupDao
    abstract fun messages(): MessageDao
    abstract fun vault(): VaultDao
    abstract fun store(): StoreDao
    abstract fun accounts(): AccountDao
    abstract fun stories(): StoryDao

    companion object {
        fun open(context: Context, inMemory: Boolean = false): NookDatabase =
            (if (inMemory) Room.inMemoryDatabaseBuilder(context, NookDatabase::class.java).allowMainThreadQueries()
            else Room.databaseBuilder(context, NookDatabase::class.java, "nook.db")).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
    }
}
