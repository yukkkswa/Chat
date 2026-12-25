package app.nookdm.chat.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person as Sender
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.nookdm.chat.MainActivity
import app.nookdm.chat.NookApp
import app.nookdm.chat.R
import app.nookdm.chat.data.Person
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.withTimeoutOrNull

/** Wakes up with the app closed: friends check their clocks, answer, text first and send requests. */
class LifeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = (applicationContext as NookApp).graph
        // WorkManager stops a job after ten minutes. Whatever is left waits for the next one.
        withTimeoutOrNull(9 * 60_000L) { graph.live() }
        graph.scheduleNext(after = Background.NEXT in tags)
        return Result.success()
    }
}

object Background {
    const val REGULAR = "nook-life"
    const val NEXT = "nook-next"
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Four times an hour is the most Android allows. */
    fun start(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(REGULAR, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<LifeWorker>(15, TimeUnit.MINUTES).setConstraints(online).build())
    }

    fun now(context: Context) { WorkManager.getInstance(context).enqueueUniqueWork("nook-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<LifeWorker>().setConstraints(online).build()) }

    /** One extra wake-up for exactly when somebody has something to say. */
    fun wakeAt(context: Context, at: Long?, after: Boolean = false) {
        val w = WorkManager.getInstance(context)
        if (at == null) { if (!after) w.cancelUniqueWork(NEXT); return }
        val delay = (at - System.currentTimeMillis()).coerceAtLeast(45_000)
        // Replacing would stop the worker when it is the one asking, so then the new one lines up [after] it.
        w.enqueueUniqueWork(NEXT, if (after) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<LifeWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).addTag(NEXT).setConstraints(online).build())
    }
}

class Notifier(private val context: Context) {
    companion object { const val DMS = "dms"; const val EXTRA_CHAT = "chat"; const val FRIENDS = "friends" }
    private val manager = NotificationManagerCompat.from(context)

    init {
        // The theme's own sound is played by the app, so the channel itself stays silent.
        val c = NotificationChannel(DMS, "Messages and requests", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(true); description = "When a friend writes, answers a request or adds you" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(c)
    }

    val allowed: Boolean get() = manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** [chatId] is empty for a friend request. */
    @android.annotation.SuppressLint("MissingPermission")
    suspend fun show(chatId: String, from: Person?, title: String, text: String, group: Boolean) {
        if (!allowed) return
        val tag = chatId.ifEmpty { FRIENDS }
        val icon = from?.let { portrait(it) }
        val sender = Sender.Builder().setName(from?.shown ?: title).setKey(from?.id ?: tag).apply { if (icon != null) setIcon(IconCompat.createWithBitmap(icon)) }.build()
        val old = context.getSystemService(NotificationManager::class.java).activeNotifications.find { it.tag == tag }?.notification?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) }
        val style = (old ?: NotificationCompat.MessagingStyle(Sender.Builder().setName("You").build())).setGroupConversation(group).setConversationTitle(if (group) title else null).addMessage(text, System.currentTimeMillis(), sender)
        val open = PendingIntent.getActivity(context, tag.hashCode(), Intent(context, MainActivity::class.java).setAction("open.$tag").putExtra(EXTRA_CHAT, tag).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, DMS).setSmallIcon(R.drawable.ic_stat_nook).setColor(0xFF5865F2.toInt()).setContentTitle(title).setContentText(text).setStyle(style).setLargeIcon(icon).setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        manager.notify(tag, 1, n)
    }

    fun clear(chatId: String) = manager.cancel(chatId, 1)
    fun clearAll() = manager.cancelAll()

    private suspend fun portrait(p: Person): Bitmap {
        val size = 128
        val out = createBitmap(size, size)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val pic = if (p.avatar.isEmpty()) null else withTimeoutOrNull(4000) {
            val data: Any = (context.applicationContext as NookApp).graph.files.file(p.avatar) ?: p.avatar
            (SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(data).size(size).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap(size, size)
        }
        if (pic != null) { paint.shader = BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); c.drawCircle(size / 2f, size / 2f, size / 2f, paint); return out }
        paint.color = intArrayOf(0xFF5865F2.toInt(), 0xFF3BA55D.toInt(), 0xFFE67E22.toInt(), 0xFFED4245.toInt(), 0xFFEB459E.toInt(), 0xFF747F8D.toInt())[Math.floorMod(p.hue, 6)]
        c.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.color = -1; paint.textSize = 62f; paint.textAlign = Paint.Align.CENTER
        val letter = p.shown.codePoints().toArray().firstOrNull { Character.isLetterOrDigit(it) }?.let { String(Character.toChars(it)).uppercase() } ?: "?"
        c.drawText(letter, size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2, paint)
        return out
    }
}
