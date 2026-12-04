package app.relentless.wear

import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import app.relentless.wear.link.DataLayerPhone
import app.relentless.wear.link.Op
import app.relentless.wear.link.PrefsWatchStore
import app.relentless.wear.session.Figures
import app.relentless.wear.session.Targets
import app.relentless.wear.session.WatchController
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        phone = DataLayerPhone(applicationContext) { near -> phoneNear.value = near }
        controller = WatchController(PrefsWatchStore(applicationContext), phone)
        phone.controller = controller
        setContent {
            val state by controller.state.collectAsState()
            val near by phoneNear
            // The screen stays on between sets only when asked to (FR-WATCH-10).
            if (state.settings.keepScreenOn && state.view.session != null) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            WatchApp(state, near, this)
        }
        // While anything waits for the phone, look for it now and then and send it again.
        lifecycleScope.launch {
            while (true) {
                delay(RESEND_MILLIS)
                if (controller.state.value.waiting > 0) phone.checkReach()
            }
        }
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

    override fun done(exercise: Int, setNo: Int, figures: Figures) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        val set = e.sets.firstOrNull { it.setNo == setNo } ?: return
        if (set.done) return
        val rest = figures.rest ?: Targets.of(e, set, controller.state.value.view.plans).rest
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
                restSeconds = rest,
                at = Instant.now().toString(),
            ),
        )
    }

    override fun changeRest(by: Int) {
        val rest = controller.state.value.view.rest ?: return
        val seconds = (rest.seconds + by).coerceIn(0, MAX_REST)
        controller.act(Op.Rest(id = id(), entryId = rest.entryId, setNo = rest.setNo, restSeconds = seconds))
    }

    override fun skipRest() {
        val rest = controller.state.value.view.rest ?: return
        val taken = ((System.currentTimeMillis() - rest.startedAt) / 1000).toInt().coerceAtLeast(0)
        controller.act(Op.Skip(id = id(), entryId = rest.entryId, setNo = rest.setNo, takenSeconds = taken))
    }

    override fun restEnded() {
        val settings = controller.state.value.settings
        if (settings.buzzOnWatch) buzz(settings.restPattern.toLongArray())
        controller.endRest()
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

    override fun finish() {
        val session = controller.session ?: return
        controller.act(Op.Finish(id = id(), workoutId = session.id, at = Instant.now().toString()))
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
        const val MAX_REST = 900
    }
}
