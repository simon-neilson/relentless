package app.relentless.wear.tile

import app.relentless.wear.link.Exercise
import app.relentless.wear.link.Place
import app.relentless.wear.link.Session
import app.relentless.wear.link.SetRow
import app.relentless.wear.link.StartItem
import app.relentless.wear.link.StartList
import app.relentless.wear.session.RestRun
import app.relentless.wear.session.WatchView
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the tile shows (FR-WATCH-10). Made-up figures. */
class TileShowsTest {
    private val t0 = 1_800_000_000_000L
    private val next = StartItem(ref = "tpl-1", name = "Upper", weekNo = 3, exercises = 4, sets = 14, volumeToBeat = 5200.0)
    private val session = Session(
        id = "w-1",
        exercises = listOf(
            Exercise(id = "entry-a", name = "Press", sets = listOf(SetRow(setNo = 1, done = true), SetRow(setNo = 2), SetRow(setNo = 3))),
        ),
    )

    @Test
    fun withNothingRunningItShowsTheNextSession() {
        val shows = TileShows.of(WatchView(null, null), StartList(next = next, sessions = listOf(next, next.copy(ref = "tpl-2"))), t0)
        assertEquals(TileShows.Next("Upper", 3, 4, 14, 5200.0, others = true), shows)
    }

    @Test
    fun withNothingToStartItOpensTheApp() {
        assertEquals(TileShows.Open, TileShows.of(WatchView(null, null), null, t0))
        assertEquals(TileShows.Open, TileShows.of(WatchView(null, null), StartList(), t0))
    }

    @Test
    fun duringARestItCountsDownToTheSetUpNext() {
        val view = WatchView(session, Place(0, 2), rest = RestRun("entry-a", 1, 90, t0))
        assertEquals(TileShows.Rest(t0 + 90_000, "Press · 2"), TileShows.of(view, null, t0 + 10_000))
    }

    @Test
    fun onceTheRestIsOverItShowsTheSetUpNext() {
        val view = WatchView(session, Place(0, 2), rest = RestRun("entry-a", 1, 90, t0))
        assertEquals(TileShows.UpNext("Press", 2, 3), TileShows.of(view, null, t0 + 90_000))
    }

    @Test
    fun aFinishedSessionGivesWayToTheNext() {
        val view = WatchView(session, null, finished = true)
        assertEquals(TileShows.Next("Upper", 3, 4, 14, 5200.0, others = false), TileShows.of(view, StartList(next = next), t0))
    }
}
