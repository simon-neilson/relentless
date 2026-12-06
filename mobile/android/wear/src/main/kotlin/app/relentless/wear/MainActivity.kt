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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import app.relentless.wear.health.HealthServicesRecorder
import app.relentless.wear.health.WorkoutRecorder
import app.relentless.wear.link.DataLayerPhone
import app.relentless.wear.link.Op
import app.relentless.wear.link.PrefsWatchStore
import app.relentless.wear.session.Figures
import app.relentless.wear.session.SessionActions
import app.relentless.wear.session.WatchController
import app.relentless.wear.session.WatchState
import app.relentless.wear.ui.HeartShown
import app.relentless.wear.ui.Splash
import app.relentless.wear.ui.StartChoice
import app.relentless.wear.ongoing.OngoingSession
import app.relentless.wear.tile.SessionTile
import app.relentless.wear.ui.WatchActions
import app.relentless.wear.ui.WatchApp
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
    private lateinit var recorder: WorkoutRecorder
    private lateinit var actions: SessionActions
    private val phoneNear = mutableStateOf(true)

    /** The session to ask "Keep your other workout?" about (FR-WATCH-08), if any. */
    private val askKeepOther = mutableStateOf<String?>(null)

    /** The session heart-rate permission was asked for, so it's asked once. */
    private var askedPermission: String? = null

    /** A start waiting on the permissions asked before it, if any. */
    private var startAfterAsking: StartChoice? = null

    /** Why the watch asks for permissions, shown once before the first start from the watch. */
    private val explainPermissions = mutableStateOf(false)

    /** The tile's Choose another opened the app: show the block's sessions. */
    private val chooseOpen = mutableStateOf(false)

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
        if (!granted()) recorder.skip(session)
        record(controller.state.value)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        phone = DataLayerPhone(applicationContext) { near -> phoneNear.value = near }
        controller = WatchController(PrefsWatchStore(applicationContext), phone)
        phone.controller = controller
        recorder = HealthServicesRecorder(applicationContext)
        actions = SessionActions(controller, recorder, lifecycleScope, buzz = ::buzz)
        setContent {
            val state by controller.state.collectAsState()
            val near by phoneNear
            val live by recorder.heartRate.collectAsState()
            val asking by askKeepOther
            val average by actions.sessionHeart
            val effort by actions.effortAsk
            val choose by chooseOpen
            val explain by explainPermissions
            // The screen stays on between sets only when asked to (FR-WATCH-10).
            if (state.settings.keepScreenOn && state.view.session != null) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            // The splash plays once as the app opens, over the app as it loads (NFR-UX-07).
            var splashed by rememberSaveable { mutableStateOf(false) }
            Box(Modifier.fillMaxSize()) {
                WatchApp(
                    state,
                    near,
                    this@MainActivity,
                    heart = HeartShown(live, average, asking != null),
                    effort = effort,
                    chooseOpen = choose,
                    explainPermissions = explain,
                )
                if (!splashed) Splash { splashed = true }
            }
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
        actions.sessionHeart.value = null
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
            if (recorder.active) lifecycleScope.launch { recorder.stop() }
            return
        }
        if (askNotifications()) return
        if (recorder.handles(session.id) || askKeepOther.value == session.id) return
        if (!session.burns || !state.settings.heartRate) {
            recorder.skip(session.id)
            return
        }
        if (!granted()) {
            // Asked once, ever: turned down, the session goes on without heart rate.
            if (askedPermission != session.id && !prefs().getBoolean(ASKED_HEART, false)) {
                askedPermission = session.id
                prefs().edit().putBoolean(ASKED_HEART, true).apply()
                permissions.launch(heartPermissions())
            } else if (askedPermission != session.id) {
                recorder.skip(session.id)
            }
            return
        }
        actions.sessionHeart.value = null
        val lifting = session.exercises.any { "WEIGHT" in it.records || it.records.isEmpty() }
        lifecycleScope.launch {
            if (recorder.otherWorkout()) {
                askKeepOther.value = session.id
            } else {
                recorder.start(session.id, lifting)
            }
        }
    }

    override fun keepOtherWorkout(keep: Boolean) {
        val session = controller.session ?: return
        askKeepOther.value = null
        if (keep) {
            // Its workout reaches the session through Health Connect, as any device's (FR-DEV-06).
            recorder.skip(session.id)
        } else {
            val lifting = session.exercises.any { "WEIGHT" in it.records || it.records.isEmpty() }
            lifecycleScope.launch { recorder.start(session.id, lifting) }
        }
    }

    override fun done(exercise: Int, setNo: Int, figures: Figures) = actions.done(exercise, setNo, figures)

    override fun changeRest(by: Int) = actions.changeRest(by)

    override fun skipRest() = actions.skipRest()

    override fun restEnded() = actions.restEnded()

    override fun effort(entryId: String, setNo: Int, rpe: Double) = actions.effort(entryId, setNo, rpe)

    override fun closeEffort() = actions.closeEffort()

    override fun timerEnded() = actions.timerEnded()

    override fun goTo(exercise: Int, setNo: Int) = actions.goTo(exercise, setNo)

    override fun open(exercise: Int) = actions.open(exercise)

    override fun addSet(exercise: Int, again: Boolean) = actions.addSet(exercise, again)

    override fun discard() = actions.discard()

    override fun finish() = actions.finish()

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
    }
}
