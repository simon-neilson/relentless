package app.relentless.goals;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.goals.GoalsApi.TodayCard;
import app.relentless.goals.GoalsApi.TodayLayout;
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
 */
@Service
public class TodayLayouts {

    /**
     * Today's standard cards, in their default order: what's left first, then a line from the coach, then
     * how the day stands (SPEC §7.4). The same as the app's {@code defaultTodayCards}.
     */
    static final List<String> DEFAULT_ORDER =
            List.of("budget", "coach", "energy", "macros", "metrics", "session", "timeline");

    /** The card the Metrics card grew from, with sleep and resting heart rate (FR-TRD-09). */
    static final String VITALS = "vitals";

    /** The most tiles the Metrics card holds. */
    static final int MAX_METRICS = 12;

    /** The tiles of the two cards the Metrics card replaced, the first's then the second's. */
    static final List<String> METRICS_TILES = List.of("measurement.weight", "measurement.waist", "activity.steps");

    static final List<String> VITALS_TILES = List.of("sleep.duration", "heart.resting");

    private final JdbcTemplate jdbc;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;

    TodayLayouts(JdbcTemplate jdbc, RowLevelSecurity rowLevelSecurity, JsonMapper json) {
        this.jdbc = jdbc;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
    }

    @Transactional
    public TodayLayout get(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return getBound(userId);
    }

    TodayLayout getBound(UUID userId) {
        Stored stored = stored(userId);
        return resolve(stored.cards(), stored.metrics());
    }

    /**
     * Saves the layout. A card listed twice keeps its first place, as does a tile. Tiles left out
     * keep what's saved.
     */
    @Transactional
    public TodayLayout put(UUID userId, TodayLayout layout) {
        rowLevelSecurity.bindUser(userId);
        Set<String> seen = new LinkedHashSet<>();
        List<TodayCard> cards = new ArrayList<>();
        for (TodayCard card : layout.cards()) {
            if (seen.add(card.key())) {
                cards.add(new TodayCard(card.key(), card.shown()));
            }
        }
        List<String> metrics = layout.metrics() == null
                ? stored(userId).metrics()
                : List.copyOf(new LinkedHashSet<>(layout.metrics()));
        jdbc.update(
                """
                insert into today_layout (user_id, cards, metrics) values (?, ?::jsonb, ?::jsonb)
                on conflict (user_id) do update
                    set cards = excluded.cards, metrics = excluded.metrics, updated_at = now()
                """, userId, json.writeValueAsString(cards), metrics == null ? null : json.writeValueAsString(metrics));
        return resolve(cards, metrics);
    }

    private record Stored(List<TodayCard> cards, List<String> metrics) {}

    private Stored stored(UUID userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select cards::text as cards, metrics::text as metrics from today_layout where user_id = ?", userId);
        if (rows.isEmpty()) {
            return new Stored(List.of(), null);
        }
        Map<String, Object> row = rows.getFirst();
        List<TodayCard> cards = json.readValue((String) row.get("cards"), new TypeReference<List<TodayCard>>() {});
        String metrics = (String) row.get("metrics");
        return new Stored(
                cards, metrics == null ? null : json.readValue(metrics, new TypeReference<List<String>>() {}));
    }

    /**
     * The layout as the app shows it: the saved cards, then any default card missing from them,
     * shown; and the saved tiles, or the defaults worked out from the cards.
     */
    static TodayLayout resolve(List<TodayCard> saved, List<String> metrics) {
        return new TodayLayout(withDefaults(saved), metrics != null ? metrics : defaultMetrics(saved));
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
        for (String key : DEFAULT_ORDER) {
            if (!keys.contains(key)) {
                all.add(new TodayCard(key, true));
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
