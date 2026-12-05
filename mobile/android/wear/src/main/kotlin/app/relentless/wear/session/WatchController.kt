package app.relentless.wear.session

import app.relentless.wear.link.Ack
import app.relentless.wear.link.Op
import app.relentless.wear.link.Session
import app.relentless.wear.link.SessionItem
import app.relentless.wear.link.StartList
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

/** The watch app is too old to use, and needs updating (FR-UPD-06). */
const val UPDATE_WATCH = "watch"

/** The phone's app is too old to use, and needs updating (FR-UPD-06). */
const val UPDATE_PHONE = "phone"

/** Sends one operation to the phone, if it can be reached; the controller sends it again if not. */
fun interface PhoneSender {
    fun send(op: Op)
}

/** What the screens show, and how many operations are still on the watch. */
data class WatchState(
    val view: WatchView,
    val settings: WatchSettings = WatchSettings(),
    val waiting: Int = 0,
    /** What can be started from the watch while nothing runs (FR-WATCH-02). */
    val start: StartList? = null,
    /** The phone couldn't start the session asked for: it's started on the phone instead. */
    val startFailed: Boolean = false,
    /** "watch" or "phone": which needs updating before anything can start (FR-UPD-06). */
    val update: String? = null,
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

    /** The session finished on the watch, shown until it's closed or another starts. */
    private var finished: Session? = null
    private var startFailed = false

    private val _state = MutableStateFlow(build())
    val state: StateFlow<WatchState> = _state.asStateFlow()

    /** The phone's session arrived. */
    fun onSession(next: SessionItem) {
        item = next
        store.setSession(next)
        drop(next.applied.toSet())
    }

    /** The phone answered an operation: done, or turned down, so it isn't sent again. */
    fun onAck(ack: Ack) {
        if (ack.problem != null && pending.any { it.id == ack.id && it is Op.Start }) startFailed = true
        drop(setOf(ack.id))
    }

    /** Does [op] on the watch, and sends it to the phone. */
    fun act(op: Op) {
        if (op is Op.Finish) finished = _state.value.view.session
        if (op is Op.Discard) finished = null
        if (op is Op.Start) {
            finished = null
            startFailed = false
        }
        pending = pending + op
        store.setPending(pending)
        val applied = SessionEngine.apply(_state.value.view, op)
        if (applied.rest != rest) {
            rest = applied.rest
            store.setRest(rest)
        }
        _state.value = _state.value.copy(view = applied, waiting = pending.size, startFailed = startFailed)
        sender.send(op)
    }

    /**
     * The person gave up waiting for the phone to start a session (FR-WATCH-02): it isn't asked
     * for again. Should the phone have started it already, its session still arrives and shows.
     */
    fun cancelStart() {
        if (pending.none { it is Op.Start }) return
        drop(pending.filter { it is Op.Start }.map { it.id }.toSet())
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

    /** The finished session's summary was closed. */
    fun closeFinished() {
        finished = null
        _state.value = build()
    }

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
        val running = item?.session
        if (running != null && running.id != finished?.id) finished = null
        val shown = finished?.takeIf { view.session == null && !view.starting }
            ?.let { view.copy(session = it, finished = true, at = null, rest = null) }
            ?: view
        return WatchState(
            shown,
            item?.settings ?: WatchSettings(),
            pending.size,
            item?.start,
            startFailed,
            item?.update?.takeIf { it == UPDATE_WATCH || it == UPDATE_PHONE },
        )
    }
}
