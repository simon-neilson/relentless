package app.relentless.goals;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.context.targets.StatsTargets;
import app.relentless.context.targets.TargetService;
import app.relentless.goals.GoalsApi.TodayCard;
import app.relentless.goals.GoalsApi.TodayLayout;
import app.relentless.logging.EntryService;
import app.relentless.settings.SettingsService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Which of Today's standard cards show, and in what order (FR-GOAL-06), and the Metrics card's
 * tiles (FR-TRD-09). Saved to the account, so the layout follows the user to a new phone. Cards the
 * app knows that aren't saved yet show, in their default place.
 *
 * <p>Today's food cards (Calories left, the energy ring and Macros) are optional depth (FR-TRD-12):
 * unless the person has set one themselves, it shows only while food is part of how they use the app.
 */
@Service
public class TodayLayouts {

    /**
     * Today's standard cards, in their default order: what's left first, then a line from the coach, then
     * how the day stands (SPEC §7.4). The same as the app's {@code defaultTodayCards}. Your week
     * ({@link #RECAP}) comes first, and only shows in the first days of a week (FR-COACH-11).
     */
    static final List<String> DEFAULT_ORDER =
            List.of("recap", "budget", "coach", "energy", "macros", "metrics", "session", "timeline");

    /**
     * Your week's card (FR-COACH-11). A layout saved before it existed gets it first, not last,
     * since it leads Today in the days it shows.
     */
    static final String RECAP = "recap";

    /** The cards that show only while food is part of how the person uses the app (FR-TRD-12). */
    static final Set<String> FOOD_CARDS = Set.of("budget", "energy", "macros");

    /** The card the Metrics card grew from, with sleep and resting heart rate (FR-TRD-09). */
    static final String VITALS = "vitals";

    /** The most tiles the Metrics card holds. */
    static final int MAX_METRICS = 12;

    /** The tiles of the two cards the Metrics card replaced, the first's then the second's. */
    static final List<String> METRICS_TILES = List.of("measurement.weight", "measurement.waist", "activity.steps");

    static final List<String> VITALS_TILES = List.of("sleep.duration", "heart.resting");

    /** The saved layout is encrypted with the person's key (SPEC FR-KEY-01). */
    static final String CARDS = "today_layout.cards";

    static final String METRICS = "today_layout.metrics";

    private final JdbcTemplate jdbc;
    private final SealedValues sealed;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;
    private final EntryService entries;
    private final TargetService targets;
    private final SettingsService settings;

    TodayLayouts(
            JdbcTemplate jdbc,
            SealedValues sealed,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json,
            EntryService entries,
            TargetService targets,
            SettingsService settings) {
        this.jdbc = jdbc;
        this.sealed = sealed;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
        this.entries = entries;
        this.targets = targets;
        this.settings = settings;
    }

    @Transactional
    public TodayLayout get(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return getBound(userId);
    }

    TodayLayout getBound(UUID userId) {
        Stored stored = stored(userId);
        return resolve(stored.cards(), stored.metrics(), foodInUse(userId));
    }

    /** As {@link #foodInUse}, binding the user: for the coach's facts (FR-COACH-10). */
    @Transactional(readOnly = true)
    public boolean foodInUseFor(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return foodInUse(userId);
    }

    /**
     * Whether food is part of how the person uses the app (FR-TRD-12): food logged on any day in the
     * last {@code today.foodRecentDays}, or an active goal on energy, a deficit or a macro.
     */
    public boolean foodInUse(UUID userId) {
        LocalDate today = entries.currentDay(userId);
        int days = settings.value(userId, "today.foodRecentDays").asInt();
        Boolean logged = jdbc.queryForObject("""
                select exists (select 1 from food_entry
                               where user_id = ? and deleted_at is null and occurred_on between ? and ?)
                """, Boolean.class, userId, today.minusDays(Math.max(0, days - 1)), today);
        if (Boolean.TRUE.equals(logged)) {
            return true;
        }
        return targets.goalsBound(userId, today).stream()
                .map(goal -> goal.target().metric())
                .anyMatch(TodayLayouts::isFoodGoal);
    }

    /** A goal on energy eaten, a deficit or the balance, or a macro: one Today's food cards show. */
    static boolean isFoodGoal(String targetMetric) {
        if (StatsTargets.isDeficit(targetMetric)) {
            return true;
        }
        return StatsTargets.statsMetric(targetMetric)
                .map(m -> m.startsWith("intake.") || m.startsWith("energy."))
                .orElse(false);
    }

    /**
     * Saves the layout. A card listed twice keeps its first place, as does a tile. Tiles left out
     * keep what's saved. A card saved with {@code auto} true keeps following its rule; otherwise its
     * {@code shown} is the person's own choice.
     */
    @Transactional
    public TodayLayout put(UUID userId, TodayLayout layout) {
        rowLevelSecurity.bindUser(userId);
        Set<String> seen = new LinkedHashSet<>();
        List<TodayCard> cards = new ArrayList<>();
        for (TodayCard card : layout.cards()) {
            if (seen.add(card.key())) {
                cards.add(new TodayCard(card.key(), card.shown(), card.isAuto() ? Boolean.TRUE : null));
            }
        }
        List<String> metrics = layout.metrics() == null
                ? stored(userId).metrics()
                : List.copyOf(new LinkedHashSet<>(layout.metrics()));
        jdbc.update(
                """
                insert into today_layout (user_id, cards, metrics) values (?, ?, ?)
                on conflict (user_id) do update
                    set cards = excluded.cards, metrics = excluded.metrics, updated_at = now()
                """,
                userId,
                sealed.seal(userId, CARDS, json.writeValueAsString(cards)),
                metrics == null ? null : sealed.seal(userId, METRICS, json.writeValueAsString(metrics)));
        return resolve(cards, metrics, foodInUse(userId));
    }

    private record Stored(List<TodayCard> cards, List<String> metrics) {}

    private Stored stored(UUID userId) {
        List<Map<String, Object>> rows =
                jdbc.queryForList("select cards, metrics from today_layout where user_id = ?", userId);
        if (rows.isEmpty()) {
            return new Stored(List.of(), null);
        }
        Map<String, Object> row = rows.getFirst();
        List<TodayCard> cards =
                json.readValue(sealed.text(userId, CARDS, row.get("cards")), new TypeReference<List<TodayCard>>() {});
        String metrics = sealed.text(userId, METRICS, row.get("metrics"));
        return new Stored(
                cards, metrics == null ? null : json.readValue(metrics, new TypeReference<List<String>>() {}));
    }

    /**
     * The layout as the app shows it: the saved cards, then any default card missing from them,
     * shown; and the saved tiles, or the defaults worked out from the cards.
     */
    static TodayLayout resolve(List<TodayCard> saved, List<String> metrics, boolean foodInUse) {
        List<TodayCard> cards = new ArrayList<>();
        for (TodayCard card : withDefaults(saved)) {
            cards.add(card.isAuto() ? new TodayCard(card.key(), foodInUse, true) : card);
        }
        return new TodayLayout(cards, metrics != null ? metrics : defaultMetrics(saved), foodInUse);
    }

    /**
     * The saved cards, then any default card missing from them, shown. The old sleep and heart
     * rate card is folded into the Metrics card, which shows if either did (FR-TRD-09).
     */
    static List<TodayCard> withDefaults(List<TodayCard> saved) {
        boolean vitalsShown = saved.stream().anyMatch(c -> c.key().equals(VITALS) && c.shown());
        List<TodayCard> all = new ArrayList<>();
        for (TodayCard card : saved) {
            if (card.key().equals(VITALS)) {
                continue;
            }
            all.add(card.key().equals("metrics") && vitalsShown ? new TodayCard("metrics", true) : card);
        }
        Set<String> keys = new LinkedHashSet<>(all.stream().map(TodayCard::key).toList());
        if (!keys.contains(RECAP)) {
            all.addFirst(new TodayCard(RECAP, true));
            keys.add(RECAP);
        }
        for (String key : DEFAULT_ORDER) {
            if (!keys.contains(key)) {
                // A food card nobody has set follows its rule (FR-TRD-12).
                all.add(FOOD_CARDS.contains(key) ? new TodayCard(key, true, true) : new TodayCard(key, true));
            }
        }
        return all;
    }

    /**
     * The tiles before any are chosen: the old weight, waist and steps card's if it showed, then
     * the old sleep and resting heart rate card's if it showed. Both show unless hidden, and with
     * both hidden it's all five.
     */
    static List<String> defaultMetrics(List<TodayCard> saved) {
        List<String> tiles = new ArrayList<>();
        if (shown(saved, "metrics")) {
            tiles.addAll(METRICS_TILES);
        }
        if (shown(saved, VITALS)) {
            tiles.addAll(VITALS_TILES);
        }
        // Both hidden: the card is hidden, and has all five should it be shown again.
        if (tiles.isEmpty()) {
            tiles.addAll(METRICS_TILES);
            tiles.addAll(VITALS_TILES);
        }
        return tiles;
    }

    private static boolean shown(List<TodayCard> saved, String key) {
        return saved.stream()
                .filter(c -> c.key().equals(key))
                .findFirst()
                .map(TodayCard::shown)
                .orElse(true);
    }
}
