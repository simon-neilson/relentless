package app.relentless.wear.ongoing

import app.relentless.wear.link.Exercise
import app.relentless.wear.link.Place
import app.relentless.wear.link.Session
import app.relentless.wear.link.SetRow
import app.relentless.wear.session.RestRun
import app.relentless.wear.session.WatchView
import app.relentless.wear.tile.TileShows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The running session on the watch face (FR-WATCH-10). Made-up figures. */
class OngoingSessionTest {
    private val t0 = 1_800_000_000_000L
    private val session = Session(
        id = "w-1",
        exercises = listOf(Exercise(id = "entry-a", name = "Row", sets = listOf(SetRow(setNo = 1, done = true), SetRow(setNo = 2)))),
    )

    @Test
    fun nothingShowsWhenNoSessionRunsOrItsFinished() {
        assertNull(OngoingSession.shows(WatchView(null, null), t0))
        assertNull(OngoingSession.shows(WatchView(session, null, finished = true), t0))
    }

    @Test
    fun theRestLeftShowsThenTheSetUpNext() {
        val view = WatchView(session, Place(0, 2), rest = RestRun("entry-a", 1, 60, t0))
        assertEquals(TileShows.Rest(t0 + 60_000, "Row · 2"), OngoingSession.shows(view, t0 + 1_000))
        assertEquals(TileShows.UpNext("Row", 2, 2), OngoingSession.shows(view, t0 + 60_000))
    }
}
