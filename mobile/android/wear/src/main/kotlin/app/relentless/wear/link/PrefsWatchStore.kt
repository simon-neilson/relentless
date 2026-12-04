package app.relentless.wear.link

import android.content.Context
import app.relentless.wear.session.RestRun
import app.relentless.wear.session.WatchStore
import kotlinx.serialization.builtins.ListSerializer

/**
 * The watch's store, in its own preferences: written before the screen moves on, so a set tapped
 * is kept through a restart until the phone has it (FR-WATCH-09). The session holds set figures,
 * so it stays on the watch, in the app's private storage, and goes when the session ends.
 */
class PrefsWatchStore(context: Context) : WatchStore {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val json = Protocol.json
    private val ops = ListSerializer(Op.serializer())

    override fun pending(): List<Op> =
        prefs.getString(PENDING, null)?.let { runCatching { json.decodeFromString(ops, it) }.getOrNull() }.orEmpty()

    override fun setPending(ops: List<Op>) {
        prefs.edit().putString(PENDING, json.encodeToString(this.ops, ops)).commit()
    }

    override fun session(): SessionItem? =
        prefs.getString(SESSION, null)?.let { runCatching { json.decodeFromString(SessionItem.serializer(), it) }.getOrNull() }

    override fun setSession(item: SessionItem) {
        prefs.edit().putString(SESSION, json.encodeToString(SessionItem.serializer(), item)).apply()
    }

    override fun rest(): RestRun? {
        val entry = prefs.getString(REST_ENTRY, null) ?: return null
        return RestRun(entry, prefs.getInt(REST_SET, 0), prefs.getInt(REST_SECONDS, 0), prefs.getLong(REST_STARTED, 0))
    }

    override fun setRest(rest: RestRun?) {
        val edit = prefs.edit()
        if (rest == null) {
            edit.remove(REST_ENTRY)
        } else {
            edit.putString(REST_ENTRY, rest.entryId)
                .putInt(REST_SET, rest.setNo)
                .putInt(REST_SECONDS, rest.seconds)
                .putLong(REST_STARTED, rest.startedAt)
        }
        edit.apply()
    }

    private companion object {
        const val PENDING = "pending"
        const val SESSION = "session"
        const val REST_ENTRY = "rest.entry"
        const val REST_SET = "rest.set"
        const val REST_SECONDS = "rest.seconds"
        const val REST_STARTED = "rest.started"
    }
}
