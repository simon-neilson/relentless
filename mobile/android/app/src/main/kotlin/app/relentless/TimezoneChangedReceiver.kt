package app.relentless

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.flutter.FlutterInjector
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.dart.DartExecutor
import io.flutter.plugin.common.MethodChannel

/**
 * Sets the reminders again when the phone changes timezone (SPEC §4.11).
 *
 * An alarm is an instant, and the notifications plugin repeats it in the timezone it was set in.
 * Without this, a 7:00 am reminder set in Sydney would keep arriving at 7:00 am Sydney time
 * after a flight to Perth, until the app was next opened.
 *
 * The scheduling lives in Dart, so this starts a Flutter engine with no screen, runs
 * `remindersBackground` (lib/main.dart) in it, and shuts it down when Dart says it's done.
 */
class TimezoneChangedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIMEZONE_CHANGED) return

        val pending = goAsync()
        val main = Handler(Looper.getMainLooper())
        var engine: FlutterEngine? = null
        var finished = false

        fun finish() {
            if (finished) return
            finished = true
            main.removeCallbacksAndMessages(null)
            try {
                engine?.destroy()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Couldn't shut the engine down: ${e.javaClass.simpleName}")
            }
            pending.finish()
        }

        try {
            val app = context.applicationContext
            val loader = FlutterInjector.instance().flutterLoader()
            loader.startInitialization(app)
            loader.ensureInitializationCompleteAsync(app, null, main) {
                if (finished) return@ensureInitializationCompleteAsync
                try {
                    val started = FlutterEngine(app)
                    engine = started
                    MethodChannel(started.dartExecutor.binaryMessenger, CHANNEL)
                        .setMethodCallHandler { call, result ->
                            if (call.method == "done") {
                                result.success(null)
                                // Not from inside the engine's own call.
                                main.post { finish() }
                            } else {
                                result.notImplemented()
                            }
                        }
                    started.dartExecutor.executeDartEntrypoint(
                        DartExecutor.DartEntrypoint(loader.findAppBundlePath(), ENTRYPOINT),
                    )
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Couldn't reschedule reminders: ${e.javaClass.simpleName}")
                    finish()
                }
            }
            // A broadcast receiver gets about ten seconds. The app reschedules when it's next
            // opened anyway, so giving up here loses nothing for good.
            main.postDelayed({ finish() }, TIMEOUT_MS)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't reschedule reminders: ${e.javaClass.simpleName}")
            finish()
        }
    }

    private companion object {
        const val TAG = "Reminders"
        const val CHANNEL = "app.relentless/reminders_background"
        const val ENTRYPOINT = "remindersBackground"
        const val TIMEOUT_MS = 8_000L
    }
}
