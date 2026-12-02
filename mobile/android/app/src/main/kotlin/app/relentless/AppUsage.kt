package app.relentless

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/**
 * The phone's own record of time in the apps a person names (SPEC FR-SRC-06, app_usage.dart).
 * Only the packages asked for are read, never the rest of the phone's screen time, and only when
 * and how long each was in front: never what was done in it.
 */
class AppUsage(private val context: Context) : MethodChannel.MethodCallHandler {

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "hasAccess" -> result.success(hasAccess())
            "openSettings" -> result.success(openSettings())
            "apps" -> result.success(apps())
            "runs" -> {
                val packages = call.argument<List<String>>("packages")?.toSet()
                val from = call.argument<Number>("from")?.toLong()
                val to = call.argument<Number>("to")?.toLong()
                val gap = call.argument<Number>("gapMillis")?.toLong() ?: 0L
                if (packages == null || from == null || to == null || !hasAccess()) {
                    result.success(emptyList<Map<String, Any>>())
                } else {
                    result.success(runs(packages, from, to, gap))
                }
            }
            else -> result.notImplemented()
        }
    }

    private fun hasAccess(): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun openSettings(): Boolean = try {
        context.startActivity(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    /** The apps with a launcher icon, to choose from: their package and name. */
    private fun apps(): List<Map<String, String>> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != context.packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
            .map { mapOf("package" to it.first, "name" to it.second) }
    }

    /**
     * Each named app's runs in front between [from] and [to], in milliseconds. Runs closer together
     * than [gap] are one. A run that began before [from] is left out, because an earlier read had
     * it whole; one still going at [to] ends there and grows on the next read.
     */
    private fun runs(packages: Set<String>, from: Long, to: Long, gap: Long): List<Map<String, Any>> {
        val usage = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usage.queryEvents(from, to)
        val event = UsageEvents.Event()
        val open = HashMap<String, Long>()
        val runs = HashMap<String, MutableList<LongArray>>()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg !in packages) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED ->
                    if (!open.containsKey(pkg)) open[pkg] = event.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    // With no start, it was already in front when the window began: an earlier
                    // read had that run whole.
                    val start = open.remove(pkg)
                    if (start != null) add(runs, pkg, start, event.timeStamp, gap)
                }
            }
        }
        open.forEach { (pkg, start) -> add(runs, pkg, start, to, gap) }
        return runs.flatMap { (pkg, list) ->
            list.map { mapOf("package" to pkg, "start" to it[0], "end" to it[1]) }
        }
    }

    private fun add(runs: HashMap<String, MutableList<LongArray>>, pkg: String, start: Long, end: Long, gap: Long) {
        if (end <= start) return
        val list = runs.getOrPut(pkg) { mutableListOf() }
        val last = list.lastOrNull()
        if (last != null && start - last[1] <= gap) {
            last[1] = maxOf(last[1], end)
        } else {
            list.add(longArrayOf(start, end))
        }
    }
}
