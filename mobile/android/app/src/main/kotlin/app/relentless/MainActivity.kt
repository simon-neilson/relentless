package app.relentless

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import io.flutter.embedding.android.FlutterFragmentActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

// A FragmentActivity, because the biometric prompt (local_auth) and Health Connect's
// permission screen both need one.
class MainActivity : FlutterFragmentActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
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
    }
}
