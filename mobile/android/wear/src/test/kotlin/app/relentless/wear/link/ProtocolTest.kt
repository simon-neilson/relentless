package app.relentless.wear.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test
    fun anOperationNamesItselfAndItsVersion() {
        val op: Op = Op.Log(
            id = "op-1",
            entryId = "entry-a",
            setNo = 2,
            setId = "set-1",
            enteredAmount = 60.0,
            reps = 8,
            at = "2026-12-04T05:00:00Z",
        )
        val text = Protocol.json.encodeToString(Op.serializer(), op)
        assertTrue(text, text.contains("\"op\":\"log\""))
        assertTrue(text, text.contains("\"v\":1"))
        // Figures left out aren't sent as nulls.
        assertTrue(text, !text.contains("durationSeconds"))
        assertEquals(op, Protocol.json.decodeFromString(Op.serializer(), text))
    }

    @Test
    fun aSessionFromANewerPhoneStillReads() {
        // Fields this version doesn't know are passed over.
        val text = """
            {"v":2,"later":true,"session":{"id":"w-1","name":"Upper","shiny":[1],
             "exercises":[{"id":"entry-a","name":"Press","weightUnit":"LB","records":["WEIGHT","REPS"],
               "sets":[{"setNo":1,"done":false,"suggestion":{"amount":135,"reps":5,"basis":"LEARNED"},
                 "last":{"enteredAmount":130,"reps":5},"glow":"x"}]}]},
             "settings":{"buzzOnWatch":false}}
        """.trimIndent()
        val item = Protocol.json.decodeFromString(SessionItem.serializer(), text)
        val set = item.session!!.exercises.single().sets.single()
        assertEquals(135.0, set.suggestion!!.amount)
        assertEquals(130.0, set.last!!.enteredAmount)
        assertEquals(false, item.settings.buzzOnWatch)
        // Settings it didn't send keep their defaults.
        assertEquals(true, item.settings.heartRate)
    }

    @Test
    fun theFinishCarriesWhatTheWatchMeasuredInThePhonesNames() {
        val op: Op = Op.Finish(
            id = "op-9",
            workoutId = "w-1",
            at = "2026-12-04T06:00:00Z",
            kcal = 412,
            heartRateAvg = 112,
            heartRateMax = 158,
        )
        val text = Protocol.json.encodeToString(Op.serializer(), op)
        // The names watch_link.dart reads (FR-WATCH-08).
        listOf("\"op\":\"finish\"", "\"kcal\":412", "\"heartRateAvg\":112", "\"heartRateMax\":158")
            .forEach { assertTrue(text, text.contains(it)) }
    }

    @Test
    fun aSessionFromAnOlderPhoneBurnsEnergy() {
        val item = Protocol.json.decodeFromString(SessionItem.serializer(), """{"v":1,"session":{"id":"w-1"}}""")
        assertEquals(true, item.session!!.burns)
    }

    @Test
    fun noSessionIsNull() {
        val item = Protocol.json.decodeFromString(SessionItem.serializer(), """{"v":1,"session":null}""")
        assertNull(item.session)
    }
}
