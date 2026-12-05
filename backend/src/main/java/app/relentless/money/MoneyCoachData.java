package app.relentless.money;

import app.relentless.money.MoneyFigures.Acct;
import app.relentless.money.MoneyFigures.Totals;
import app.relentless.money.MoneyPeriods.Period;
import app.relentless.stats.ResolvedWindow;
import app.relentless.stats.Window;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * What the coach may see of a person's money (FR-MON-14, FR-MON-15): figures worked out by code, and
 * records with their cleaned descriptions only. Nothing is given while Money is off or the person has
 * turned off Coach can see your money. Records from a bank feed are left out, figures aside, until the
 * legal check says CDR data may go to an AI provider (FR-MON-17).
 */
@Service
public class MoneyCoachData {

    /** The most records one call returns, newest first. */
    static final int MAX_RECORDS = 150;

    private final MoneyService money;

    MoneyCoachData(MoneyService money) {
        this.money = money;
    }

    /**
     * Spending and money in by category, saved, and each account's balance and covered-to date, for a
     * window (null for this money month).
     */
    @Transactional(readOnly = true)
    public Map<String, Object> figures(UUID userId, @Nullable String window) {
        MoneySettings s = seen(userId);
        if (s == null) {
            return unavailable();
        }
        LocalDate today = money.today(userId);
        MoneyService.Data data = money.data(userId, today);
        Period period = period(window, s, today, data);
        LocalDate end = period.to().isAfter(today) ? today : period.to();
        List<Acct> live = new ArrayList<>();
        List<Map<String, Object>> accounts = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (MoneyAccount a : data.accounts()) {
            if (a.getArchivedAt() != null) {
                continue;
            }
            Acct acct = MoneyService.acct(a);
            live.add(acct);
            LocalDate covered = a.getCoveredTo();
            if (!a.isKeptByHand() && (covered == null || covered.isBefore(end))) {
                missing.add(a.getName());
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("name", a.getName());
            view.put("kind", a.getKind());
            view.put("countsAsSavings", a.isCountsAsSavings());
            view.put("keptByHand", a.isKeptByHand());
            view.put("coveredTo", a.isKeptByHand() ? today : covered);
            Long balance = MoneyFigures.balance(acct, readings(data, a.getId()), data.txns(), end);
            view.put("balanceOn", end);
            view.put("balance", dollars(balance));
            accounts.add(view);
        }
        LocalDate judged = MoneyFigures.judgedTo(live, end);
        if (judged != null && judged.isBefore(period.from())) {
            judged = null;
        }
        Totals totals = MoneyFigures.totals(data.txns(), data.cats(), period.from(), end);
        Map<UUID, MoneyCategory> categories = new HashMap<>();
        for (MoneyCategory c : data.categories()) {
            categories.put(c.getId(), c);
        }
        List<Map<String, Object>> byCategory = new ArrayList<>();
        totals.byCategory().entrySet().stream()
                .filter(e -> e.getValue() != 0)
                .sorted(Map.Entry.<UUID, Long>comparingByValue().reversed())
                .forEach(e -> {
                    MoneyCategory c = categories.get(e.getKey());
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("category", c == null ? "Other" : c.getName());
                    row.put("kind", c == null ? null : c.getKind().name());
                    row.put("amount", dollars(e.getValue()));
                    byCategory.add(row);
                });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("available", true);
        out.put("currency", s.getHomeCurrency());
        out.put("from", period.from());
        out.put("to", period.to());
        out.put("judgedTo", judged);
        out.put("notCoveredToTheEnd", missing);
        out.put("spent", dollars(totals.spentCents()));
        out.put("moneyIn", dollars(totals.inCents()));
        out.put("saved", dollars(totals.savedCents()));
        out.put("uncategorised", dollars(totals.uncategorisedCents()));
        out.put("byCategory", byCategory);
        out.put("accounts", accounts);
        return out;
    }

    /**
     * Records in a window, newest first, with cleaned descriptions only (FR-MON-07), optionally one
     * category's (by name) or those whose description holds some words.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> records(
            UUID userId, @Nullable String window, @Nullable String category, @Nullable String query) {
        MoneySettings s = seen(userId);
        if (s == null) {
            return unavailable();
        }
        LocalDate today = money.today(userId);
        MoneyService.Data data = money.data(userId, today);
        Period period = period(window, s, today, data);
        Map<UUID, String> categoryNames = new HashMap<>();
        for (MoneyCategory c : data.categories()) {
            categoryNames.put(c.getId(), c.getName());
        }
        Map<UUID, String> accountNames = new HashMap<>();
        for (MoneyAccount a : data.accounts()) {
            accountNames.put(a.getId(), a.getName());
        }
        String wantCategory = blank(category) ? null : category.strip().toLowerCase(Locale.ROOT);
        String words = blank(query) ? null : query.strip().toLowerCase(Locale.ROOT);
        List<MoneyTransaction> matching = new ArrayList<>();
        int leftOut = 0;
        for (MoneyTransaction t : data.records()) {
            if (!period.contains(t.getOccurredOn())) {
                continue;
            }
            String name = t.getCategoryId() == null ? null : categoryNames.get(t.getCategoryId());
            if (wantCategory != null
                    && (name == null || !name.toLowerCase(Locale.ROOT).equals(wantCategory))) {
                continue;
            }
            String description = t.getDescriptionClean();
            if (words != null
                    && (description == null
                            || !description.toLowerCase(Locale.ROOT).contains(words))) {
                continue;
            }
            // CDR data stays with code until the legal check (FR-MON-17).
            if (t.getSource() == MoneyTransaction.Source.FEED) {
                leftOut++;
                continue;
            }
            matching.add(t);
        }
        matching.sort(Comparator.comparing(MoneyTransaction::getOccurredOn).reversed());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (MoneyTransaction t : matching.subList(0, Math.min(MAX_RECORDS, matching.size()))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", t.getOccurredOn());
            row.put("amount", dollars(t.getAmountCents()));
            row.put("description", t.getDescriptionClean());
            row.put("category", t.getCategoryId() == null ? null : categoryNames.get(t.getCategoryId()));
            row.put("categoryConfirmed", t.isCategoryConfirmed());
            row.put("pending", t.isPending());
            row.put("transfer", t.getTransferPairId() != null);
            row.put("account", accountNames.get(t.getAccountId()));
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("available", true);
        out.put("currency", s.getHomeCurrency());
        out.put("from", period.from());
        out.put("to", period.to());
        out.put("records", rows);
        out.put("more", Math.max(0, matching.size() - MAX_RECORDS));
        out.put("fromBankFeedsLeftOut", leftOut);
        return out;
    }

    /** The person's settings when the coach may see their money, or null. */
    private @Nullable MoneySettings seen(UUID userId) {
        MoneySettings s;
        try {
            s = money.on(userId);
        } catch (ErrorResponseException e) {
            return null;
        }
        return s.isCoachCanSee() ? s : null;
    }

    private static Map<String, Object> unavailable() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("available", false);
        out.put(
                "reason",
                "Money is off, or the person has turned off Coach can see your money. Don't guess at their"
                        + " money; say it's not shared with you and that they can turn it on in Settings.");
        return out;
    }

    private static Period period(@Nullable String window, MoneySettings s, LocalDate today, MoneyService.Data data) {
        if (blank(window)) {
            return MoneyPeriods.monthOf(today, s.getMonthStartDay());
        }
        Optional<LocalDate> earliest =
                data.records().stream().map(MoneyTransaction::getOccurredOn).min(Comparator.naturalOrder());
        ResolvedWindow w;
        try {
            w = Window.parse(window).resolve(today, DayOfWeek.MONDAY, earliest);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                    "Can't read the window " + window + ". Use last:30, month:2026-11, range:FROM..TO, since:DATE or"
                            + " all, or null for this money month.");
        }
        return new Period(w.from(), w.to());
    }

    private static List<MoneyFigures.Reading> readings(MoneyService.Data data, UUID accountId) {
        return data.readings().stream()
                .filter(r -> r.accountId().equals(accountId))
                .toList();
    }

    private static @Nullable BigDecimal dollars(@Nullable Long cents) {
        return cents == null ? null : BigDecimal.valueOf(cents, 2);
    }

    private static boolean blank(@Nullable String text) {
        return text == null || text.isBlank();
    }
}
