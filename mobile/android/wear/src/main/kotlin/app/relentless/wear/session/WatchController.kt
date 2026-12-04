package app.relentless.wear.session

import app.relentless.wear.link.Ack
import app.relentless.wear.link.Op
import app.relentless.wear.link.Session
import app.relentless.wear.link.SessionItem
import app.relentless.wear.link.WatchSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the watch keeps what it hasn't heard back about, so nothing is lost (FR-WATCH-09). */
interface WatchStore {
    fun pending(): List<Op>
    fun setPending(ops: List<Op>)
    fun session(): SessionItem?
    fun setSession(item: SessionItem)
    fun rest(): RestRun?
    fun setRest(rest: RestRun?)
}

/** Sends one operation to the phone, if it can be reached; the controller sends it again if not. */
fun interface PhoneSender {
    fun send(op: Op)
}

/** What the screens show, and how many operations are still on the watch. */
data class WatchState(
    val view: WatchView,
    val settings: WatchSettings = WatchSettings(),
    val waiting: Int = 0,
)

/**
 * The watch's side of the session (SPEC §8.9). Each operation is saved in [store] before the screen
 * moves on, applied at once, and sent to the phone; it's sent again until the phone answers, and
 * dropped once the phone has applied it. The phone's session replaces the watch's, with operations
 * it hasn't seen yet put back on top.
 */
class WatchController(
    private val store: WatchStore,
    private val sender: PhoneSender,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var item: SessionItem? = store.session()
    private var pending: List<Op> = store.pending()
    private var rest: RestRun? = store.rest()

    private val _state = MutableStateFlow(build())
    val state: StateFlow<WatchState> = _state.asStateFlow()

    /** The phone's session arrived. */
    fun onSession(next: SessionItem) {
        item = next
        store.setSession(next)
        drop(next.applied.toSet())
    }

    /** The phone answered an operation: done, or turned down, so it isn't sent again. */
    fun onAck(ack: Ack) = drop(setOf(ack.id))

    /** Does [op] on the watch, and sends it to the phone. */
    fun act(op: Op) {
        pending = pending + op
        store.setPending(pending)
        val applied = SessionEngine.apply(_state.value.view, op)
        if (applied.rest != rest) {
            rest = applied.rest
            store.setRest(rest)
        }
        _state.value = _state.value.copy(view = applied, waiting = pending.size)
        sender.send(op)
    }

    /** Sends everything still waiting, in order: when the phone comes back, and now and then. */
    fun resend() = pending.forEach(sender::send)

    /** The rest ran out, or was skipped. */
    fun endRest() {
        rest = null
        store.setRest(null)
        _state.value = _state.value.copy(view = _state.value.view.copy(rest = null))
    }

    val session: Session? get() = _state.value.view.session

    private fun drop(ids: Set<String>) {
        if (ids.isNotEmpty()) {
            pending = pending.filterNot { it.id in ids }
            store.setPending(pending)
        }
        _state.value = build()
    }

    private fun build(): WatchState {
        val view = SessionEngine.rebuild(item?.session, pending, rest).let { v ->
            // The rest kept on the watch runs on, unless it has ended.
            if (v.rest != null && v.rest.endsAt <= now()) v.copy(rest = null) else v
        }
        return WatchState(view, item?.settings ?: WatchSettings(), pending.size)
    }
}
