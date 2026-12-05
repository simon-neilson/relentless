package app.relentless

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import io.flutter.embedding.android.FlutterFragmentActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

// A FragmentActivity, because the biometric prompt (local_auth) and Health Connect's
// permission screen both need one.
class MainActivity : FlutterFragmentActivity() {
    private var watchLink: WatchLink? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        // The link to the watch app (WatchLink.kt, SPEC §8.9).
        watchLink = WatchLink(applicationContext, flutterEngine.dartExecutor.binaryMessenger).also { it.start() }

        // Opens Health Connect's own settings, where you choose what Samsung Health shares
        // (SETUP.md §4). The health plugin has no call for this.
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "app.relentless/health_connect")
            .setMethodCallHandler { call, result ->
                if (call.method != "openSettings") {
                    result.notImplemented()
                    return@setMethodCallHandler
                }
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    "android.health.connect.action.HEALTH_HOME_SETTINGS"
                } else {
                    "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"
                }
                try {
                    startActivity(Intent(action))
                    result.success(true)
                } catch (e: ActivityNotFoundException) {
                    result.success(false)
                }
            }

        // Body photos (secure_window.dart): while one is on screen, screenshots and the
        // recent-apps preview show nothing (FR-PHOTO-09).
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "app.relentless/secure_window")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "secure" -> {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        result.success(true)
                    }
                    "plain" -> {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        result.success(true)
                    }
                    else -> result.notImplemented()
                }
            }

        // The phone's record of time in the apps a person names (app_usage.dart).
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "app.relentless/app_usage")
            .setMethodCallHandler(AppUsage(applicationContext))

        // Plays the rest timer's buzz pattern (rest_alerts.dart). The haptic
        // engine Flutter has can't play a pattern, and its ticks are faint.
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "app.relentless/vibrate")
            .setMethodCallHandler { call, result ->
                if (call.method != "buzz") {
                    result.notImplemented()
                    return@setMethodCallHandler
                }
                val timings = call.argument<List<Number>>("timings")
                    ?.map { it.toLong() }?.toLongArray()
                result.success(timings != null && buzz(timings))
            }
    }

    override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
        watchLink?.stop()
        watchLink = null
        super.cleanUpFlutterEngine(flutterEngine)
    }

    private fun buzz(timings: LongArray): Boolean {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || !vibrator.hasVibrator() || timings.isEmpty()) return false
        // Full strength on the "on" parts (odd places), where the phone allows it.
        val effect = if (vibrator.hasAmplitudeControl()) {
            val amplitudes = IntArray(timings.size) { if (it % 2 == 1) 255 else 0 }
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }
        // As an alarm, so it isn't dropped when touch vibration is off.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(
                effect,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
        }
        return true
    }
}
