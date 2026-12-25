package app.nookdm.chat.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person as Sender
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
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
import app.nookdm.chat.engine.Ongoing
import app.nookdm.chat.engine.Stage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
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

/** How a notification should look and what it may give away. */
data class Look(val theme: String, val hideText: Boolean, val account: String)

class Notifier(private val context: Context) {
    companion object {
        const val DMS = "dms"; const val EXTRA_CHAT = "chat"; const val EXTRA_ACCOUNT = "account"; const val FRIENDS = "friends"
        const val REPLY = "app.nookdm.chat.REPLY"; const val READ = "app.nookdm.chat.READ"; const val KEY_TEXT = "text"
        const val ANSWER = "app.nookdm.chat.ANSWER"; const val HANG_UP = "app.nookdm.chat.HANG_UP"; const val EXTRA_CALL = "call"
        const val CALLS = "calls"; const val TALKING = "talking"; const val CALL_ID = 7; private const val RING_ID = 8
        private fun tint(theme: String) = when (theme) { "signal" -> 0xFF2C6BED; "telegram" -> 0xFF4A9BE8; else -> 0xFF5865F2 }.toInt()
    }
    private val manager = NotificationManagerCompat.from(context)

    init {
        // The theme's own sound is played by the app, so the channel itself stays silent.
        val c = NotificationChannel(DMS, "Messages and requests", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(true); description = "When a friend writes, answers a request or adds you" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(c)
        // A closed app rings with the phone's own ringtone, the way calls do.
        val ring = NotificationChannel(CALLS, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply { setSound(Settings.System.DEFAULT_RINGTONE_URI, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()); enableVibration(true); vibrationPattern = longArrayOf(0, 700, 1300); lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC; description = "When a friend calls you" }
        val talk = NotificationChannel(TALKING, "Ongoing calls", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null); description = "While you are on a call" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(ring, talk))
    }

    val allowed: Boolean get() = manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Whether a call may take over a locked screen. */
    val fullScreen: Boolean get() = manager.canUseFullScreenIntent()

    private fun showing(tag: String) = context.getSystemService(NotificationManager::class.java).activeNotifications.find { it.tag == tag }?.notification

    /** [chatId] is empty for a friend request, which has nothing to reply to. */
    suspend fun show(chatId: String, from: Person?, title: String, text: String, group: Boolean, look: Look) {
        if (!allowed) return
        val tag = chatId.ifEmpty { FRIENDS }
        val icon = from?.let { portrait(it) }
        val sender = Sender.Builder().setName(from?.shown ?: title).setKey(from?.id ?: tag).apply { if (icon != null) setIcon(IconCompat.createWithBitmap(icon)) }.build()
        // Turning the text off also takes away what an earlier notification already shows.
        val old = if (look.hideText) null else showing(tag)?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) }
        val style = (old ?: NotificationCompat.MessagingStyle(Sender.Builder().setName("You").build())).setGroupConversation(group).setConversationTitle(if (group) title else null).addMessage(text, System.currentTimeMillis(), sender)
        post(chatId, title, text, style, icon, look, quiet = false)
    }

    /** Adds your answer to the notification. Android shows a spinner until the notification changes. */
    fun replied(chatId: String, text: String, look: Look) {
        val n = showing(chatId) ?: return
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) ?: return
        style.addMessage(if (look.hideText) "Reply sent" else text, System.currentTimeMillis(), null as Sender?)
        post(chatId, n.extras.getCharSequence("android.title")?.toString().orEmpty(), if (look.hideText) "Reply sent" else text, style, null, look, quiet = true)
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(chatId: String, title: String, text: String, style: NotificationCompat.MessagingStyle, icon: Bitmap?, look: Look, quiet: Boolean) {
        val tag = chatId.ifEmpty { FRIENDS }
        val open = PendingIntent.getActivity(context, tag.hashCode(), Intent(context, MainActivity::class.java).setAction("open.$tag").putExtra(EXTRA_CHAT, tag).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, DMS).setSmallIcon(R.drawable.ic_stat_nook).setColor(tint(look.theme)).setContentTitle(title).setContentText(text).setStyle(style).setLargeIcon(icon).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(quiet).setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH)
        if (chatId.isNotEmpty()) {
            fun to(action: String, flags: Int) = PendingIntent.getBroadcast(context, "$action.$chatId".hashCode(), Intent(context, NotificationActions::class.java).setAction(action).setData("nook:$chatId".toUri()).putExtra(EXTRA_CHAT, chatId).putExtra(EXTRA_ACCOUNT, look.account), flags or PendingIntent.FLAG_UPDATE_CURRENT)
            // The reply has to be mutable so Android can put the typed text in it.
            val reply = NotificationCompat.Action.Builder(R.drawable.ic_stat_nook, "Reply", to(REPLY, if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
                .addRemoteInput(RemoteInput.Builder(KEY_TEXT).setLabel("Message").build()).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setShowsUserInterface(false).setAllowGeneratedReplies(false).build()
            val read = NotificationCompat.Action.Builder(R.drawable.ic_stat_nook, if (look.theme == "signal") "Mark as read" else "Mark as Read", to(READ, PendingIntent.FLAG_IMMUTABLE))
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()
            n.addAction(reply).addAction(read)
        }
        manager.notify(tag, 1, n.build())
    }

    // ---------- calls ----------
    /** Opens the app on the call. With [answer] that also picks up. */
    private fun toCall(c: Ongoing, look: Look, answer: Boolean): PendingIntent {
        val i = Intent(context, MainActivity::class.java).setAction(if (answer) ANSWER else "call").setData("nook:call/${c.id}".toUri()).putExtra(EXTRA_CALL, c.id).putExtra(EXTRA_ACCOUNT, look.account).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    private fun hangUp(c: Ongoing, look: Look) = PendingIntent.getBroadcast(context, 0, Intent(context, NotificationActions::class.java).setAction(HANG_UP).setData("nook:call/${c.id}".toUri()).putExtra(EXTRA_CALL, c.id).putExtra(EXTRA_ACCOUNT, look.account), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun caller(p: Person, icon: Bitmap?) = Sender.Builder().setName(p.shown).setKey(p.id).setImportant(true).apply { if (icon != null) setIcon(IconCompat.createWithBitmap(icon)) }.build()
    private fun base(channel: String, p: Person, text: String, icon: Bitmap?, look: Look) = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_stat_nook).setColor(tint(look.theme)).setContentTitle(p.shown).setContentText(text).setLargeIcon(icon).setCategory(NotificationCompat.CATEGORY_CALL).setOngoing(true).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

    /** Rings on top of whatever the phone is doing, on the lock screen too, until [quiet]. */
    @android.annotation.SuppressLint("MissingPermission")
    suspend fun ringing(p: Person, c: Ongoing, look: Look) {
        if (!allowed) return
        val icon = portrait(p); val open = toCall(c, look, false); val yes = toCall(c, look, true); val no = hangUp(c, look)
        val b = base(CALLS, p, "Incoming voice call", icon, look).setPriority(NotificationCompat.PRIORITY_MAX).setContentIntent(open).setFullScreenIntent(open, true)
        fun send(x: NotificationCompat.Builder) = manager.notify(RING_ID, x.build().apply { flags = flags or Notification.FLAG_INSISTENT })
        // Android refuses its own call look without the permission for full screen notifications. Plain buttons always work.
        runCatching { send(b.setStyle(NotificationCompat.CallStyle.forIncomingCall(caller(p, icon), no, yes))) }
            .onFailure { send(base(CALLS, p, "Incoming voice call", icon, look).setPriority(NotificationCompat.PRIORITY_MAX).setContentIntent(open).addAction(R.drawable.ic_stat_nook, "Decline", no).addAction(R.drawable.ic_stat_nook, "Answer", yes)) }
    }
    fun quiet() = manager.cancel(RING_ID)

    /** Stays for as long as you talk. */
    fun talking(p: Person, c: Ongoing, look: Look): Notification = base(TALKING, p, if (c.stage == Stage.LIVE) "On a call" else "Calling", null, look).setContentIntent(toCall(c, look, false)).setSilent(true)
        .apply { if (c.since > 0) setWhen(c.since).setShowWhen(true).setUsesChronometer(true) }
        .setStyle(NotificationCompat.CallStyle.forOngoingCall(caller(p, null), hangUp(c, look))).build()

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

/** Reply and Mark as read, without opening the app. */
class NotificationActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Notifier.HANG_UP) { (context.applicationContext as NookApp).graph.calls.hangUp(intent.getStringExtra(Notifier.EXTRA_CALL) ?: return); return }
        val chat = intent.getStringExtra(Notifier.EXTRA_CHAT) ?: return
        val account = intent.getStringExtra(Notifier.EXTRA_ACCOUNT) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_TEXT)?.toString()?.trim().orEmpty()
        val graph = (context.applicationContext as NookApp).graph
        val done = goAsync()
        graph.scope.launch { try { graph.fromNotification(intent.action.orEmpty(), chat, account, text) } finally { done?.finish() } }
    }
}
