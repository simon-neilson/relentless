package app.relentless.wear.health

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * What the watch app needs from the workout it records while a session runs (FR-WATCH-08): an
 * interface, so the session's actions can be tested without Health Services.
 */
interface WorkoutRecorder {
    /** The latest heart rate while a session is recorded. */
    val heartRate: StateFlow<Int?>

    /** Whether a session is recorded, or was decided against. */
    val active: Boolean

    fun handles(sessionId: String): Boolean

    /** Whether another app is recording a workout now. */
    suspend fun otherWorkout(): Boolean

    /** Decides against recording [sessionId]. */
    fun skip(sessionId: String)

    suspend fun start(sessionId: String, lifting: Boolean)

    /** A set began at [at]: the end of the rest before it. */
    fun setBegins(at: Long)

    /** A set was done at [at]: its heart rate since it began, if recorded. */
    fun setDone(at: Long): Heart?

    /** Ends the recording: what it measured over the session. */
    suspend fun finish(): Worn?

    /** Ends the recording with nothing kept. */
    suspend fun stop()
}

/** The watch's own Health Services, through [Recorder]. */
class HealthServicesRecorder(private val context: Context) : WorkoutRecorder {
    override val heartRate: StateFlow<Int?> get() = Recorder.heartRate
    override val active: Boolean get() = Recorder.active

    override fun handles(sessionId: String) = Recorder.handles(sessionId)

    override suspend fun otherWorkout() = Recorder.otherWorkout(context)

    override fun skip(sessionId: String) = Recorder.skip(sessionId)

    override suspend fun start(sessionId: String, lifting: Boolean) = Recorder.start(context, sessionId, lifting)

    override fun setBegins(at: Long) = Recorder.setBegins(at)

    override fun setDone(at: Long): Heart? = Recorder.setDone(at)

    override suspend fun finish(): Worn? = Recorder.finish(context)

    override suspend fun stop() = Recorder.stop(context)
}
