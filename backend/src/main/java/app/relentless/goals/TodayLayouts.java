package app.relentless.goals;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.goals.GoalsApi.TodayCard;
import app.relentless.goals.GoalsApi.TodayLayout;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Which of Today's standard cards show, and in what order (FR-GOAL-06). Saved to the account, so
 * the layout follows the user to a new phone. Cards the app knows that aren't saved yet show, in
 * their default place.
 */
@Service
public class TodayLayouts {

    /**
     * Today's standard cards, in their default order: what's left first, then a line from the coach, then
     * how the day stands (SPEC §7.4). The same as the app's {@code defaultTodayCards}.
     */
    static final List<String> DEFAULT_ORDER =
            List.of("budget", "coach", "energy", "macros", "metrics", "vitals", "session", "timeline");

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
        List<String> stored =
                jdbc.queryForList("select cards::text from today_layout where user_id = ?", String.class, userId);
        List<TodayCard> saved = stored.isEmpty()
                ? List.of()
                : json.readValue(stored.getFirst(), new TypeReference<List<TodayCard>>() {});
        return new TodayLayout(withDefaults(saved));
    }

    /** Saves the layout. A card listed twice keeps its first place. */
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
        jdbc.update("""
                insert into today_layout (user_id, cards) values (?, ?::jsonb)
                on conflict (user_id) do update set cards = excluded.cards, updated_at = now()
                """, userId, json.writeValueAsString(cards));
        return new TodayLayout(withDefaults(cards));
    }

    /** The saved cards, then any default card missing from them, shown. */
    static List<TodayCard> withDefaults(List<TodayCard> saved) {
        List<TodayCard> all = new ArrayList<>(saved);
        Set<String> keys =
                new LinkedHashSet<>(saved.stream().map(TodayCard::key).toList());
        for (String key : DEFAULT_ORDER) {
            if (!keys.contains(key)) {
                all.add(new TodayCard(key, true));
            }
        }
        return all;
    }
}
