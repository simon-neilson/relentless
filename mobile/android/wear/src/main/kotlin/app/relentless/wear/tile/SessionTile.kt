package app.relentless.wear.tile

import android.content.ComponentName
import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInt32
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.relentless.wear.MainActivity
import app.relentless.wear.R
import app.relentless.wear.link.PrefsWatchStore
import app.relentless.wear.session.SessionEngine
import app.relentless.wear.session.WatchView
import app.relentless.wear.link.StartList
import androidx.concurrent.futures.CallbackToFutureAdapter
import com.google.common.util.concurrent.ListenableFuture
import java.time.Instant

/** What the tile shows (FR-WATCH-10), worked out from what the watch keeps. */
sealed interface TileShows {
    /** Nothing runs: the next session, its size and the volume to beat, with Start and Choose another. */
    data class Next(val name: String, val weekNo: Int?, val exercises: Int?, val sets: Int?, val beat: Double?, val others: Boolean) : TileShows

    /** A rest runs: the time left, and the set up next. */
    data class Rest(val endsAt: Long, val upNext: String?) : TileShows

    /** A set is up next. */
    data class UpNext(val exercise: String, val setNo: Int, val sets: Int) : TileShows

    /** Nothing to start from here: open the app. */
    data object Open : TileShows

    companion object {
        fun of(view: WatchView, start: StartList?, now: Long): TileShows {
            val session = view.session
            if (session == null || view.finished) {
                val next = start?.next ?: return Open
                return Next(next.name, next.weekNo, next.exercises, next.sets, next.volumeToBeat, start.sessions.size > 1)
            }
            val at = view.at
            val exercise = at?.let { session.exercises.getOrNull(it.exercise) }
            val rest = view.rest
            if (rest != null && rest.endsAt > now) {
                return Rest(rest.endsAt, exercise?.let { "${it.name} · ${at.setNo}" })
            }
            if (exercise == null) return Open
            return UpNext(exercise.name, at.setNo, exercise.sets.size)
        }
    }
}

/**
 * The tile (FR-WATCH-10): the next session with Start and Choose another, or, while a session
 * runs, the rest left (counting down on the tile itself) or the set up next. Any tap opens the app.
 */
class SessionTile : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val store = PrefsWatchStore(this)
        val item = store.session()
        val view = SessionEngine.rebuild(item?.session, store.pending(), store.rest())
        val now = System.currentTimeMillis()
        val shows = TileShows.of(view, item?.start, now)
        val timeline = TimelineBuilders.Timeline.Builder()
        if (shows is TileShows.Rest) {
            // The rest counts down until it ends; then the set up next shows.
            timeline.addTimelineEntry(entry(layout(shows), 0, shows.endsAt))
            val after = TileShows.of(view.copy(rest = null), item?.start, shows.endsAt)
            timeline.addTimelineEntry(entry(layout(after), shows.endsAt, Long.MAX_VALUE))
        } else {
            timeline.addTimelineEntry(entry(layout(shows), 0, Long.MAX_VALUE))
        }
        return done(
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES)
                .setTileTimeline(timeline.build())
                .build(),
        )
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        done(ResourceBuilders.Resources.Builder().setVersion(RESOURCES).build())

    private fun <T> done(value: T): ListenableFuture<T> = CallbackToFutureAdapter.getFuture { it.set(value) }

    private fun entry(layout: LayoutElementBuilders.LayoutElement, from: Long, to: Long) =
        TimelineBuilders.TimelineEntry.Builder()
            .setValidity(TimelineBuilders.TimeInterval.Builder().setStartMillis(from).setEndMillis(to).build())
            .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(layout).build())
            .build()

    private fun layout(shows: TileShows): LayoutElementBuilders.LayoutElement {
        val column = LayoutElementBuilders.Column.Builder()
            .setWidth(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        when (shows) {
            is TileShows.Next -> {
                column.addContent(text(getString(R.string.tile_next), 13f, MUTED))
                column.addContent(text(shows.weekNo?.let { getString(R.string.start_week, shows.name, it) } ?: shows.name, 18f, TEXT))
                listOfNotNull(
                    shows.exercises?.let { getString(R.string.start_exercises, it) },
                    shows.sets?.let { getString(R.string.start_sets, it) },
                ).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { column.addContent(text(it, 13f, MUTED)) }
                shows.beat?.let { column.addContent(text(getString(R.string.start_beat, app.relentless.wear.ui.Format.number(it)), 13f, ACCENT)) }
                column.addContent(spacer(8f))
                column.addContent(button(getString(R.string.start), ACTION_START, primary = true))
                if (shows.others) {
                    column.addContent(spacer(4f))
                    column.addContent(button(getString(R.string.choose_another), ACTION_CHOOSE, primary = false))
                }
            }
            is TileShows.Rest -> {
                column.addContent(text(getString(R.string.tile_rest), 13f, MUTED))
                column.addContent(countdown(shows.endsAt))
                shows.upNext?.let { column.addContent(text(getString(R.string.up_next, it), 13f, MUTED)) }
            }
            is TileShows.UpNext -> {
                column.addContent(text(getString(R.string.tile_up_next), 13f, MUTED))
                column.addContent(text(shows.exercise, 18f, TEXT))
                column.addContent(text(getString(R.string.set_of, shows.setNo, shows.sets), 13f, MUTED))
            }
            TileShows.Open -> {
                column.addContent(text(getString(R.string.app_name), 18f, TEXT))
                column.addContent(text(getString(R.string.waiting_title), 13f, MUTED))
            }
        }
        // Anywhere else on the tile opens the app.
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(click(ACTION_OPEN)).build())
            .addContent(column.build())
            .build()
    }

    private fun text(value: String, size: Float, color: Int) = LayoutElementBuilders.Text.Builder()
        .setText(value)
        .setMaxLines(2)
        .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(color)).build())
        .build()

    /** The rest left, counting down on the tile: "1:23". */
    private fun countdown(endsAt: Long): LayoutElementBuilders.Text {
        val left = DynamicInstant.platformTimeWithSecondsPrecision()
            .durationUntil(DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(endsAt)))
        val seconds = DynamicInt32.IntFormatter.Builder().setMinIntegerDigits(2).build()
        val shown = left.toIntMinutes().format()
            .concat(DynamicString.constant(":"))
            .concat(left.secondsPart.format(seconds))
        val fallback = app.relentless.wear.ui.Format.clock(((endsAt - System.currentTimeMillis()) / 1000).toInt())
        return LayoutElementBuilders.Text.Builder()
            .setText(TypeBuilders.StringProp.Builder(fallback).setDynamicValue(shown).build())
            .setLayoutConstraintsForDynamicText(TypeBuilders.StringLayoutConstraint.Builder("00:00").build())
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(36f)).setColor(argb(TEXT)).build())
            .build()
    }

    private fun spacer(height: Float) = LayoutElementBuilders.Spacer.Builder().setHeight(dp(height)).build()

    private fun button(label: String, action: String, primary: Boolean) = LayoutElementBuilders.Box.Builder()
        .setWidth(dp(120f))
        .setHeight(dp(36f))
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setClickable(click(action))
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(argb(if (primary) ACCENT else SURFACE))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(18f)).build())
                        .build(),
                )
                .build(),
        )
        .addContent(text(label, 14f, if (primary) ON_ACCENT else TEXT))
        .build()

    private fun click(action: String) = ModifiersBuilders.Clickable.Builder()
        .setId(action)
        .setOnClick(
            ActionBuilders.launchAction(
                ComponentName(this, MainActivity::class.java),
                mapOf(EXTRA_ACTION to ActionBuilders.stringExtra(action)),
            ),
        )
        .build()

    private val TEXT get() = getColor(R.color.text_primary)
    private val MUTED get() = getColor(R.color.text_muted)
    private val ACCENT get() = getColor(R.color.accent_light)
    private val ON_ACCENT get() = getColor(R.color.text_on_gradient)
    private val SURFACE get() = getColor(R.color.bg_glow)

    companion object {
        const val EXTRA_ACTION = "app.relentless.wear.TILE_ACTION"
        const val ACTION_START = "start"
        const val ACTION_CHOOSE = "choose"
        const val ACTION_OPEN = "open"
        private const val RESOURCES = "1"

        /** Asks for the tile to be drawn again, after the session changed. */
        fun refresh(context: Context) {
            runCatching { getUpdater(context).requestUpdate(SessionTile::class.java) }
        }
    }
}
