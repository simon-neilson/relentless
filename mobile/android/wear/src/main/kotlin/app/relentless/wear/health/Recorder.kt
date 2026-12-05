package app.relentless.wear.health

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.health.services.client.ExerciseClient
import androidx.health.services.client.ExerciseUpdateCallback
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.ExerciseConfig
import androidx.health.services.client.data.ExerciseLapSummary
import androidx.health.services.client.data.ExerciseTrackedStatus
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.ExerciseUpdate
import androidx.health.services.client.endExercise
import androidx.health.services.client.getCapabilities
import androidx.health.services.client.getCurrentExerciseInfo
import androidx.health.services.client.startExercise
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the watch measured over a session (FR-WATCH-08); each null when it measured none. */
data class Worn(val kcal: Int?, val heart: Heart?)

// ExerciseTrackedStatus's constants are public, but lint reads their companion as restricted.
/**
 * Records a session that burns energy as a workout on the watch, through Health Services, for its
 * heart rate every second and its burn (FR-WATCH-08). One at a time, for the whole app: a
 * foreground service ([RecordingService]) keeps it running between sets with the screen off.
 *
 * The burn is the watch's total for the session. The phone sends it to the server as one more
 * device's measure, compared with the others and never added to them (FR-TRN-14).
 */
@SuppressLint("RestrictedApi")
object Recorder {
    private const val TAG = "Recorder"

    private val rates = HeartRates()
    private var kcal: Double? = null
    private var stats: Heart? = null

    /** The session being recorded, or the one it was decided not to record. */
    private var handled: String? = null
    private var recording = false

    /** Where the set now open began: the end of the rest before it (FR-WATCH-08). */
    private var setFrom: Long? = null

    private val _heartRate = MutableStateFlow<Int?>(null)

    /** The latest heart rate while a session is recorded. */
    val heartRate: StateFlow<Int?> = _heartRate.asStateFlow()

    /** Whether a session is recorded, or was decided against. */
    val active: Boolean get() = recording || handled != null

    /** Whether [sessionId] is recorded, or was decided against, so nothing more is asked. */
    fun handles(sessionId: String) = handled == sessionId

    /** Whether another app is recording a workout now (FR-WATCH-08). */
    suspend fun otherWorkout(context: Context): Boolean = runCatching {
        client(context).getCurrentExerciseInfo().exerciseTrackedStatus == ExerciseTrackedStatus.OTHER_APP_IN_PROGRESS
    }.getOrDefault(false)

    /** [sessionId] goes without heart rate: no permission, the setting off, or another app's workout kept. */
    fun skip(sessionId: String) {
        handled = sessionId
    }

    /**
     * Starts recording [sessionId], or carries on with the workout this app started before it was
     * closed. [lifting] picks strength training over a general workout.
     */
    suspend fun start(context: Context, sessionId: String, lifting: Boolean) {
        if (handled == sessionId && recording) return
        handled = sessionId
        val app = context.applicationContext
        val client = client(app)
        try {
            client.setUpdateCallback(ContextCompat.getMainExecutor(app), callback)
            val ours = client.getCurrentExerciseInfo().exerciseTrackedStatus ==
                ExerciseTrackedStatus.OWNED_EXERCISE_IN_PROGRESS
            if (!ours) {
                reset()
                val capabilities = client.getCapabilities()
                val supported = capabilities.supportedExerciseTypes
                val type = if (lifting && ExerciseType.STRENGTH_TRAINING in supported) {
                    ExerciseType.STRENGTH_TRAINING
                } else {
                    ExerciseType.WORKOUT
                }
                val wanted = setOf(DataType.HEART_RATE_BPM, DataType.HEART_RATE_BPM_STATS, DataType.CALORIES_TOTAL)
                val types = wanted.intersect(capabilities.getExerciseTypeCapabilities(type).supportedDataTypes)
                client.startExercise(
                    ExerciseConfig.Builder(type)
                        .setDataTypes(types)
                        .setIsAutoPauseAndResumeEnabled(false)
                        .setIsGpsEnabled(false)
                        .build(),
                )
            }
            recording = true
            RecordingService.start(app)
        } catch (e: Exception) {
            // No heart rate this session, but the sets carry on as ever.
            Log.w(TAG, "Not recording: ${e.javaClass.simpleName}")
            recording = false
        }
    }

    /** The rest before the next set ended at [at]: that set's heart rate counts from here. */
    fun setBegins(at: Long) {
        setFrom = at
    }

    /** The heart rate over the set done at [at]; the next set counts from here until its rest ends. */
    fun setDone(at: Long): Heart? {
        if (!recording) return null
        val heart = rates.over(setFrom, at)
        setFrom = at
        return heart
    }

    /** Ends the workout, with what it measured. */
    suspend fun finish(context: Context): Worn? {
        if (!recording) return null
        val worn = Worn(kcal?.roundToInt(), rates.session() ?: stats)
        stop(context)
        return worn
    }

    /** Ends the workout without keeping anything: the session went. */
    suspend fun stop(context: Context) {
        val app = context.applicationContext
        if (recording) {
            runCatching { client(app).endExercise() }
                .onFailure { Log.w(TAG, "Not ended: ${it.javaClass.simpleName}") }
        }
        recording = false
        handled = null
        reset()
        RecordingService.stop(app)
    }

    private fun reset() {
        rates.clear()
        kcal = null
        stats = null
        setFrom = null
        _heartRate.value = null
    }

    private fun client(context: Context): ExerciseClient = HealthServices.getClient(context).exerciseClient

    private val callback = object : ExerciseUpdateCallback {
        override fun onExerciseUpdateReceived(update: ExerciseUpdate) {
            val metrics = update.latestMetrics
            // Readings carry the time since the watch started; this is when that was.
            val boot = Instant.ofEpochMilli(System.currentTimeMillis() - SystemClock.elapsedRealtime())
            metrics.getData(DataType.HEART_RATE_BPM).forEach { point ->
                rates.add(point.getTimeInstant(boot).toEpochMilli(), point.value)
            }
            metrics.getData(DataType.CALORIES_TOTAL)?.let { kcal = it.total }
            metrics.getData(DataType.HEART_RATE_BPM_STATS)?.let {
                stats = Heart(it.average.roundToInt(), it.max.roundToInt())
            }
            _heartRate.value = rates.latest
            if (update.exerciseStateInfo.state.isEnded) {
                // Ended from outside: another app's workout, or a permission taken away.
                recording = false
                _heartRate.value = null
            }
        }

        override fun onLapSummaryReceived(lapSummary: ExerciseLapSummary) {}

        override fun onRegistered() {}

        override fun onRegistrationFailed(throwable: Throwable) {
            Log.w(TAG, "Updates not registered: ${throwable.javaClass.simpleName}")
        }

        override fun onAvailabilityChanged(dataType: DataType<*, *>, availability: Availability) {}
    }
}
