package app.relentless.wear.link

import android.content.Context
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import app.relentless.wear.session.PhoneSender
import app.relentless.wear.session.WatchController
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/**
 * The watch's side of the Data Layer (SPEC §8.9): the phone's session item comes in, operations go
 * out as messages, and the phone's answers come back. Whether a phone is in reach is told to
 * [onReach]; the watch never reads or keeps the phone's name.
 */
class DataLayerPhone(
    private val context: Context,
    private val onReach: (Boolean) -> Unit,
) : PhoneSender, DataClient.OnDataChangedListener, MessageClient.OnMessageReceivedListener {

    lateinit var controller: WatchController

    private val data get() = Wearable.getDataClient(context)
    private val messages get() = Wearable.getMessageClient(context)

    fun start() {
        data.addListener(this)
        messages.addListener(this)
        // The session as the phone last left it.
        data.dataItems.addOnSuccessListener { items ->
            items.forEach { if (it.uri.path == Protocol.SESSION_PATH) read(DataMapItem.fromDataItem(it)) }
            items.release()
        }
        checkReach()
        announce()
    }

    /** Tells the phone this watch app's version, for Settings → Watch (FR-WATCH-11). */
    private fun announce() {
        val version = runCatching {
            PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
        }.getOrNull() ?: return
        val request = PutDataMapRequest.create(Protocol.WATCH_PATH).apply {
            dataMap.putInt("v", Protocol.VERSION)
            dataMap.putLong("version", version)
        }.asPutDataRequest()
        data.putDataItem(request)
    }

    fun stop() {
        data.removeListener(this)
        messages.removeListener(this)
    }

    /** Whether the phone can be reached now; sends what's waiting when it can. */
    fun checkReach() {
        Wearable.getNodeClient(context).connectedNodes
            .addOnSuccessListener { nodes ->
                onReach(nodes.isNotEmpty())
                if (nodes.isNotEmpty()) controller.resend()
            }
            .addOnFailureListener { onReach(false) }
    }

    override fun send(op: Op) {
        val bytes = Protocol.json.encodeToString(Op.serializer(), op).toByteArray(Charsets.UTF_8)
        Wearable.getNodeClient(context).connectedNodes
            .addOnSuccessListener { nodes ->
                onReach(nodes.isNotEmpty())
                nodes.forEach { messages.sendMessage(it.id, Protocol.OP_PATH, bytes) }
            }
            // Kept, and sent again when the phone is back (FR-WATCH-09).
            .addOnFailureListener { onReach(false) }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { event ->
            if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path == Protocol.SESSION_PATH) {
                read(DataMapItem.fromDataItem(event.dataItem))
            }
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != Protocol.ACK_PATH) return
        runCatching { Protocol.json.decodeFromString(Ack.serializer(), String(event.data, Charsets.UTF_8)) }
            .onSuccess(controller::onAck)
            .onFailure { Log.i(TAG, "An answer from the phone wasn't understood.") }
    }

    private fun read(item: DataMapItem) {
        val text = item.dataMap.getString("json") ?: return
        runCatching { Protocol.json.decodeFromString(SessionItem.serializer(), text) }
            .onSuccess(controller::onSession)
            .onFailure { Log.i(TAG, "The phone's session wasn't understood.") }
    }

    private companion object {
        const val TAG = "PhoneLink"
    }
}
