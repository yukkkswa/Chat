package app.nookdm.chat.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Photos you pick, shrunk and kept inside the app. Everything else refers to them as `nook:<file>`. */
class MediaFiles(private val context: Context) {
    companion object {
        const val SCHEME = "nook:"
        private val NAME = Regex("^[a-f0-9]{8,64}\\.(jpg|png|webp|gif)$")
    }
    private val dir = File(context.filesDir, "photos").apply { mkdirs() }

    class Saved(val url: String, val w: Int, val h: Int)

    fun file(url: String): File? = url.removePrefix(SCHEME).takeIf { url.startsWith(SCHEME) && NAME.matches(it) }?.let { File(dir, it) }
    fun base64(url: String): String? = file(url)?.takeIf { it.exists() }?.let { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }

    fun put(bytes: ByteArray, ext: String = "jpg"): String {
        val name = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }.take(32) + ".$ext"
        File(dir, name).let { if (!it.exists()) it.writeBytes(bytes) }
        return SCHEME + name
    }

    /** Turns a `data:image/...` address from an older backup into a file. */
    fun fromDataUrl(u: String): String {
        val m = Regex("^data:image/(png|jpe?g|webp|gif);base64,([A-Za-z0-9+/=]+)$").find(u) ?: return ""
        return runCatching { put(Base64.decode(m.groupValues[2], Base64.DEFAULT), m.groupValues[1].replace("jpeg", "jpg")) }.getOrDefault("")
    }

    fun restore(name: String, base64: String) { if (NAME.matches(name)) runCatching { File(dir, name).writeBytes(Base64.decode(base64, Base64.DEFAULT)) } }

    /** Reads a picture, turns it the right way up and shrinks it. */
    suspend fun import(uri: Uri, limit: Int, square: Boolean): Saved = withContext(Dispatchers.IO) {
        val src = decode(uri, limit * 2)
        val side = min(src.width, src.height)
        val from = if (square) Rect((src.width - side) / 2, (src.height - side) / 2, (src.width + side) / 2, (src.height + side) / 2) else Rect(0, 0, src.width, src.height)
        val k = min(1f, limit.toFloat() / max(from.width(), from.height()))
        val out = Bitmap.createBitmap(max(1, (from.width() * k).roundToInt()), max(1, (from.height() * k).roundToInt()), Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(0xFF313338.toInt()); drawBitmap(src, from, Rect(0, 0, out.width, out.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
        val bytes = ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
        Saved(put(bytes), out.width, out.height)
    }

    private fun decode(uri: Uri, limit: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetSampleSize(max(1, max(info.size.width, info.size.height) / limit))
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        val p = BitmapFactory.Options().apply { inSampleSize = max(1, max(o.outWidth, o.outHeight) / limit) }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, p) } ?: throw java.io.IOException("This phone can't open that picture.")
    }

    fun delete(url: String) { file(url)?.delete() }
    /** Deletes photos nothing points at any more. */
    fun sweep(used: Set<String>) { dir.listFiles()?.forEach { if (SCHEME + it.name !in used && System.currentTimeMillis() - it.lastModified() > DAY) it.delete() } }
    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}
