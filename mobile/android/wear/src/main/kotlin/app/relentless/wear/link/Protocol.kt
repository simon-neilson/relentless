package app.relentless.wear.link

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the phone and the watch say to each other over the Data Layer (SPEC §8.9): versioned
 * JSON, so a watch a version behind still works. A field added later has a default, and fields
 * a side doesn't know are passed over.
 *
 * The session's exercises and sets have the names the API's WorkoutView gives them, so the phone
 * sends its own view of the session, and the cases in mobile/test/fixtures/set_flow read the
 * same on both sides.
 */
object Protocol {
    /** The version this watch speaks. */
    const val VERSION = 1

    /** The data item the phone keeps the session in. */
    const val SESSION_PATH = "/relentless/session"

    /** The path of the watch's messages to the phone, one per operation. */
    const val OP_PATH = "/relentless/op"

    /** The path of the phone's answer to each operation. */
    const val ACK_PATH = "/relentless/ack"

    /** The path of the watch app's own data item: its version, for the phone's Settings → Watch. */
    const val WATCH_PATH = "/relentless/watch"

    val json = Json {
        ignoreUnknownKeys = true
        // Every field is sent, the version too, but a null is left out.
        encodeDefaults = true
        explicitNulls = false
        classDiscriminator = "op"
    }
}

/** The session on the phone, and the watch settings, as one data item. */
@Serializable
data class SessionItem(
    val v: Int = Protocol.VERSION,
    /** Null when no session is running. */
    val session: Session? = null,
    val settings: WatchSettings = WatchSettings(),
    /** The ids of the operations the phone has applied lately, so the watch drops them. */
    val applied: List<String> = emptyList(),
    /** What can be started from the watch, while nothing runs (FR-WATCH-02). */
    val start: StartList? = null,
    /**
     * "watch" while this watch app is too old to use, "phone" while the phone's app is (FR-UPD-06):
     * shown in place of the start list. A session already running carries on.
     */
    val update: String? = null,
)

/** What the watch offers to start (FR-WATCH-02, FR-WATCH-10). */
@Serializable
data class StartList(
    /** The next session in the block, if there's a block with one to do. */
    val next: StartItem? = null,
    /** Any session of the block (FR-TRN-07). */
    val sessions: List<StartItem> = emptyList(),
    /** The person's session types (FR-TRN-46). */
    val types: List<StartItem> = emptyList(),
    /** What a quick workout is called (FR-TRN-28). */
    val quickName: String = "",
)

/** A session or session type to start, by its id on the phone. */
@Serializable
data class StartItem(
    val ref: String,
    val name: String = "",
    val weekNo: Int? = null,
    val exercises: Int? = null,
    val sets: Int? = null,
    val volumeToBeat: Double? = null,
)

/** A running session. */
@Serializable
data class Session(
    val id: String,
    val name: String = "",
    val startedAt: String? = null,
    val exercises: List<Exercise> = emptyList(),
    /** The set open on the phone, if any. */
    val at: Place? = null,
    /** When the rest running on the phone ends, if one is. */
    val restEndsAt: String? = null,
    /** How effort is given, `training.effortScale` (FR-TRN-12): "rpe" or "rir". */
    val effortScale: String = "rpe",
    /** Whether its type burns energy (FR-TRN-41): only then is it recorded as a workout (FR-WATCH-08). */
    val burns: Boolean = true,
)

/** A set in the session: an exercise by its index, and its set number. */
@Serializable
data class Place(val exercise: Int, val setNo: Int)

/** An exercise in the session, as WorkoutView's ExerciseView has it. */
@Serializable
data class Exercise(
    /** The exercise's entry in this session. */
    val id: String = "",
    val exerciseId: String? = null,
    val name: String = "",
    /** "KG" or "LB": weights are in it (FR-TRN-49). */
    val weightUnit: String? = null,
    val weightStep: Double? = null,
    /** What its sets record (FR-TRN-40): WEIGHT, REPS, TIME, DISTANCE, COUNT, NUMBER, DONE. */
    val records: List<String> = emptyList(),
    val supersetWithNext: Boolean = false,
    val restSeconds: Int? = null,
    /** The default for its sets' Rest tick (FR-TRN-10), the superset rule included: worked out on the phone. */
    val restAfter: Boolean = true,
    /** How long a timed set aims for (FR-TRN-40): its timer counts down to it, then buzzes. */
    val targetSeconds: Int? = null,
    val previousVolume: Double? = null,
    val volume: Double? = null,
    val sets: List<SetRow> = emptyList(),
)

/** A set, as WorkoutView's SetView has it. */
@Serializable
data class SetRow(
    val setNo: Int,
    val id: String? = null,
    val done: Boolean = false,
    /** WARMUP, WORKING or DROP; null is a working set. */
    val kind: String? = null,
    val restSeconds: Int? = null,
    /** Its Rest tick is off (FR-TRN-10): as logged once done, else as the set before it. */
    val restOff: Boolean = false,
    val enteredAmount: Double? = null,
    val loadCounted: Double? = null,
    val reps: Int? = null,
    val durationSeconds: Int? = null,
    val distanceMeters: Double? = null,
    val count: Int? = null,
    val value: Double? = null,
    val rpe: Double? = null,
    /** Its target (FR-TRN-09), worked out on the phone. */
    val suggestion: Suggestion? = null,
    /** Last time's same set. */
    val last: LastSet? = null,
) {
    val warmUp: Boolean get() = kind == "WARMUP"
}

/** A set's target: the weight as typed in the exercise's unit, and reps. */
@Serializable
data class Suggestion(
    val amount: Double? = null,
    val load: Double? = null,
    val reps: Int? = null,
    val basis: String? = null,
)

/** Last time's same set. */
@Serializable
data class LastSet(
    val enteredAmount: Double? = null,
    val loadCounted: Double? = null,
    val reps: Int? = null,
    val durationSeconds: Int? = null,
    val distanceMeters: Double? = null,
    val count: Int? = null,
    val value: Double? = null,
    val kind: String? = null,
)

/** The watch settings, kept on the phone (FR-WATCH-11). */
@Serializable
data class WatchSettings(
    val buzzOnWatch: Boolean = true,
    val heartRate: Boolean = true,
    val askEffort: Boolean = false,
    val keepScreenOn: Boolean = false,
    /** The rest-done buzz, as Android's vibration timings (FR-TRN-10). */
    val restPattern: List<Long> = listOf(0, 400, 200, 400),
)

/**
 * One operation from the watch (SPEC §8.9). Its [id] is made on the watch, as are the ids of what
 * it makes, so sending it twice changes nothing. The phone answers each with an [Ack].
 */
@Serializable
sealed interface Op {
    val v: Int
    val id: String

    /** Starts a session (FR-WATCH-02): [workoutId] is made on the watch. */
    @Serializable
    @SerialName("start")
    data class Start(
        override val id: String,
        val workoutId: String,
        /** "next", "session", "quick" or "type". */
        val from: String,
        /** The session or session type, when [from] names one. */
        val ref: String? = null,
        /** The block's week, for a session of the block. */
        val weekNo: Int? = null,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** Logs a set as shown (FR-WATCH-03), and starts its rest. */
    @Serializable
    @SerialName("log")
    data class Log(
        override val id: String,
        val entryId: String,
        val setNo: Int,
        val setId: String,
        val kind: String = "WORKING",
        val enteredAmount: Double? = null,
        val reps: Int? = null,
        val durationSeconds: Int? = null,
        val distanceMeters: Double? = null,
        val count: Int? = null,
        val value: Double? = null,
        val rpe: Double? = null,
        val restSeconds: Int? = null,
        /** Its Rest tick was off (FR-TRN-10): no rest after it, and none recorded. */
        val restOff: Boolean = false,
        val at: String,
        /** The heart rate over the set, from the end of the rest before it to Done (FR-WATCH-08). */
        val heartRateAvg: Int? = null,
        val heartRateMax: Int? = null,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** Changes a set ahead (FR-TRN-08), which carries forward. */
    @Serializable
    @SerialName("save")
    data class Save(
        override val id: String,
        val entryId: String,
        val setNo: Int,
        val load: Double? = null,
        val reps: Int? = null,
        val meters: Double? = null,
        val count: Int? = null,
        val value: Double? = null,
        val restSeconds: Int? = null,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** Changes a set already logged (FR-TRN-08): its figures, saved as on the phone. */
    @Serializable
    @SerialName("fix")
    data class Fix(
        override val id: String,
        val entryId: String,
        val setNo: Int,
        val enteredAmount: Double? = null,
        val reps: Int? = null,
        val durationSeconds: Int? = null,
        val distanceMeters: Double? = null,
        val count: Int? = null,
        val value: Double? = null,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** Adds a set to an exercise, or does its last set again (FR-TRN-08). */
    @Serializable
    @SerialName("addSet")
    data class AddSet(
        override val id: String,
        val entryId: String,
        val again: Boolean = false,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** Changes the rest after a set that's running (FR-WATCH-05), which carries on to the next. */
    @Serializable
    @SerialName("rest")
    data class Rest(
        override val id: String,
        val entryId: String,
        val setNo: Int,
        val restSeconds: Int,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** Skips the rest running. Its length stays as set (FR-TRN-10); [takenSeconds] is only what was rested. */
    @Serializable
    @SerialName("skip")
    data class Skip(
        override val id: String,
        val entryId: String,
        val setNo: Int,
        val takenSeconds: Int,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** How hard a logged set was, as RPE (FR-WATCH-06): RIR is sent as 10 minus the reps left. */
    @Serializable
    @SerialName("effort")
    data class Effort(
        override val id: String,
        val entryId: String,
        val setNo: Int,
        val rpe: Double,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** Opens a set (FR-WATCH-07). */
    @Serializable
    @SerialName("goTo")
    data class GoTo(
        override val id: String,
        val entryId: String,
        val setNo: Int,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /**
     * Discards the session and every set in it (FR-WATCH-07), after the watch has asked: the
     * phone's own Discard session.
     */
    @Serializable
    @SerialName("discard")
    data class Discard(
        override val id: String,
        val workoutId: String,
        override val v: Int = Protocol.VERSION,
    ) : Op

    /** Finishes the session (FR-WATCH-07). */
    @Serializable
    @SerialName("finish")
    data class Finish(
        override val id: String,
        val workoutId: String,
        val at: String,
        /**
         * What the watch measured over the session (FR-WATCH-08): its total burn, one more device's
         * that the server compares with the others and never adds to them, and its heart rate.
         */
        val kcal: Int? = null,
        val heartRateAvg: Int? = null,
        val heartRateMax: Int? = null,
        override val v: Int = Protocol.VERSION,
    ) : Op
}

/** The phone's answer to an operation: done, or why not. */
@Serializable
data class Ack(
    val id: String,
    val ok: Boolean = true,
    /**
     * Why not: "logged-already" when the set was logged on the phone first (FR-WATCH-09); "gone",
     * "conflict" or "refused" when the server let it go (D80). The watch drops the operation either
     * way; one kept for another try is never answered until it goes.
     */
    val problem: String? = null,
    val v: Int = Protocol.VERSION,
)
