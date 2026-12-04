package app.relentless.wear.ongoing

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import app.relentless.wear.MainActivity
import app.relentless.wear.R
import app.relentless.wear.link.PrefsWatchStore
import app.relentless.wear.session.SessionEngine
import app.relentless.wear.session.WatchView
import app.relentless.wear.tile.TileShows

/**
 * The running session on the watch face, as an ongoing activity (FR-WATCH-10): the rest left,
 * counting down, or the set up next, and one tap goes back to it. Worked out from what the watch
 * keeps, as the tile is, so it's right whether the app is open or not. While a session is
 * recorded, it is the recording's notification too ([app.relentless.wear.health.RecordingService]).
 */
object OngoingSession {
    const val NOTIFICATION = 1
    private const val CHANNEL = "session"
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    /** What the watch face shows for [view], or null when no session runs. */
    fun shows(view: WatchView, now: Long): TileShows? {
        if (view.session == null || view.finished) return null
        return TileShows.of(view, null, now)
    }

    /** Shows the running session on the watch face, or takes it away when none runs. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        handler.removeCallbacksAndMessages(null)
        val now = System.currentTimeMillis()
        val view = current(app)
        val shows = shows(view, now)
        val manager = NotificationManagerCompat.from(app)
        if (shows == null) {
            manager.cancel(NOTIFICATION)
            return
        }
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed && manager.areNotificationsEnabled()) {
            runCatching { manager.notify(NOTIFICATION, notification(app, view, shows, now)) }
        }
        // When the rest ends, the set up next shows.
        if (shows is TileShows.Rest) handler.postDelayed({ refresh(app) }, shows.endsAt - now + 500)
    }

    /** The notification for the running session, for the recording to carry too. */
    fun notification(context: Context): Notification {
        val now = System.currentTimeMillis()
        val view = current(context)
        return notification(context, view, shows(view, now), now)
    }

    private fun current(context: Context): WatchView {
        val store = PrefsWatchStore(context)
        return SessionEngine.rebuild(store.session()?.session, store.pending(), store.rest())
    }

    private fun notification(context: Context, view: WatchView, shows: TileShows?, now: Long): Notification {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.recording_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = view.session?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.recording_title)
        val line = line(context, shows)
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(line)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
        OngoingActivity.Builder(context, NOTIFICATION, builder)
            .setStaticIcon(R.drawable.ic_launcher_monochrome)
            .setTouchIntent(open)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setTitle(title)
            .setStatus(status(context, shows, line, now))
            .build()
            .apply(context)
        return builder.build()
    }

    /** The line under the session's name: "Rest · up next: Press · set 2", or the set up next. */
    private fun line(context: Context, shows: TileShows?): String = when (shows) {
        is TileShows.Rest -> listOfNotNull(
            context.getString(R.string.tile_rest),
            shows.upNext?.let { context.getString(R.string.up_next, it) },
        ).joinToString(" · ")
        is TileShows.UpNext -> context.getString(R.string.up_next_set, shows.exercise, shows.setNo)
        else -> context.getString(R.string.recording_title)
    }

    private fun status(context: Context, shows: TileShows?, line: String, now: Long): Status {
        if (shows !is TileShows.Rest) return Status.Builder().addTemplate(line).build()
        // The rest counts down on the watch face, on the clock since boot that it keeps.
        val endsAt = SystemClock.elapsedRealtime() + (shows.endsAt - now)
        return Status.Builder()
            .addTemplate("#rest# #left#")
            .addPart("rest", Status.TextPart(context.getString(R.string.tile_rest)))
            .addPart("left", Status.TimerPart(endsAt))
            .build()
    }
}
