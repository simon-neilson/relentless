package app.relentless

import android.content.Context
import android.util.Log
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
    }

    fun stop() {
        Wearable.getMessageClient(context).removeListener(this)
        channel.setMethodCallHandler(null)
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        if (call.method != "session") {
            result.notImplemented()
            return
        }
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

    private companion object {
        const val TAG = "WatchLink"
        const val SESSION_PATH = "/relentless/session"
        const val OP_PATH = "/relentless/op"
        const val ACK_PATH = "/relentless/ack"
    }
}
