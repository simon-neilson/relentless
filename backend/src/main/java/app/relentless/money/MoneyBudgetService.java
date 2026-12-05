package app.relentless.money;

import app.relentless.common.web.Problems;
import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.context.targets.TargetService;
import app.relentless.context.targets.TargetsApi;
import app.relentless.goals.GoalParts;
import app.relentless.money.MoneyApi.MoneyBudgetLimitView;
import app.relentless.money.MoneyApi.MoneyBudgetLimitsRequest;
import app.relentless.money.MoneyApi.MoneyBudgetRequest;
import app.relentless.money.MoneyApi.MoneyBudgetView;
import app.relentless.money.MoneyApi.MoneyBudgetsResponse;
import app.relentless.money.MoneyStarters.CategoryKind;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Budgets (FR-MON-11): one goal with many category limits. The goal is an ordinary target reading
 * {@code money.budget.<id>}, at most the sum of the limits, so Today, Goals, To check, the coach and
 * Your week judge it like any goal, and it counts once toward {@code goals.maxActive}. Its limits
 * come back to Goals as its parts, each judged on its own.
 */
@Service
public class MoneyBudgetService implements GoalParts {

    private final MoneyService money;
    private final MoneyBudgetRepository budgets;
    private final MoneyBudgetLimitRepository limits;
    private final MoneyCategoryRepository categories;
    private final TargetService targets;

    MoneyBudgetService(
            MoneyService money,
            MoneyBudgetRepository budgets,
            MoneyBudgetLimitRepository limits,
            MoneyCategoryRepository categories,
            TargetService targets) {
        this.money = money;
        this.budgets = budgets;
        this.limits = limits;
        this.categories = categories;
        this.targets = targets;
    }

    @Transactional(readOnly = true)
    public MoneyBudgetsResponse list(UUID userId) {
        money.on(userId);
        return new MoneyBudgetsResponse(budgets.findByUserIdOrderByCreatedAt(userId).stream()
                .map(this::view)
                .toList());
    }

    @Transactional(readOnly = true)
    public MoneyBudgetView get(UUID userId, UUID id) {
        money.on(userId);
        return view(budget(userId, id));
    }

    /** A new budget, with its goal in the section given. */
    @Transactional
    public MoneyBudgetView create(UUID userId, MoneyBudgetRequest request) {
        money.on(userId);
        TargetCadence cadence = request.cadence() == null ? TargetCadence.MONTHLY : request.cadence();
        if (cadence != TargetCadence.MONTHLY && cadence != TargetCadence.WEEKLY) {
            throw Problems.badRequest("A budget runs each money month or each week.");
        }
        long total = check(userId, request.limits());
        UUID id = UUID.randomUUID();
        TargetsApi.Target goal = targets.create(
                userId,
                request.sectionId(),
                new TargetsApi.CreateTargetRequest(
                        request.name(),
                        MoneyMetrics.BUDGET + MoneyBudget.key(id),
                        TargetComparator.AT_MOST,
                        dollars(total),
                        null,
                        "$",
                        cadence,
                        null,
                        null));
        MoneyBudget budget = budgets.save(new MoneyBudget(id, userId, goal.id()));
        save(userId, budget, request.limits());
        return view(budget);
    }

    /** Replaces a budget's limits, and moves its goal's target to their sum. */
    @Transactional
    public MoneyBudgetView updateLimits(UUID userId, UUID id, MoneyBudgetLimitsRequest request) {
        money.on(userId);
        MoneyBudget budget = budget(userId, id);
        long total = check(userId, request.limits());
        limits.deleteAll(limits.findByBudgetIdOrderByPosition(budget.getId()));
        limits.flush();
        save(userId, budget, request.limits());
        TargetsApi.Target goal = targets.get(userId, budget.getTargetId());
        targets.update(
                userId,
                goal.id(),
                new TargetsApi.UpdateTargetRequest(
                        goal.version(), null, null, null, dollars(total), null, null, null, null, null));
        return view(budget);
    }

    /** Removes a budget and its goal. */
    @Transactional
    public void delete(UUID userId, UUID id) {
        money.on(userId);
        targets.delete(userId, budget(userId, id).getTargetId());
    }

    /** A budget's limits, as parts of its goal: each judged on its own (FR-MON-11). */
    @Override
    public List<Part> parts(UUID userId, String metric) {
        if (!metric.startsWith(MoneyMetrics.BUDGET)
                || metric.substring(MoneyMetrics.BUDGET.length()).contains(".")) {
            return List.of();
        }
        String key = metric.substring(MoneyMetrics.BUDGET.length());
        Optional<MoneyBudget> found = budgets.findByUserIdOrderByCreatedAt(userId).stream()
                .filter(b -> MoneyBudget.key(b.getId()).equals(key))
                .findFirst();
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, MoneyCategory> cats = categories.findByUserIdOrderByPosition(userId).stream()
                .collect(Collectors.toMap(MoneyCategory::getId, Function.identity()));
        List<MoneyBudgetLimit> rows =
                limits.findByBudgetIdOrderByPosition(found.get().getId());
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            MoneyBudgetLimit l = rows.get(i);
            MoneyCategory c = l.getCategoryId() == null ? null : cats.get(l.getCategoryId());
            String name = c == null ? "Everything else" : c.getName();
            parts.add(new Part(name, metric + "." + i, l.getLimitCents() / 100.0));
        }
        return parts;
    }

    private long check(UUID userId, List<MoneyBudgetLimitView> wanted) {
        Set<@Nullable UUID> seen = new HashSet<>();
        long total = 0;
        for (MoneyBudgetLimitView l : wanted) {
            if (!seen.add(l.categoryId())) {
                throw Problems.badRequest(
                        l.categoryId() == null
                                ? "A budget has one limit for everything else."
                                : "A budget has one limit for each category.");
            }
            if (l.categoryId() != null) {
                MoneyCategory c = categories
                        .findByIdAndUserId(l.categoryId(), userId)
                        .orElseThrow(() -> Problems.badRequest("There's no such category."));
                if (c.getKind() != CategoryKind.SPENDING) {
                    throw Problems.badRequest("A budget limits spending categories.");
                }
            }
            total += l.limitCents();
        }
        return total;
    }

    private void save(UUID userId, MoneyBudget budget, List<MoneyBudgetLimitView> wanted) {
        List<MoneyBudgetLimit> rows = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            MoneyBudgetLimitView l = wanted.get(i);
            rows.add(
                    new MoneyBudgetLimit(UUID.randomUUID(), userId, budget.getId(), l.categoryId(), l.limitCents(), i));
        }
        limits.saveAll(rows);
    }

    private MoneyBudget budget(UUID userId, UUID id) {
        return budgets.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("There's no such budget."));
    }

    private MoneyBudgetView view(MoneyBudget b) {
        List<MoneyBudgetLimitView> ls = limits.findByBudgetIdOrderByPosition(b.getId()).stream()
                .map(l -> new MoneyBudgetLimitView(l.getCategoryId(), l.getLimitCents()))
                .toList();
        long total = ls.stream().mapToLong(MoneyBudgetLimitView::limitCents).sum();
        return new MoneyBudgetView(b.getId(), b.getTargetId(), b.metric(), ls, total);
    }

    private static BigDecimal dollars(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    /** For the data export (FR-MON-15). */
    List<Map<String, Object>> export(UUID userId) {
        return budgets.findByUserIdOrderByCreatedAt(userId).stream()
                .map(b -> Map.<String, Object>of("budget", view(b)))
                .toList();
    }
}
