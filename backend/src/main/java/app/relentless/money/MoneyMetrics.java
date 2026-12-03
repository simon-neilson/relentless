package app.relentless.money;

import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.money.MoneyFigures.Acct;
import app.relentless.money.MoneyFigures.Cat;
import app.relentless.money.MoneyFigures.Reading;
import app.relentless.money.MoneyFigures.Totals;
import app.relentless.money.MoneyFigures.Txn;
import app.relentless.money.MoneyStarters.CategoryKind;
import app.relentless.stats.InvalidWindowException;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.MetricInfo;
import app.relentless.stats.source.MetricProvider;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Money as stats metrics (SPEC §5.5, §4.25), so a money goal is an ordinary goal: {@code
 * money.spent}, {@code money.spent.<category>}, {@code money.in}, {@code money.saved}, {@code
 * money.toSavings}, {@code money.balance.<account>}, {@code money.savings} and a budget's {@code
 * money.budget.<id>}, with {@code money.budget.<id>.<n>} for its limits in order, in the home currency
 * (dollars and cents, not cents). A category or account is named by its starter key or its name, with
 * underscores for spaces.
 *
 * <p>A day is given only when every account in the figure is covered for it (FR-MON-09), so days not
 * loaded yet are No data, never no spend. A balance is given only where one is on record or carried
 * from one (FR-MON-08). Nothing shows for anyone who hasn't turned Money on (FR-MON-01).
 */
@Component
class MoneyMetrics implements MetricProvider {

    static final String PREFIX = "money.";
    static final String SPENT = "money.spent";
    static final String IN = "money.in";
    static final String SAVED = "money.saved";
    static final String TO_SAVINGS = "money.toSavings";
    static final String SAVINGS = "money.savings";
    static final String BALANCE = "money.balance.";
    static final String BUDGET = "money.budget.";

    private final MoneyProperties properties;
    private final MoneyService money;
    private final MoneySettingsRepository settings;
    private final MoneyAccountRepository accounts;
    private final MoneyCategoryRepository categories;
    private final MoneyTransactionRepository transactions;
    private final MoneyBalanceRepository balances;
    private final MoneyBudgetRepository budgets;
    private final MoneyBudgetLimitRepository limits;

    MoneyMetrics(
            MoneyProperties properties,
            MoneyService money,
            MoneySettingsRepository settings,
            MoneyAccountRepository accounts,
            MoneyCategoryRepository categories,
            MoneyTransactionRepository transactions,
            MoneyBalanceRepository balances,
            MoneyBudgetRepository budgets,
            MoneyBudgetLimitRepository limits) {
        this.properties = properties;
        this.money = money;
        this.settings = settings;
        this.accounts = accounts;
        this.categories = categories;
        this.transactions = transactions;
        this.balances = balances;
        this.budgets = budgets;
        this.limits = limits;
    }

    @Override
    public boolean supports(String metric) {
        return metric.equals(SPENT)
                || (metric.startsWith(SPENT + ".") && metric.length() > SPENT.length() + 1)
                || metric.equals(IN)
                || metric.equals(SAVED)
                || metric.equals(TO_SAVINGS)
                || metric.equals(SAVINGS)
                || (metric.startsWith(BALANCE) && metric.length() > BALANCE.length())
                || (metric.startsWith(BUDGET) && metric.length() > BUDGET.length());
    }

    @Override
    public MetricInfo info(String metric) {
        String unit = "$";
        if (metric.equals(SPENT) || metric.startsWith(SPENT + ".")) {
            return new MetricInfo("Spending", unit, true);
        }
        if (metric.startsWith(BUDGET)) {
            return new MetricInfo("Budget", unit, true);
        }
        return switch (metric) {
            case IN -> new MetricInfo("Money in", unit, true);
            case SAVED -> new MetricInfo("Saved", unit, true);
            case TO_SAVINGS -> new MetricInfo("Moved to savings", unit, true);
            case SAVINGS -> new MetricInfo("Savings", unit, false);
            default -> new MetricInfo("Balance", unit, false);
        };
    }

    /** Spending and money in stop at the last day every account is covered for (FR-MON-09). */
    @Override
    public boolean stopsWhereComplete(String metric) {
        return supports(metric) && !metric.equals(SAVINGS) && !metric.startsWith(BALANCE);
    }

    @Override
    public List<DailyValue> daily(UUID userId, String metric, LocalDate from, LocalDate to) {
        if (!properties.enabled()
                || settings.findById(userId).map(s -> !s.isEnabled()).orElse(true)) {
            return List.of();
        }
        LocalDate today = money.today(userId);
        LocalDate last = to.isAfter(today) ? today : to;
        if (last.isBefore(from)) {
            return List.of();
        }
        List<MoneyAccount> open = accounts.findByUserIdOrderByCreatedAt(userId).stream()
                .filter(a -> a.getArchivedAt() == null)
                .toList();
        List<MoneyCategory> cats = categories.findByUserIdOrderByPosition(userId);
        List<Cat> catFigures = cats.stream()
                .map(c -> new Cat(c.getId(), c.getParentId(), c.getKind()))
                .toList();
        if (metric.equals(SAVINGS) || metric.startsWith(BALANCE)) {
            List<MoneyAccount> chosen = metric.equals(SAVINGS)
                    ? open.stream().filter(MoneyAccount::isCountsAsSavings).toList()
                    : List.of(account(open, metric.substring(BALANCE.length())));
            return balances(userId, chosen, from, last, today);
        }
        LocalDate judged =
                MoneyFigures.judgedTo(open.stream().map(MoneyMetrics::acct).toList(), today);
        if (judged == null || judged.isBefore(from)) {
            return List.of();
        }
        LocalDate end = judged.isBefore(last) ? judged : last;
        UUID category = metric.startsWith(SPENT + ".") ? category(cats, metric.substring(SPENT.length() + 1)) : null;
        Budget budget = metric.startsWith(BUDGET) ? budget(userId, metric, cats) : null;
        Map<LocalDate, List<Txn>> byDay = new HashMap<>();
        Map<UUID, MoneyAccount> byId = new HashMap<>();
        open.forEach(a -> byId.put(a.getId(), a));
        Map<UUID, CategoryKind> kinds = new HashMap<>();
        cats.forEach(c -> kinds.put(c.getId(), c.getKind()));
        Map<LocalDate, Long> toSavings = new HashMap<>();
        for (MoneyTransaction t : transactions.findByUserIdAndOccurredOnBetweenAndDeletedAtIsNull(userId, from, end)) {
            MoneyAccount a = byId.get(t.getAccountId());
            if (a == null) {
                continue;
            }
            UUID categoryId = t.getCategoryId();
            byDay.computeIfAbsent(t.getOccurredOn(), d -> new ArrayList<>())
                    .add(new Txn(
                            t.getAccountId(),
                            t.getOccurredOn(),
                            t.getAmountCents(),
                            categoryId,
                            t.getTransferPairId() != null));
            CategoryKind kind = categoryId == null ? null : kinds.get(categoryId);
            if (a.isCountsAsSavings() && kind != CategoryKind.INCOME && kind != CategoryKind.SPENDING) {
                toSavings.merge(t.getOccurredOn(), t.getAmountCents(), Long::sum);
            }
        }
        List<DailyValue> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(end); d = d.plusDays(1)) {
            long cents;
            if (metric.equals(TO_SAVINGS)) {
                cents = toSavings.getOrDefault(d, 0L);
            } else if (budget != null) {
                cents = budget.spent(MoneyFigures.totals(byDay.getOrDefault(d, List.of()), catFigures, d, d));
            } else {
                Totals totals = MoneyFigures.totals(byDay.getOrDefault(d, List.of()), catFigures, d, d);
                cents = switch (metric) {
                    case IN -> totals.inCents();
                    case SAVED -> totals.savedCents();
                    case SPENT -> totals.spentCents();
                    default -> totals.byCategory().getOrDefault(category, 0L);
                };
            }
            out.add(value(d, cents, d.equals(today)));
        }
        return out;
    }

    private List<DailyValue> balances(
            UUID userId, List<MoneyAccount> chosen, LocalDate from, LocalDate last, LocalDate today) {
        if (chosen.isEmpty()) {
            return List.of();
        }
        List<Reading> readings = balances.findByUserIdOrderByOnDate(userId).stream()
                .map(b -> new Reading(b.getAccountId(), b.getOnDate(), b.getBalanceCents()))
                .toList();
        List<Txn> txns = transactions.findByUserIdAndOccurredOnLessThanEqualAndDeletedAtIsNull(userId, last).stream()
                .map(t -> new Txn(t.getAccountId(), t.getOccurredOn(), t.getAmountCents(), null, false))
                .toList();
        List<DailyValue> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(last); d = d.plusDays(1)) {
            long total = 0;
            boolean known = true;
            for (MoneyAccount a : chosen) {
                LocalDate covered = a.isKeptByHand() ? today : a.getCoveredTo();
                Long balance =
                        covered == null || d.isAfter(covered) ? null : MoneyFigures.balance(acct(a), readings, txns, d);
                if (balance == null) {
                    known = false;
                    break;
                }
                total += balance;
            }
            if (known) {
                out.add(value(d, total, d.equals(today)));
            }
        }
        return out;
    }

    private static DailyValue value(LocalDate day, long cents, boolean partial) {
        return new DailyValue(day, cents / 100.0, ProvenanceMix.of(Provenance.PRECISE, 1), false, partial);
    }

    private static Acct acct(MoneyAccount a) {
        return new Acct(a.getId(), a.isKeptByHand(), a.getCoveredTo(), a.getOpeningBalanceCents(), a.getOpeningOn());
    }

    /**
     * A budget's figure, or one of its limits'. A limit on a category counts its spending with its
     * children's; everything else is the spending no other limit counts, and a budget with it counts
     * all spending.
     *
     * @param part the limit read, in order; null for the whole budget
     */
    record Budget(List<@Nullable UUID> categories, @Nullable Integer part, Map<UUID, UUID> parents) {

        long spent(Totals totals) {
            List<UUID> top = categories.stream()
                    .filter(c -> c != null && !underAnother(c))
                    .map(c -> (UUID) c)
                    .toList();
            long limited = top.stream()
                    .mapToLong(c -> totals.byCategory().getOrDefault(c, 0L))
                    .sum();
            long rest = totals.spentCents() - limited;
            if (part != null) {
                UUID c = categories.get(part);
                return c == null ? rest : totals.byCategory().getOrDefault(c, 0L);
            }
            return categories.contains(null) ? totals.spentCents() : limited;
        }

        private boolean underAnother(UUID category) {
            UUID at = parents.get(category);
            for (int i = 0; at != null && i < 10; i++) {
                if (categories.contains(at)) {
                    return true;
                }
                at = parents.get(at);
            }
            return false;
        }
    }

    private Budget budget(UUID userId, String metric, List<MoneyCategory> cats) {
        String[] parts = metric.substring(BUDGET.length()).split("\\.", -1);
        MoneyBudget found = budgets.findByUserIdOrderByCreatedAt(userId).stream()
                .filter(b -> MoneyBudget.key(b.getId()).equals(parts[0]))
                .findFirst()
                .orElseThrow(() -> new InvalidWindowException("There's no budget " + parts[0] + "."));
        List<@Nullable UUID> limited = new ArrayList<>();
        for (MoneyBudgetLimit l : limits.findByBudgetIdOrderByPosition(found.getId())) {
            limited.add(l.getCategoryId());
        }
        Integer part = null;
        if (parts.length > 1) {
            try {
                part = Integer.valueOf(parts[1]);
            } catch (NumberFormatException e) {
                part = -1;
            }
            if (parts.length > 2 || part < 0 || part >= limited.size()) {
                throw new InvalidWindowException("There's no limit " + parts[1] + " in that budget.");
            }
        }
        Map<UUID, UUID> parents = new HashMap<>();
        for (MoneyCategory c : cats) {
            if (c.getParentId() != null) {
                parents.put(c.getId(), c.getParentId());
            }
        }
        return new Budget(limited, part, parents);
    }

    private static @Nullable UUID category(List<MoneyCategory> cats, String name) {
        String wanted = name.replace('_', ' ').strip().toLowerCase(Locale.ROOT);
        for (MoneyCategory c : cats) {
            String key = c.getStarterKey();
            if ((key != null && key.equals(name))
                    || c.getName().toLowerCase(Locale.ROOT).equals(wanted)) {
                return c.getId();
            }
        }
        throw new InvalidWindowException("There's no money category " + name + ".");
    }

    private static MoneyAccount account(List<MoneyAccount> open, String name) {
        String wanted = name.replace('_', ' ').strip().toLowerCase(Locale.ROOT);
        return open.stream()
                .filter(a -> a.getName().toLowerCase(Locale.ROOT).equals(wanted))
                .findFirst()
                .orElseThrow(() -> new InvalidWindowException("There's no money account " + name + "."));
    }
}
