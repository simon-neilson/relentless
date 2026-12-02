package app.relentless.sessions;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.sessions.SessionCategoriesApi.ArrangeSessionMenuRequest;
import app.relentless.sessions.SessionCategoriesApi.SessionMenuEntry;
import app.relentless.sessions.SessionCategoriesApi.SessionMenuItem;
import app.relentless.sessions.SessionCategoriesApi.SessionMenuView;
import app.relentless.stats.StatsApi.MetricDays;
import app.relentless.stats.StatsService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Your categories in the menu, and your main type (FR-TRN-46, D48). Nothing is assumed: a new
 * person's menu is empty until they choose in setup. Someone who has never arranged it sees the
 * categories they've had a session in over the last 90 days, the busiest first, so the menu follows
 * what they do. Once arranged, it's theirs, and a category joins it only when they add a type to it.
 */
@Service
public class SessionMenu {

    /** How far back the menu looks for someone who hasn't arranged it. */
    static final String LOOK_BACK = "last:90";

    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final SessionRegistryService registries;
    private final StatsService stats;

    SessionMenu(
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            SessionRegistryService registries,
            StatsService stats) {
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.registries = registries;
        this.stats = stats;
    }

    /** The menu as it stands. */
    @Transactional
    public SessionMenuView menu(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        registries.seed(userId);
        return view(userId);
    }

    /** Sets the whole menu, in order. Every category left out is taken out of it. */
    @Transactional
    public SessionMenuView arrange(UUID userId, ArrangeSessionMenuRequest request) {
        rowLevelSecurity.bindUser(userId);
        registries.seed(userId);
        SessionRegistry registry = registries.registry(userId);
        Map<UUID, SessionRegistry.Category> live = new HashMap<>();
        registry.categories().stream().filter(c -> !c.archived()).forEach(c -> live.put(c.id(), c));
        Set<UUID> seen = new HashSet<>();
        for (SessionMenuEntry entry : request.categories()) {
            SessionRegistry.Category category = live.get(entry.categoryId());
            if (category == null) {
                throw invalid("One of those isn't a category of yours.");
            }
            if (!seen.add(entry.categoryId())) {
                throw invalid("Each category goes in the menu once.");
            }
            if (entry.mainTypeId() != null
                    && registry.typesIn(category).stream()
                            .noneMatch(t -> !t.archived() && t.id().equals(entry.mainTypeId()))) {
                throw invalid("A category's main type must be one of its own.");
            }
        }
        Query clear = entityManager.createNativeQuery("""
                update {h-schema}session_category set menu_position = null, menu_hidden = true, updated_at = now()
                where user_id = :user
                """);
        clear.setParameter("user", userId);
        clear.executeUpdate();
        int position = 0;
        for (SessionMenuEntry entry : request.categories()) {
            Query set = entityManager.createNativeQuery("""
                    update {h-schema}session_category
                    set menu_position = :position, menu_hidden = false,
                        main_type_id = coalesce(cast(:main as uuid), main_type_id), updated_at = now()
                    where user_id = :user and id = :id
                    """);
            set.setParameter("position", position++);
            set.setParameter(
                    "main",
                    entry.mainTypeId() == null ? null : entry.mainTypeId().toString());
            set.setParameter("user", userId);
            set.setParameter("id", entry.categoryId());
            set.executeUpdate();
        }
        entityManager.flush();
        return view(userId);
    }

    /**
     * A type was added to a category: the category joins the menu, at the end, unless it's there
     * already. Someone who hadn't arranged the menu keeps what they saw, with this one after it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void typeAdded(UUID userId, UUID categoryId) {
        List<Row> rows = rows(userId);
        boolean arranged = rows.stream().anyMatch(r -> r.position() != null);
        if (rows.stream().anyMatch(r -> r.id().equals(categoryId) && r.position() != null)) {
            return;
        }
        List<UUID> order = new ArrayList<>();
        if (arranged) {
            rows.stream()
                    .filter(r -> r.position() != null)
                    .sorted(Comparator.comparingInt(Row::position))
                    .forEach(r -> order.add(r.id()));
        } else {
            view(userId).categories().forEach(item -> order.add(item.categoryId()));
        }
        if (!order.contains(categoryId)) {
            order.add(categoryId);
        }
        int position = 0;
        for (UUID id : order) {
            Query set = entityManager.createNativeQuery("""
                    update {h-schema}session_category set menu_position = :position, menu_hidden = false,
                        updated_at = now()
                    where user_id = :user and id = :id
                    """);
            set.setParameter("position", position++);
            set.setParameter("user", userId);
            set.setParameter("id", id);
            set.executeUpdate();
        }
    }

    private SessionMenuView view(UUID userId) {
        SessionRegistry registry = registries.registry(userId);
        List<Row> rows = rows(userId);
        Map<UUID, Row> byId = new HashMap<>();
        rows.forEach(r -> byId.put(r.id(), r));
        List<SessionRegistry.Category> live = registry.categories().stream()
                .filter(c -> !c.archived() && byId.containsKey(c.id()))
                .toList();
        boolean arranged = rows.stream().anyMatch(r -> r.position() != null);
        Map<String, Integer> days = arranged ? Map.of() : days(userId, registry, live);
        List<SessionRegistry.Category> shown;
        if (arranged) {
            shown = live.stream()
                    .filter(c -> byId.get(c.id()).position() != null)
                    .sorted(Comparator.comparingInt(c -> byId.get(c.id()).position()))
                    .toList();
        } else {
            shown = live.stream()
                    .filter(c -> !byId.get(c.id()).hidden() && days.getOrDefault(metric(c, null), 0) > 0)
                    .sorted(Comparator.comparingInt((SessionRegistry.Category c) -> -days.get(metric(c, null))))
                    .toList();
        }
        List<SessionMenuItem> items = new ArrayList<>();
        for (SessionRegistry.Category c : shown) {
            SessionRegistry.Type main = main(registry, c, byId.get(c.id()).mainTypeId(), days);
            items.add(new SessionMenuItem(
                    c.id(),
                    c.key(),
                    c.name(),
                    c.icon(),
                    main == null ? null : main.id(),
                    main == null ? null : main.name()));
        }
        return new SessionMenuView(
                items, arranged, items.isEmpty() ? null : items.getFirst().mainTypeId());
    }

    /**
     * A category's main type: the one chosen, else the one with the most days of sessions lately,
     * else its first.
     */
    private static SessionRegistry.Type main(
            SessionRegistry registry, SessionRegistry.Category c, UUID chosen, Map<String, Integer> days) {
        List<SessionRegistry.Type> types =
                registry.typesIn(c).stream().filter(t -> !t.archived()).toList();
        return types.stream()
                .filter(t -> t.id().equals(chosen))
                .findFirst()
                .or(() -> types.stream()
                        .filter(t -> days.getOrDefault(metric(c, t), 0) > 0)
                        .max(Comparator.comparingInt(t -> days.get(metric(c, t)))))
                .or(() -> types.stream().findFirst())
                .orElse(null);
    }

    /** Days with a session over the look-back, by category and by type. */
    private Map<String, Integer> days(
            UUID userId, SessionRegistry registry, List<SessionRegistry.Category> categories) {
        List<String> wanted = new ArrayList<>();
        for (SessionRegistry.Category c : categories) {
            wanted.add(metric(c, null));
            registry.typesIn(c).stream().filter(t -> !t.archived()).forEach(t -> wanted.add(metric(c, t)));
        }
        Map<String, Integer> days = new HashMap<>();
        for (MetricDays d : stats.withData(userId, wanted, LOOK_BACK).metrics()) {
            days.put(d.metric(), d.days());
        }
        return days;
    }

    private static String metric(SessionRegistry.Category c, SessionRegistry.Type t) {
        return SessionRegistry.PREFIX + c.key() + (t == null ? "" : "." + t.key()) + "." + SessionRegistry.DAYS;
    }

    private record Row(UUID id, Integer position, boolean hidden, UUID mainTypeId) {}

    private List<Row> rows(UUID userId) {
        Query q = entityManager.createNativeQuery("""
                select id, menu_position, menu_hidden, main_type_id
                from {h-schema}session_category where user_id = :user
                """);
        q.setParameter("user", userId);
        List<Row> rows = new ArrayList<>();
        for (Object o : q.getResultList()) {
            Object[] r = (Object[]) o;
            rows.add(new Row(
                    (UUID) r[0], r[1] == null ? null : ((Number) r[1]).intValue(), (Boolean) r[2], (UUID) r[3]));
        }
        return rows;
    }

    private static ErrorResponseException invalid(String detail) {
        return Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }
}
