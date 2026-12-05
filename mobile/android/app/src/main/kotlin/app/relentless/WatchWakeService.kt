package app.relentless

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONObject

/**
 * The watch asked to start a session while Relentless isn't open on the phone (FR-WATCH-02).
 *
 * The watch's operations are applied by the app itself (WatchLink.kt), which only hears them while
 * it's open, and the phone can't open the app from the background. So the phone says so with a
 * notification: a tap opens the app, and the watch's start, which it keeps sending, goes through.
 * Only a start gets one: the watch keeps sets and the rest until the phone has them (FR-WATCH-09).
 */
class WatchWakeService : WearableListenerService() {

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != OP_PATH || WatchLink.listening) return
        val op = runCatching { JSONObject(String(event.data, Charsets.UTF_8)).optString("op") }.getOrNull()
        if (op == "start") notifyStart(this)
    }

    companion object {
        private const val OP_PATH = "/relentless/op"
        private const val CHANNEL = "watch"
        private const val NOTIFICATION_ID = 7301

        private fun notifyStart(context: Context) {
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.watch_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = context.getString(R.string.watch_channel_body)
                },
            )
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.watch_start_title))
                .setContentText(context.getString(R.string.watch_start_body))
                .setContentIntent(open)
                .setAutoCancel(true)
                // The watch sends its start again every few seconds: one alert is enough.
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(TIMEOUT_MILLIS)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        }

        /** Takes the notification away once the app is open and hears the watch itself. */
        fun clear(context: Context) {
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }

        private const val TIMEOUT_MILLIS = 5 * 60_000L
    }
}
