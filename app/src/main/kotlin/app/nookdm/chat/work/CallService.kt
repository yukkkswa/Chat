package app.nookdm.chat.work

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import app.nookdm.chat.graph

/** Runs as long as a call does, so Android leaves the microphone on when you go to another app. */
class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val g = graph
        val c = g.calls.state.value?.takeIf { it.on }
        val p = c?.let { g.repo.friend(it.friend) }
        if (p == null) { stopSelf(); return START_NOT_STICKY }
        val note = g.notifier.talking(p, c, g.look())
        // Android only lets an open app claim the microphone, so a service that has it just changes its notification.
        if (held) { runCatching { getSystemService(NotificationManager::class.java).notify(Notifier.CALL_ID, note) }; return START_NOT_STICKY }
        try {
            ServiceCompat.startForeground(this, Notifier.CALL_ID, note, if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
            held = true
        } catch (e: Exception) { Log.w("Nook", "The call can't go on in the background", e); stopSelf() }
        return START_NOT_STICKY
    }

    override fun onDestroy() { held = false; super.onDestroy() }

    companion object {
        /** Whether a call may go on when the app isn't open. */
        @Volatile var held = false; private set
        /** Only works while the app is open. Asking again refreshes the notification. */
        fun start(context: Context) { runCatching { context.startService(Intent(context, CallService::class.java)) }.onFailure { Log.w("Nook", "No call service", it) } }
        fun stop(context: Context) { held = false; context.stopService(Intent(context, CallService::class.java)) }
    }
}
