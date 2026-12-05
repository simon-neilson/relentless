package app.relentless

import android.content.Context
import android.os.Build
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/**
 * The phone's side of the link to the watch app (SPEC §8.9), over Wear OS's Data Layer.
 *
 * - The watch's operations arrive as messages and go to Dart (watch_link.dart), which applies
 *   them through the live session's own code and answers each; the answer goes back to the watch
 *   that sent it. With the link off, Dart doesn't answer, and the watch keeps the operation.
 * - Dart sends the session whenever the phone's view of it changes, and it's kept as one data
 *   item the watch reads.
 *
 * The paths and the JSON are the watch's `Protocol` (mobile/android/wear). Nothing about the
 * watch itself, such as its name, is read or kept.
 */
class WatchLink(private val context: Context, messenger: BinaryMessenger) :
    MessageClient.OnMessageReceivedListener, MethodChannel.MethodCallHandler {

    private val channel = MethodChannel(messenger, "app.relentless/watch")

    fun start() {
        channel.setMethodCallHandler(this)
        Wearable.getMessageClient(context).addListener(this)
        listening = true
        WatchWakeService.clear(context)
    }

    fun stop() {
        listening = false
        Wearable.getMessageClient(context).removeListener(this)
        channel.setMethodCallHandler(null)
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "session" -> session(call, result)
            "status" -> status(result)
            else -> result.notImplemented()
        }
    }

    /**
     * Settings → Watch (FR-WATCH-11): whether a watch is connected, whether the app is on it and in
     * reach, and its version beside the phone's. Never the watch's name.
     */
    private fun status(result: MethodChannel.Result) {
        val nodes = Wearable.getNodeClient(context).connectedNodes
        val capability = Wearable.getCapabilityClient(context).getCapability(CAPABILITY, CapabilityClient.FILTER_ALL)
        val items = Wearable.getDataClient(context).dataItems
        Tasks.whenAllComplete(nodes, capability, items).addOnCompleteListener {
            val connected = if (nodes.isSuccessful) nodes.result.map { it.id }.toSet() else emptySet()
            val withApp = if (capability.isSuccessful) capability.result.nodes.map { it.id }.toSet() else emptySet()
            var watchVersion: Long? = null
            if (items.isSuccessful) {
                items.result.forEach { item ->
                    if (item.uri.path == WATCH_PATH) {
                        val version = DataMapItem.fromDataItem(item).dataMap.getLong("version", 0)
                        if (version > 0) watchVersion = maxOf(watchVersion ?: 0L, version)
                    }
                }
                items.result.release()
            }
            val phoneVersion = runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
            }.getOrNull()
            result.success(
                mapOf(
                    "paired" to connected.isNotEmpty(),
                    "installed" to withApp.isNotEmpty(),
                    "reachable" to withApp.any { it in connected },
                    "watchVersion" to watchVersion,
                    "phoneVersion" to phoneVersion,
                ),
            )
        }
    }

    private fun session(call: MethodCall, result: MethodChannel.Result) {
        val json = call.arguments as? String
        if (json == null) {
            result.error("bad-session", "The session must be JSON text.", null)
            return
        }
        val request = PutDataMapRequest.create(SESSION_PATH).apply {
            dataMap.putString("json", json)
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request)
            .addOnSuccessListener { result.success(null) }
            // No watch app or no Wear OS on this phone: nothing to send to.
            .addOnFailureListener { result.success(null) }
    }

    // On the main thread, where the channel must be used.
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != OP_PATH) return
        val node = event.sourceNodeId
        channel.invokeMethod(
            "op",
            String(event.data, Charsets.UTF_8),
            object : MethodChannel.Result {
                override fun success(answer: Any?) {
                    val ack = answer as? String ?: return
                    Wearable.getMessageClient(context)
                        .sendMessage(node, ACK_PATH, ack.toByteArray(Charsets.UTF_8))
                        .addOnFailureListener { Log.i(TAG, "The watch's answer wasn't sent; it asks again.") }
                }

                override fun error(code: String, message: String?, details: Any?) {}

                override fun notImplemented() {}
            },
        )
    }

    companion object {
        /**
         * Whether the app is open to hear the watch; when it isn't, WatchWakeService asks for it
         * to be opened.
         */
        @Volatile
        var listening = false
            private set

        private const val TAG = "WatchLink"
        private const val SESSION_PATH = "/relentless/session"
        private const val OP_PATH = "/relentless/op"
        private const val ACK_PATH = "/relentless/ack"
        private const val WATCH_PATH = "/relentless/watch"

        /** What the watch app says it is (its res/values/wear.xml), so the phone can find it. */
        private const val CAPABILITY = "relentless_watch"
    }
}
