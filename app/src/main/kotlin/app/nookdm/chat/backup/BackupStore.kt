package app.nookdm.chat.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import app.nookdm.chat.data.Backup
import app.nookdm.chat.data.MediaFiles
import app.nookdm.chat.data.NookJson
import app.nookdm.chat.data.Repo
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.encodeToStream

/**
 * One complete copy in Documents/Nook. MediaStore needs no storage permission for files the app made itself.
 * Android 9 and older have no such shared folder without a permission, so there the copy stays in the app's own folder.
 */
class BackupStore(private val context: Context, private val repo: Repo, private val files: MediaFiles, private val scope: CoroutineScope) {
    companion object {
        const val FOLDER = "Documents/Nook/"
        const val NAME = "nook-backup.json"
        const val PREVIOUS = "nook-backup-previous.json"
        /** Opens the file picker in Documents/Nook where the phone supports it. */
        val START: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents/Nook")
    }
    private val lock = Mutex()
    private val asked = Channel<Unit>(Channel.CONFLATED)

    /** Nothing is written until the app knows it isn't about to restore something. */
    @Volatile var open = false

    fun start() {
        scope.launch { repo.changes.collect { asked.trySend(Unit) } }
        // Waits for a quiet moment, but never longer than half a minute.
        scope.launch {
            for (x in asked) {
                val first = System.currentTimeMillis()
                while (System.currentTimeMillis() - first < 30_000) { delay(4000); if (asked.tryReceive().isFailure) break }
                write()
            }
        }
    }

    private suspend fun full(withKeys: Boolean): Backup {
        val b = repo.snapshot(withKeys)
        return b.copy(photos = b.photoUrls().mapNotNull { u -> files.base64(u)?.let { u.removePrefix(MediaFiles.SCHEME) to it } }.toMap())
    }

    /** Writes the automatic copy. Returns whether it worked. */
    suspend fun write(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            repo.awaitReady()
            if (!open || !repo.settings.autosave) return@withLock false
            val b = full(repo.settings.backupKeys)
            if (!b.worthKeeping && b.keys?.gemini.isNullOrEmpty()) return@withLock false
            val p = repo.prefs.value
            val today = LocalDate.now().toString()
            try {
                // Once a day the last good copy is set aside, so a phone that dies mid-write can't take everything with it.
                if (p.backupDay.isNotEmpty() && p.backupDay != today) runCatching { keepPrevious(p.backupUri) }
                val uri = save(p.backupUri, NAME) { NookJson.stream(b, it) }
                repo.editPrefs(quiet = true) { it.copy(backupUri = uri, backupAt = System.currentTimeMillis(), backupDay = today, backupError = "") }
                true
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                repo.editPrefs(quiet = true) { it.copy(backupError = (e.message ?: "Android refused the file").take(160)) }
                false
            }
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun kotlinx.serialization.json.Json.stream(b: Backup, out: java.io.OutputStream) = out.buffered().use { encodeToStream(Backup.serializer(), b, it) }

    private fun keepPrevious(uri: String) {
        val old = (if (Build.VERSION.SDK_INT >= 29) context.contentResolver.openInputStream(Uri.parse(uri)) else File(uri).inputStream())?.use { it.readBytes() } ?: return
        if (old.size < 100) return
        val previous = if (Build.VERSION.SDK_INT >= 29) owned().find { it.name == PREVIOUS }?.uri ?: "" else ""
        save(previous, PREVIOUS) { o -> o.use { it.write(old) } }
    }

    private fun save(known: String, name: String, put: (java.io.OutputStream) -> Unit): String {
        if (Build.VERSION.SDK_INT < 29) {
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "Nook").apply { mkdirs() }
            return File(dir, name).also { put(it.outputStream()) }.path
        }
        val r = context.contentResolver
        if (known.isNotEmpty()) try { r.openOutputStream(Uri.parse(known), "wt")?.let { put(it); return known } } catch (e: IOException) { /* deleted by hand, so a new one is made */ } catch (e: SecurityException) { /* belongs to an older install now */ } catch (e: IllegalArgumentException) { /* the row is gone */ }
        // If the name is taken by a file from an older install, Android adds a number to this one.
        val uri = r.insert(files29(), ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, "application/json"); put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER) }) ?: throw IOException("Android refused the file")
        put(r.openOutputStream(uri, "wt") ?: throw IOException("Android refused the file"))
        return uri.toString()
    }

    @RequiresApi(29)
    private fun files29(): Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    class Found(val uri: String, val name: String)

    /** The copies this install may read. Android hides files from before a reinstall, so those need the file picker. */
    private fun owned(): List<Found> {
        if (Build.VERSION.SDK_INT < 29) return File(context.getExternalFilesDir(null) ?: context.filesDir, "Nook").listFiles()?.filter { it.name.endsWith(".json") }?.map { Found(it.path, it.name) } ?: emptyList()
        val out = ArrayList<Found>()
        context.contentResolver.query(files29(), arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf(FOLDER, "nook-backup%.json"), null)?.use { c ->
            while (c.moveToNext()) out += Found(ContentUris.withAppendedId(files29(), c.getLong(0)).toString(), c.getString(1))
        }
        return out
    }

    /** The newest copy with something in it, for the first launch. */
    suspend fun find(): Pair<Found, Backup>? = withContext(Dispatchers.IO) {
        runCatching { owned() }.getOrDefault(emptyList()).mapNotNull { f ->
            runCatching { f to Backup.parse((if (Build.VERSION.SDK_INT >= 29) context.contentResolver.openInputStream(Uri.parse(f.uri)) else File(f.uri).inputStream())!!.bufferedReader().use { it.readText() }, files) }.getOrNull()
        }.filter { it.second.worthKeeping }.maxByOrNull { it.second.exportedAt }
    }

    suspend fun read(uri: Uri): Backup = withContext(Dispatchers.IO) {
        val text = try { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } } catch (e: IOException) { null } catch (e: SecurityException) { null }
        Backup.parse(text ?: throw IllegalArgumentException("That file couldn't be opened."), files)
    }

    suspend fun export(uri: Uri) = withContext(Dispatchers.IO) { val b = full(repo.settings.exportKeys); NookJson.stream(b, context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("That file couldn't be written.")) }

    suspend fun restore(b: Backup) { open = true; repo.replaceAll(b) }

    /** Clears photos that no message or profile uses any more. */
    suspend fun tidy() = withContext(Dispatchers.IO) { repo.awaitReady(); files.sweep(repo.snapshot(false).photoUrls()) }
}
