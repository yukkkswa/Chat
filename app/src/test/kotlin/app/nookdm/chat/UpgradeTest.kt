package app.nookdm.chat

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import app.nookdm.chat.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Opens a real version 3.0 database with this version. Room itself checks that every table ends up the way it should. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class UpgradeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `chats from version 3_0 survive the update`() = runBlocking {
        val schema = Json.parseToJsonElement(File("schemas/app.nookdm.chat.data.NookDatabase/1.json").readText()).jsonObject["database"]!!.jsonObject
        val file = app.getDatabasePath("nook.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val tables = schema["entities"]!!.jsonArray.map { it.jsonObject }
            fun sql(table: String, x: JsonObject) = x["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table)
            for (e in tables) {
                val name = e["tableName"]!!.jsonPrimitive.content
                db.execSQL(sql(name, e))
                for (i in e["indices"]?.jsonArray.orEmpty()) db.execSQL(sql(name, i.jsonObject))
            }
            for (q in schema["setupQueries"]!!.jsonArray) db.execSQL(q.jsonPrimitive.content)
            fun put(table: String, vararg given: Pair<String, Any>) {
                val fields = tables.first { it["tableName"]!!.jsonPrimitive.content == table }["fields"]!!.jsonArray.map { it.jsonObject }; val set = given.toMap()
                val cols = fields.map { it["columnName"]!!.jsonPrimitive.content }
                db.execSQL("INSERT INTO `$table` (${cols.joinToString { "`$it`" }}) VALUES (${cols.joinToString { "?" }})", fields.map { f -> set[f["columnName"]!!.jsonPrimitive.content] ?: if (f["notNull"]?.jsonPrimitive?.booleanOrNull != true) null else when (f["affinity"]!!.jsonPrimitive.content) { "TEXT" -> ""; else -> 0 } }.toTypedArray())
            }
            put("people", "id" to "f1", "persona" to "chess", "name" to "Ann", "username" to "ann", "relation" to "friend", "badges" to "[]", "workdays" to "[]", "knows" to "[]"); put("messages", "id" to "m1", "chatId" to "f1", "sender" to "me", "text" to "still here", "ts" to 5, "reactions" to "[]"); put("owned", "item" to "deco:arc", "at" to 1)
            db.version = 1
        }
        val db = NookDatabase.open(app)
        try {
            assertEquals("Ann", db.people().all(GUEST).single().name); assertEquals(0L, db.people().all(GUEST).single().picAt); assertTrue(db.stories().all(GUEST).isEmpty()); db.messages().all(GUEST).single().let { m -> assertEquals("still here", m.text); assertEquals("", m.effect); assertEquals(0L, m.goneAt) }; assertEquals(0L, db.people().all(GUEST).single().timer); assertEquals("deco:arc", db.store().all(GUEST).single().item); assertEquals(3, db.accounts().size(GUEST) + 1)
        } finally { db.close() }
    }
}
