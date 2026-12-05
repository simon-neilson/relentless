package app.relentless.wear.link

import android.util.Log
import app.relentless.wear.ongoing.OngoingSession
import app.relentless.wear.tile.SessionTile
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/**
 * The phone's session item while the app isn't open (FR-WATCH-10): it's kept, so the tile and the
 * watch face show the next session or the set up next without the app having to run first.
 */
class PhoneListenerService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        val store = PrefsWatchStore(this)
        var changed = false
        events.forEach { event ->
            if (event.type != DataEvent.TYPE_CHANGED || event.dataItem.uri.path != Protocol.SESSION_PATH) return@forEach
            val text = DataMapItem.fromDataItem(event.dataItem).dataMap.getString("json") ?: return@forEach
            runCatching { Protocol.json.decodeFromString(SessionItem.serializer(), text) }
                .onSuccess {
                    store.setSession(it)
                    // What the phone has done is no longer waiting.
                    store.setPending(store.pending().filter { op -> op.id !in it.applied })
                    changed = true
                }
                .onFailure { Log.i(TAG, "The phone's session wasn't understood.") }
        }
        if (changed) {
            SessionTile.refresh(this)
            OngoingSession.refresh(this)
        }
    }

    private companion object {
        const val TAG = "PhoneListener"
    }
}
