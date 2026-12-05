package app.relentless.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import app.relentless.wear.health.Recorder
import app.relentless.wear.link.DataLayerPhone
import app.relentless.wear.link.Op
import app.relentless.wear.link.PrefsWatchStore
import app.relentless.wear.session.Figures
import app.relentless.wear.session.Targets
import app.relentless.wear.session.WatchController
import app.relentless.wear.session.WatchState
import app.relentless.wear.ui.EffortAsk
import app.relentless.wear.ui.EffortScale
import app.relentless.wear.ui.HeartShown
import app.relentless.wear.ui.StartChoice
import app.relentless.wear.ongoing.OngoingSession
import app.relentless.wear.tile.SessionTile
import app.relentless.wear.ui.WatchActions
import app.relentless.wear.ui.WatchApp
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The watch app (SPEC §4.27). The phone is the hub: the session comes from it, and each tap here
 * goes back to it as one operation, kept on the watch until the phone has it (FR-WATCH-09).
 */
class MainActivity : ComponentActivity(), WatchActions {
    private lateinit var phone: DataLayerPhone
    private lateinit var controller: WatchController
    private val phoneNear = mutableStateOf(true)

    /** The session to ask "Keep your other workout?" about (FR-WATCH-08), if any. */
    private val askKeepOther = mutableStateOf<String?>(null)

    /** The session heart-rate permission was asked for, so it's asked once. */
    private var askedPermission: String? = null

    /** A start waiting on the permissions asked before it, if any. */
    private var startAfterAsking: StartChoice? = null

    /** Why the watch asks for permissions, shown once before the first start from the watch. */
    private val explainPermissions = mutableStateOf(false)

    /** The set to ask "How hard was it?" about (FR-WATCH-06), if any. */
    private val effortAsk = mutableStateOf<EffortAsk?>(null)

    /** The tile's Choose another opened the app: show the block's sessions. */
    private val chooseOpen = mutableStateOf(false)

    /** The finished session's average heart rate, for its summary. */
    private val sessionHeart = mutableStateOf<Int?>(null)

    /** Showing the session on the watch face needs leave to notify (FR-WATCH-10), asked once. */
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        OngoingSession.refresh(applicationContext)
        record(controller.state.value)
    }

    /** The permissions a session uses, asked together before the first start from the watch. */
    private val beforeStart = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        prefs().edit().putBoolean(ASKED_NOTIFICATIONS, true).putBoolean(ASKED_HEART, true).apply()
        OngoingSession.refresh(applicationContext)
        startAfterAsking?.let {
            startAfterAsking = null
            send(it)
        }
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val session = askedPermission ?: return@registerForActivityResult
        if (!granted()) Recorder.skip(session)
        record(controller.state.value)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        phone = DataLayerPhone(applicationContext) { near -> phoneNear.value = near }
        controller = WatchController(PrefsWatchStore(applicationContext), phone)
        phone.controller = controller
        setContent {
            val state by controller.state.collectAsState()
            val near by phoneNear
            val live by Recorder.heartRate.collectAsState()
            val asking by askKeepOther
            val average by sessionHeart
            val effort by effortAsk
            val choose by chooseOpen
            val explain by explainPermissions
            // The screen stays on between sets only when asked to (FR-WATCH-10).
            if (state.settings.keepScreenOn && state.view.session != null) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            WatchApp(
                state,
                near,
                this,
                heart = HeartShown(live, average, asking != null),
                effort = effort,
                chooseOpen = choose,
                explainPermissions = explain,
            )
        }
        // A session that burns energy is recorded as a workout while it runs (FR-WATCH-08).
        lifecycleScope.launch { controller.state.collect(::record) }
        // The tile and the watch face follow the session (FR-WATCH-10).
        lifecycleScope.launch {
            controller.state.collect {
                SessionTile.refresh(applicationContext)
                OngoingSession.refresh(applicationContext)
            }
        }
        fromTile(intent)
        // While anything waits for the phone, look for it now and then and send it again: more
        // often while a start waits, so it starts soon after Relentless opens on the phone.
        lifecycleScope.launch {
            while (true) {
                delay(if (controller.state.value.view.starting) STARTING_RESEND_MILLIS else RESEND_MILLIS)
                if (controller.state.value.waiting > 0) phone.checkReach()
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        fromTile(intent)
    }

    /** The tile's Start begins the next session; its Choose another shows the others (FR-WATCH-10). */
    private fun fromTile(intent: android.content.Intent?) {
        when (intent?.getStringExtra(SessionTile.EXTRA_ACTION)) {
            SessionTile.ACTION_START -> controller.state.value.start?.next?.let { next ->
                if (controller.session == null) start(StartChoice.Session(next, next.weekNo, next = true))
            }
            SessionTile.ACTION_CHOOSE -> chooseOpen.value = true
        }
        intent?.removeExtra(SessionTile.EXTRA_ACTION)
    }

    /**
     * Starts a session (FR-WATCH-02). The first time, the permissions a session uses are asked
     * first, after a line on why, so they don't pop up over the session as it starts.
     */
    override fun start(choice: StartChoice) {
        chooseOpen.value = false
        if (toAsk().isNotEmpty()) {
            startAfterAsking = choice
            explainPermissions.value = true
            return
        }
        send(choice)
    }

    override fun permissionsExplained() {
        explainPermissions.value = false
        val ask = toAsk()
        if (ask.isNotEmpty()) {
            beforeStart.launch(ask.toTypedArray())
            return
        }
        startAfterAsking?.let {
            startAfterAsking = null
            send(it)
        }
    }

    override fun cancelStart() = controller.cancelStart()

    /** The permissions still to ask before a session: each is asked once, ever. */
    private fun toAsk(): List<String> {
        val prefs = prefs()
        val wanted = buildList {
            if (controller.state.value.settings.heartRate && !prefs.getBoolean(ASKED_HEART, false)) addAll(heartPermissions())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !prefs.getBoolean(ASKED_NOTIFICATIONS, false)) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        return wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    }

    private fun prefs() = getSharedPreferences("app", MODE_PRIVATE)

    private fun send(choice: StartChoice) {
        val op = when (choice) {
            is StartChoice.Session -> Op.Start(
                id = id(),
                workoutId = id(),
                from = if (choice.next) "next" else "session",
                ref = choice.item.ref,
                weekNo = choice.weekNo,
            )
            StartChoice.Quick -> Op.Start(id = id(), workoutId = id(), from = "quick")
            is StartChoice.Type -> Op.Start(id = id(), workoutId = id(), from = "type", ref = choice.item.ref)
        }
        controller.act(op)
    }

    override fun closeFinished() {
        sessionHeart.value = null
        controller.closeFinished()
    }

    override fun onStart() {
        super.onStart()
        phone.start()
    }

    override fun onStop() {
        phone.stop()
        super.onStop()
    }

    private fun id() = UUID.randomUUID().toString()

    /** The permissions the heart rate and burn need: from Wear OS 6, heart rate has its own. */
    private fun heartPermissions(): Array<String> = arrayOf(
        if (Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE" else Manifest.permission.BODY_SENSORS,
        Manifest.permission.ACTIVITY_RECOGNITION,
    )

    /** Asks once, ever, for leave to show the running session on the watch face; true while asking. */
    private fun askNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
        val prefs = prefs()
        if (prefs.getBoolean(ASKED_NOTIFICATIONS, false)) return false
        prefs.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply()
        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        return true
    }

    private fun granted() = heartPermissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /**
     * Records the running session as a workout (FR-WATCH-08) when its type burns energy and
     * Heart rate during sessions is on, asking once for the permissions and, when another app is
     * recording one, whether to keep that. A session gone is ended.
     */
    private fun record(state: WatchState) {
        val session = state.view.session
        if (state.view.finished) return
        if (session == null) {
            if (Recorder.active) lifecycleScope.launch { Recorder.stop(applicationContext) }
            return
        }
        if (askNotifications()) return
        if (Recorder.handles(session.id) || askKeepOther.value == session.id) return
        if (!session.burns || !state.settings.heartRate) {
            Recorder.skip(session.id)
            return
        }
        if (!granted()) {
            // Asked once, ever: turned down, the session goes on without heart rate.
            if (askedPermission != session.id && !prefs().getBoolean(ASKED_HEART, false)) {
                askedPermission = session.id
                prefs().edit().putBoolean(ASKED_HEART, true).apply()
                permissions.launch(heartPermissions())
            } else if (askedPermission != session.id) {
                Recorder.skip(session.id)
            }
            return
        }
        sessionHeart.value = null
        val lifting = session.exercises.any { "WEIGHT" in it.records || it.records.isEmpty() }
        lifecycleScope.launch {
            if (Recorder.otherWorkout(applicationContext)) {
                askKeepOther.value = session.id
            } else {
                Recorder.start(applicationContext, session.id, lifting)
            }
        }
    }

    override fun keepOtherWorkout(keep: Boolean) {
        val session = controller.session ?: return
        askKeepOther.value = null
        if (keep) {
            // Its workout reaches the session through Health Connect, as any device's (FR-DEV-06).
            Recorder.skip(session.id)
        } else {
            val lifting = session.exercises.any { "WEIGHT" in it.records || it.records.isEmpty() }
            lifecycleScope.launch { Recorder.start(applicationContext, session.id, lifting) }
        }
    }

    override fun done(exercise: Int, setNo: Int, figures: Figures) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        val set = e.sets.firstOrNull { it.setNo == setNo } ?: return
        if (set.done) {
            // A set already logged, changed: saved as it is now (FR-TRN-08), with no rest.
            if (figures.copy(rest = null) == Targets.of(e, set, controller.state.value.view.plans).copy(rest = null)) return
            controller.act(
                Op.Fix(
                    id = id(),
                    entryId = e.id,
                    setNo = setNo,
                    enteredAmount = figures.load,
                    reps = figures.reps,
                    durationSeconds = figures.seconds,
                    distanceMeters = figures.meters,
                    count = figures.count,
                    value = figures.value,
                ),
            )
            return
        }
        val rest = figures.rest ?: Targets.of(e, set, controller.state.value.view.plans).rest
        val now = System.currentTimeMillis()
        val heart = Recorder.setDone(now)
        controller.act(
            Op.Log(
                id = id(),
                entryId = e.id,
                setNo = setNo,
                setId = set.id ?: id(),
                kind = set.kind ?: "WORKING",
                enteredAmount = figures.load,
                reps = figures.reps,
                durationSeconds = figures.seconds,
                distanceMeters = figures.meters,
                count = figures.count,
                value = figures.value,
                restSeconds = if (figures.restOff) null else rest,
                restOff = figures.restOff,
                at = Instant.ofEpochMilli(now).toString(),
                heartRateAvg = heart?.avg,
                heartRateMax = heart?.max,
            ),
        )
        // How hard it was, over the rest after it, when asked for (FR-WATCH-06).
        val session = controller.session
        effortAsk.value = if (controller.state.value.settings.askEffort && controller.state.value.view.rest != null && session != null) {
            EffortAsk(e.id, setNo, EffortScale.of(session.effortScale))
        } else {
            null
        }
    }

    override fun changeRest(by: Int) {
        val rest = controller.state.value.view.rest ?: return
        val seconds = (rest.seconds + by).coerceIn(0, MAX_REST)
        controller.act(Op.Rest(id = id(), entryId = rest.entryId, setNo = rest.setNo, restSeconds = seconds))
    }

    override fun skipRest() {
        val rest = controller.state.value.view.rest ?: return
        val now = System.currentTimeMillis()
        val taken = ((now - rest.startedAt) / 1000).toInt().coerceAtLeast(0)
        Recorder.setBegins(now)
        effortAsk.value = null
        controller.act(Op.Skip(id = id(), entryId = rest.entryId, setNo = rest.setNo, takenSeconds = taken))
    }

    override fun restEnded() {
        val settings = controller.state.value.settings
        if (settings.buzzOnWatch) buzz(settings.restPattern.toLongArray())
        controller.state.value.view.rest?.let { Recorder.setBegins(it.endsAt) }
        effortAsk.value = null
        controller.endRest()
    }

    override fun effort(entryId: String, setNo: Int, rpe: Double) {
        effortAsk.value = null
        controller.act(Op.Effort(id = id(), entryId = entryId, setNo = setNo, rpe = rpe))
    }

    override fun closeEffort() {
        effortAsk.value = null
    }

    override fun timerEnded() {
        buzz(controller.state.value.settings.restPattern.toLongArray())
    }

    override fun goTo(exercise: Int, setNo: Int) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        controller.act(Op.GoTo(id = id(), entryId = e.id, setNo = setNo))
    }

    override fun open(exercise: Int) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        val setNo = e.sets.firstOrNull { !it.done }?.setNo ?: e.sets.lastOrNull()?.setNo ?: return
        controller.act(Op.GoTo(id = id(), entryId = e.id, setNo = setNo))
    }

    override fun addSet(exercise: Int, again: Boolean) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        controller.act(Op.AddSet(id = id(), entryId = e.id, again = again))
    }

    override fun discard() {
        val session = controller.session ?: return
        effortAsk.value = null
        sessionHeart.value = null
        controller.act(Op.Discard(id = id(), workoutId = session.id))
    }

    override fun finish() {
        val session = controller.session ?: return
        val at = Instant.now().toString()
        lifecycleScope.launch {
            // What the watch measured goes with the finish: the phone compares its burn with the
            // other devices', never adding them (FR-WATCH-08).
            val worn = Recorder.finish(applicationContext)
            sessionHeart.value = worn?.heart?.avg
            controller.act(
                Op.Finish(
                    id = id(),
                    workoutId = session.id,
                    at = at,
                    kcal = worn?.kcal,
                    heartRateAvg = worn?.heart?.avg,
                    heartRateMax = worn?.heart?.max,
                ),
            )
        }
    }

    private fun buzz(timings: LongArray) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || timings.isEmpty()) return
        vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
    }

    private companion object {
        const val RESEND_MILLIS = 15_000L
        const val STARTING_RESEND_MILLIS = 4_000L
        const val ASKED_NOTIFICATIONS = "asked.notifications"
        const val ASKED_HEART = "asked.heart"
        const val MAX_REST = 900
    }
}
