package app.relentless.wear.flow

import app.relentless.wear.flow.SharedCases.decode
import app.relentless.wear.flow.SharedCases.name
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.Place
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** The watch's copy of the set-flow rules, against the cases the phone's are tested on. */
class SetFlowCasesTest {
    private fun place(json: kotlinx.serialization.json.JsonElement?): Place? =
        if (json == null || json is JsonNull) null else json.decode<Place>()

    @Test
    fun movingOn() {
        for (c in SharedCases.load("moving_on.json")) {
            val exercises = c.getValue("exercises").decode<List<Exercise>>()
            val got = when (val after = c["afterLogging"]) {
                is JsonObject -> SetFlow.afterLogging(
                    exercises,
                    after.getValue("exercise").jsonPrimitive.int,
                    after.getValue("setNo").jsonPrimitive.int,
                )
                else -> {
                    val step = c.getValue("step").jsonObject
                    SetFlow.step(
                        exercises,
                        step.getValue("exercise").jsonPrimitive.int,
                        step["setNo"]?.jsonPrimitive?.intOrNull,
                        step.getValue("by").jsonPrimitive.int,
                    )
                }
            }
            assertEquals(c.name, place(c["expect"]), got)
        }
    }

    @Test
    fun rests() {
        for (c in SharedCases.load("rests.json")) {
            val exercise = Rests.cascade(c.getValue("exercise").decode<Exercise>())
            assertEquals(c.name, c.getValue("expect").decode<List<Int>>(), exercise.sets.map { it.restSeconds })
            c["expectOff"]?.let { assertEquals(c.name, it.decode<List<Boolean>>(), exercise.sets.map { s -> s.restOff }) }
        }
    }

    @Test
    fun changesCarriedForward() {
        for (c in SharedCases.load("carry_forward.json")) {
            val exercise = c.getValue("exercise").decode<Exercise>()
            val plans = SetPlans(
                mapOf(exercise.id to c.getValue("plans").decode<Map<String, PlannedSet>>().mapKeys { it.key.toInt() }),
            )
            val expect = c["expect"].let { if (it == null || it is JsonNull) null else it.decode<PlannedSet>() }
            assertEquals(c.name, expect, plans.effective(exercise, c.getValue("setNo").jsonPrimitive.int))
        }
    }

    @Test
    fun repsToBeatLastTime() {
        for (c in SharedCases.load("beat_last_time.json")) {
            val exercise = c.getValue("exercise").decode<Exercise>()
            val counted = c["counted"].let { if (it == null || it is JsonNull) null else it.decode<Double>() }
            val got = when (
                val beat = BeatLastTime.forSet(
                    exercise,
                    c.getValue("setNo").jsonPrimitive.int,
                    counted,
                    c.getValue("kind").jsonPrimitive.content,
                )
            ) {
                null -> null
                is BeatLastTime.With -> mapOf("reps" to beat.reps)
                is BeatLastTime.Already -> mapOf("already" to true)
            }
            val expect = c["expect"].let { e ->
                when {
                    e == null || e is JsonNull -> null
                    "reps" in e.jsonObject -> mapOf("reps" to e.jsonObject.getValue("reps").jsonPrimitive.int)
                    else -> mapOf("already" to true)
                }
            }
            assertEquals(c.name, expect, got)
        }
    }
}
