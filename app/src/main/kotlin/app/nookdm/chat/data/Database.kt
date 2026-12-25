package app.nookdm.chat.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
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
    @Query("SELECT * FROM people") suspend fun all(): List<Person>
    @Upsert suspend fun put(p: Person)
    @Upsert suspend fun putAll(p: List<Person>)
    @Query("DELETE FROM people WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT * FROM links") suspend fun links(): List<Link>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun link(l: List<Link>)
    @Query("DELETE FROM links WHERE a = :id OR b = :id") suspend fun unlink(id: String)
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM `groups`") suspend fun all(): List<Group>
    @Upsert suspend fun put(g: Group)
    @Upsert suspend fun putAll(g: List<Group>)
    @Query("DELETE FROM `groups` WHERE id = :id") suspend fun delete(id: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chatId = :chat ORDER BY ts DESC LIMIT :limit") fun page(chat: String, limit: Int): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE chatId = :chat ORDER BY ts DESC LIMIT :limit") suspend fun recent(chat: String, limit: Int): List<Message>
    @Query("SELECT m.* FROM messages m JOIN (SELECT chatId AS c, MAX(ts) AS t FROM messages GROUP BY chatId) x ON m.chatId = x.c AND m.ts = x.t") fun lasts(): Flow<List<Message>>
    @Query("SELECT COUNT(*) FROM messages WHERE chatId = :chat") fun count(chat: String): Flow<Int>
    @Query("SELECT COUNT(*) FROM messages WHERE chatId = :chat AND ts >= :ts") suspend fun countFrom(chat: String, ts: Long): Int
    @Query("SELECT * FROM messages WHERE chatId = :chat AND pinned = 1 ORDER BY ts DESC") fun pinned(chat: String): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE pinned = 1 ORDER BY ts DESC") fun allPinned(): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE chatId = :chat AND sender != 'sys' AND deleted = 0 AND text LIKE '%' || :q || '%' ESCAPE '\\' ORDER BY ts DESC LIMIT 200") suspend fun find(chat: String, q: String): List<Message>
    @Query("SELECT * FROM messages WHERE sender != 'sys' AND deleted = 0 AND text LIKE '%' || :q || '%' ESCAPE '\\' ORDER BY ts DESC LIMIT 20") suspend fun findAll(q: String): List<Message>
    @Query("SELECT * FROM messages WHERE chatId = :chat AND media IS NOT NULL ORDER BY ts DESC LIMIT 60") fun media(chat: String): Flow<List<Message>>
    @Query("SELECT * FROM messages WHERE id = :id") suspend fun get(id: String): Message?
    @Query("SELECT * FROM messages ORDER BY ts") suspend fun all(): List<Message>
    @Upsert suspend fun put(m: Message)
    @Upsert suspend fun putAll(m: List<Message>)
    @Query("DELETE FROM messages WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM messages WHERE chatId = :chat") suspend fun clear(chat: String)
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM memories WHERE personId = :id ORDER BY ts") fun watch(id: String): Flow<List<Memory>>
    @Query("SELECT * FROM memories WHERE personId = :id ORDER BY ts") suspend fun of(id: String): List<Memory>
    @Query("SELECT * FROM memories") suspend fun all(): List<Memory>
    @Insert suspend fun add(m: List<Memory>)
    @Query("DELETE FROM memories WHERE personId = :id") suspend fun clear(id: String)
    @Query("DELETE FROM memories WHERE personId = :id AND kind = :kind AND id NOT IN (SELECT id FROM memories WHERE personId = :id AND kind = :kind ORDER BY ts DESC, id DESC LIMIT :keep)") suspend fun trim(id: String, kind: String, keep: Int)
    @Query("SELECT * FROM plans WHERE personId = :id ORDER BY at") fun watchPlans(id: String): Flow<List<Plan>>
    @Query("SELECT * FROM plans") suspend fun allPlans(): List<Plan>
    @Query("SELECT * FROM plans WHERE personId = :id ORDER BY at") suspend fun plans(id: String): List<Plan>
    @Insert suspend fun addPlans(p: List<Plan>)
    @Query("DELETE FROM plans WHERE id = :id") suspend fun dropPlan(id: Long)
    @Query("DELETE FROM plans WHERE at < :before") suspend fun dropOldPlans(before: Long)
    @Query("DELETE FROM plans WHERE personId = :id") suspend fun clearPlans(id: String)
    @Query("SELECT * FROM lore ORDER BY ts DESC LIMIT 200") suspend fun lore(): List<Lore>
    @Insert suspend fun addLore(l: List<Lore>)
    @Query("DELETE FROM lore WHERE a = :id OR b = :id") suspend fun clearLore(id: String)
    @Query("DELETE FROM lore WHERE ts < :before") suspend fun dropOldLore(before: Long)
}

@Dao
interface StoreDao {
    @Query("SELECT * FROM owned") fun watch(): Flow<List<Owned>>
    @Query("SELECT * FROM owned") suspend fun all(): List<Owned>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(o: List<Owned>)
}

@Database(entities = [Person::class, Group::class, Message::class, Memory::class, Plan::class, Lore::class, Link::class, Owned::class], version = 1)
@TypeConverters(Converters::class)
abstract class NookDatabase : RoomDatabase() {
    abstract fun people(): PeopleDao
    abstract fun groups(): GroupDao
    abstract fun messages(): MessageDao
    abstract fun vault(): VaultDao
    abstract fun store(): StoreDao

    companion object {
        fun open(context: Context, inMemory: Boolean = false): NookDatabase =
            (if (inMemory) Room.inMemoryDatabaseBuilder(context, NookDatabase::class.java).allowMainThreadQueries()
            else Room.databaseBuilder(context, NookDatabase::class.java, "nook.db")).build()
    }
}
