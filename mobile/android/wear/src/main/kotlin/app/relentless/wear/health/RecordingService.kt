package app.relentless.wear.health

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import app.relentless.wear.ongoing.OngoingSession

/**
 * Keeps the watch app running while a session is recorded (FR-WATCH-08), so the heart rate goes on
 * between sets with the screen off. Its notification is the session's ongoing activity, which
 * takes you back to it.
 */
class RecordingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The running session's ongoing activity (FR-WATCH-10) is this service's notification too.
        val notification = OngoingSession.notification(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        } else {
            0
        }
        ServiceCompat.startForeground(this, OngoingSession.NOTIFICATION, notification, type)
        return START_NOT_STICKY
    }

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, RecordingService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RecordingService::class.java))
        }
    }
}
