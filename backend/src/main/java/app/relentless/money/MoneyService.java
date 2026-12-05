package app.relentless.money;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.money.MoneyApi.MoneyAccountKindView;
import app.relentless.money.MoneyApi.MoneyAccountRequest;
import app.relentless.money.MoneyApi.MoneyAccountView;
import app.relentless.money.MoneyApi.MoneyAccountsResponse;
import app.relentless.money.MoneyApi.MoneyBalanceRequest;
import app.relentless.money.MoneyApi.MoneyCategoriesResponse;
import app.relentless.money.MoneyApi.MoneyCategoryFigure;
import app.relentless.money.MoneyApi.MoneyCategoryRequest;
import app.relentless.money.MoneyApi.MoneyCategoryView;
import app.relentless.money.MoneyApi.MoneySettingsRequest;
import app.relentless.money.MoneyApi.MoneySettingsView;
import app.relentless.money.MoneyApi.MoneySummaryResponse;
import app.relentless.money.MoneyApi.MoneyTransactionRequest;
import app.relentless.money.MoneyApi.MoneyTransactionView;
import app.relentless.money.MoneyApi.MoneyTransactionsResponse;
import app.relentless.money.MoneyFigures.Acct;
import app.relentless.money.MoneyFigures.Cat;
import app.relentless.money.MoneyFigures.Reading;
import app.relentless.money.MoneyFigures.Totals;
import app.relentless.money.MoneyFigures.Txn;
import app.relentless.money.MoneyPeriods.Period;
import app.relentless.money.MoneyStarters.AccountKind;
import app.relentless.money.MoneyStarters.CategoryKind;
import app.relentless.money.MoneyStarters.StarterCategory;
import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionRegistryService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Money (SPEC §4.25): your settings, accounts, categories, records and balances, and the month's
 * figures. Every figure is worked out in code from what's on record (P2); nothing is estimated,
 * created or filled in (FR-MON-03). Everything is behind the operator's switch and the person's own.
 */
@Service
public class MoneyService {

    private static final int RECORDS_MAX_DAYS = 400;

    private final MoneyProperties properties;
    private final MoneyStarters starters;
    private final MoneySettingsRepository settings;
    private final MoneyAccountRepository accounts;
    private final MoneyCategoryRepository categories;
    private final MoneyTransactionRepository transactions;
    private final MoneyBalanceRepository balances;
    private final MoneyTransactionRevisionStore revisions;
    private final ChangesetService changesets;
    private final RowLevelSecurity rowLevelSecurity;
    private final AppUserRepository users;
    private final Clock clock;
    private final MoneyCategoriserFactory categoriser;
    private final SessionRegistryService sessions;

    MoneyService(
            MoneyProperties properties,
            MoneyStarters starters,
            MoneySettingsRepository settings,
            MoneyAccountRepository accounts,
            MoneyCategoryRepository categories,
            MoneyTransactionRepository transactions,
            MoneyBalanceRepository balances,
            MoneyTransactionRevisionStore revisions,
            ChangesetService changesets,
            RowLevelSecurity rowLevelSecurity,
            AppUserRepository users,
            Clock clock,
            MoneyCategoriserFactory categoriser,
            SessionRegistryService sessions) {
        this.properties = properties;
        this.starters = starters;
        this.settings = settings;
        this.accounts = accounts;
        this.categories = categories;
        this.transactions = transactions;
        this.balances = balances;
        this.revisions = revisions;
        this.changesets = changesets;
        this.rowLevelSecurity = rowLevelSecurity;
        this.users = users;
        this.clock = clock;
        this.categoriser = categoriser;
        this.sessions = sessions;
    }

    // --- Settings (FR-MON-01, FR-MON-10, FR-MON-15) ---

    @Transactional(readOnly = true)
    public MoneySettingsView settings(UUID userId) {
        available();
        rowLevelSecurity.bindUser(userId);
        return view(settings.findById(userId).orElseGet(() -> new MoneySettings(userId)));
    }

    /**
     * Turning Money on the first time copies the starter spending categories and the Money session
     * category; later versions add only what's new.
     */
    @Transactional
    public MoneySettingsView updateSettings(UUID userId, MoneySettingsRequest request) {
        Boolean rEnabled = request.enabled();
        Integer rMonthStartDay = request.monthStartDay();
        Boolean rCoachCanSee = request.coachCanSee();
        String rHomeCurrency = request.homeCurrency();
        available();
        rowLevelSecurity.bindUser(userId);
        MoneySettings s = settings.findById(userId).orElseGet(() -> new MoneySettings(userId));
        if (rEnabled != null) {
            s.setEnabled(rEnabled);
        }
        if (rMonthStartDay != null) {
            s.setMonthStartDay(rMonthStartDay);
        }
        if (rCoachCanSee != null) {
            s.setCoachCanSee(rCoachCanSee);
        }
        if (rHomeCurrency != null && !rHomeCurrency.equals(s.getHomeCurrency())) {
            if (!transactions.findByUserId(userId).isEmpty()) {
                throw Problems.conflict("The home currency can change only while there are no records.");
            }
            s.setHomeCurrency(rHomeCurrency);
        }
        settings.save(s);
        if (s.isEnabled()) {
            copyStarters(userId);
            // Looking after money is a session like any other (FR-MON-13): its category arrives now.
            sessions.seedNeeding(userId, SessionCatalog.MONEY);
        }
        return view(s);
    }

    private void copyStarters(UUID userId) {
        List<MoneyCategory> mine = categories.findByUserIdOrderByPosition(userId);
        Set<String> have = new HashSet<>();
        int position = 0;
        for (MoneyCategory c : mine) {
            if (c.getStarterKey() != null) {
                have.add(c.getStarterKey());
            }
            position = Math.max(position, c.getPosition() + 1);
        }
        Map<String, UUID> ids = new HashMap<>();
        for (MoneyCategory c : mine) {
            if (c.getStarterKey() != null) {
                ids.put(c.getStarterKey(), c.getId());
            }
        }
        List<MoneyCategory> added = new ArrayList<>();
        for (StarterCategory starter : starters.categories()) {
            if (have.contains(starter.key())) {
                continue;
            }
            UUID id = UUID.randomUUID();
            ids.put(starter.key(), id);
            added.add(new MoneyCategory(
                    id, userId, null, starter.name(), starter.kind(), starter.icon(), starter.key(), position++));
        }
        // Parents are set once every starter has an id, so a child can come before its parent.
        for (MoneyCategory c : added) {
            StarterCategory starter = starters.categories().stream()
                    .filter(sc -> sc.key().equals(c.getStarterKey()))
                    .findFirst()
                    .orElseThrow();
            if (starter.parent() != null) {
                c.setParentId(ids.get(starter.parent()));
            }
        }
        categories.saveAll(added);
    }

    private MoneySettingsView view(MoneySettings s) {
        return new MoneySettingsView(
                s.isEnabled(),
                s.getMonthStartDay(),
                s.isCoachCanSee(),
                s.getHomeCurrency(),
                starters.kinds().stream()
                        .map(k -> new MoneyAccountKindView(k.key(), k.name(), k.savings(), k.owed(), k.byHand()))
                        .toList());
    }

    // --- Accounts (FR-MON-02) ---

    @Transactional(readOnly = true)
    public MoneyAccountsResponse accounts(UUID userId) {
        on(userId);
        LocalDate today = today(userId);
        Data data = data(userId, today);
        return new MoneyAccountsResponse(
                data.accounts.stream().map(a -> accountView(a, data, today)).toList());
    }

    @Transactional
    public MoneyAccountView createAccount(UUID userId, MoneyAccountRequest request) {
        String rName = request.name();
        String rKind = request.kind();
        Boolean rCountsAsSavings = request.countsAsSavings();
        Boolean rKeptByHand = request.keptByHand();
        on(userId);
        if (rName == null || rName.isBlank() || rKind == null) {
            throw Problems.badRequest("A money account needs a name and a kind.");
        }
        AccountKind kind = kind(rKind);
        MoneyAccount a = new MoneyAccount(
                UUID.randomUUID(),
                userId,
                rName.strip(),
                kind.key(),
                rCountsAsSavings != null ? rCountsAsSavings : kind.savings(),
                rKeptByHand != null ? rKeptByHand : kind.byHand());
        a.setLast4(request.last4());
        opening(a, request);
        accounts.save(a);
        LocalDate today = today(userId);
        return accountView(a, data(userId, today), today);
    }

    @Transactional
    public MoneyAccountView updateAccount(UUID userId, UUID id, MoneyAccountRequest request) {
        String rName = request.name();
        String rKind = request.kind();
        Boolean rCountsAsSavings = request.countsAsSavings();
        Boolean rKeptByHand = request.keptByHand();
        String rLast4 = request.last4();
        Long rOpeningBalanceCents = request.openingBalanceCents();
        LocalDate rOpeningOn = request.openingOn();
        Boolean rArchived = request.archived();
        on(userId);
        MoneyAccount a = account(userId, id);
        if (rName != null) {
            if (rName.isBlank()) {
                throw Problems.badRequest("A money account needs a name.");
            }
            a.rename(rName.strip());
        }
        if (rKind != null) {
            a.setKind(kind(rKind).key());
        }
        if (rCountsAsSavings != null) {
            a.setCountsAsSavings(rCountsAsSavings);
        }
        if (rKeptByHand != null) {
            a.setKeptByHand(rKeptByHand);
        }
        if (rLast4 != null) {
            a.setLast4(rLast4.isEmpty() ? null : rLast4);
        }
        if (rOpeningBalanceCents != null || rOpeningOn != null) {
            opening(a, request);
        }
        if (rArchived != null) {
            if (rArchived) {
                a.archive(clock.instant());
            } else {
                a.restore();
            }
        }
        LocalDate today = today(userId);
        return accountView(a, data(userId, today), today);
    }

    private void opening(MoneyAccount a, MoneyAccountRequest request) {
        Long rOpeningBalanceCents = request.openingBalanceCents();
        LocalDate rOpeningOn = request.openingOn();
        if (rOpeningBalanceCents == null) {
            return;
        }
        if (rOpeningOn == null) {
            throw Problems.badRequest("An opening balance needs the day it was on.");
        }
        a.setOpening(rOpeningBalanceCents, rOpeningOn);
    }

    /** A balance read off the account: a real reading, which every later balance is carried from. */
    @Transactional
    public MoneyAccountView addBalance(UUID userId, UUID accountId, MoneyBalanceRequest request) {
        on(userId);
        MoneyAccount a = account(userId, accountId);
        LocalDate today = today(userId);
        if (request.onDate().isAfter(today)) {
            throw Problems.badRequest("A balance can't be read in the future.");
        }
        balances.save(new MoneyBalance(
                UUID.randomUUID(),
                userId,
                a.getId(),
                request.onDate(),
                request.balanceCents(),
                MoneyBalance.Source.TYPED));
        balances.flush();
        return accountView(a, data(userId, today), today);
    }

    // --- Categories (FR-MON-04) ---

    @Transactional(readOnly = true)
    public MoneyCategoriesResponse categories(UUID userId) {
        on(userId);
        return new MoneyCategoriesResponse(categories.findByUserIdOrderByPosition(userId).stream()
                .map(MoneyService::categoryView)
                .toList());
    }

    @Transactional
    public MoneyCategoryView createCategory(UUID userId, MoneyCategoryRequest request) {
        String rName = request.name();
        String rKind = request.kind();
        Integer rPosition = request.position();
        String rIcon = request.icon();
        on(userId);
        if (rName == null || rName.isBlank()) {
            throw Problems.badRequest("A category needs a name.");
        }
        List<MoneyCategory> mine = categories.findByUserIdOrderByPosition(userId);
        CategoryKind kind = rKind == null ? CategoryKind.SPENDING : categoryKind(rKind);
        UUID parent = request.parentId();
        if (parent != null) {
            checkParent(userId, null, parent);
        }
        int position = rPosition != null
                ? rPosition
                : mine.stream().mapToInt(MoneyCategory::getPosition).max().orElse(-1) + 1;
        MoneyCategory c = new MoneyCategory(
                UUID.randomUUID(),
                userId,
                parent,
                rName.strip(),
                kind,
                rIcon == null ? "circle-dashed" : rIcon,
                null,
                position);
        categories.save(c);
        return categoryView(c);
    }

    @Transactional
    public MoneyCategoryView updateCategory(UUID userId, UUID id, MoneyCategoryRequest request) {
        String rName = request.name();
        String rKind = request.kind();
        UUID rParentId = request.parentId();
        String rIcon = request.icon();
        Integer rPosition = request.position();
        Boolean rArchived = request.archived();
        on(userId);
        MoneyCategory c = category(userId, id);
        if (rName != null) {
            if (rName.isBlank()) {
                throw Problems.badRequest("A category needs a name.");
            }
            c.rename(rName.strip());
        }
        if (rKind != null) {
            c.setKind(categoryKind(rKind));
        }
        if (rParentId != null) {
            checkParent(userId, id, rParentId);
            c.setParentId(rParentId);
        }
        if (rIcon != null) {
            c.setIcon(rIcon);
        }
        if (rPosition != null) {
            c.setPosition(rPosition);
        }
        if (rArchived != null) {
            if (rArchived) {
                c.archive(clock.instant());
            } else {
                c.restore();
            }
        }
        return categoryView(c);
    }

    /** A parent must be your own, and a category can't sit under itself or one of its own children. */
    private void checkParent(UUID userId, @Nullable UUID self, UUID parentId) {
        Map<UUID, MoneyCategory> mine = new HashMap<>();
        for (MoneyCategory c : categories.findByUserIdOrderByPosition(userId)) {
            mine.put(c.getId(), c);
        }
        UUID at = parentId;
        int guard = 0;
        while (at != null) {
            MoneyCategory c = mine.get(at);
            if (c == null) {
                throw Problems.badRequest("That category isn't one of yours.");
            }
            if (at.equals(self) || guard++ > 16) {
                throw Problems.badRequest("A category can't sit under itself.");
            }
            at = c.getParentId();
        }
    }

    // --- Records (FR-MON-03, FR-MON-06) ---

    @Transactional(readOnly = true)
    public MoneyTransactionsResponse transactions(
            UUID userId, LocalDate from, LocalDate to, @Nullable UUID accountId, @Nullable UUID categoryId) {
        on(userId);
        if (to.isBefore(from) || to.toEpochDay() - from.toEpochDay() > RECORDS_MAX_DAYS) {
            throw Problems.badRequest("Ask for records over at most " + RECORDS_MAX_DAYS + " days, in order.");
        }
        List<MoneyTransaction> list =
                new ArrayList<>(transactions.findByUserIdAndOccurredOnBetweenAndDeletedAtIsNull(userId, from, to));
        list.removeIf(t -> (accountId != null && !accountId.equals(t.getAccountId()))
                || (categoryId != null && !categoryId.equals(t.getCategoryId())));
        list.sort(Comparator.comparing(MoneyTransaction::getOccurredOn)
                .reversed()
                .thenComparing(MoneyTransaction::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return new MoneyTransactionsResponse(
                list.stream().map(t -> transactionView(t, null)).toList());
    }

    /** A record typed or said in (FR-MON-06), with Undo. */
    @Transactional
    public MoneyTransactionView createTransaction(UUID userId, MoneyTransactionRequest request) {
        UUID rAccountId = request.accountId();
        LocalDate rOccurredOn = request.occurredOn();
        Long rAmountCents = request.amountCents();
        UUID rCategoryId = request.categoryId();
        on(userId);
        if (rAccountId == null || rOccurredOn == null || rAmountCents == null) {
            throw Problems.badRequest("A record needs an account, a day and an amount.");
        }
        if (rAmountCents == 0) {
            throw Problems.badRequest("A record needs an amount.");
        }
        account(userId, rAccountId);
        checkDay(userId, rOccurredOn);
        boolean said = Boolean.TRUE.equals(request.said());
        MoneyTransaction t = new MoneyTransaction(
                UUID.randomUUID(), userId, said ? MoneyTransaction.Source.SAID : MoneyTransaction.Source.TYPED);
        String clean = MoneyDescriptions.mask(request.description());
        t.set(
                rAccountId,
                rOccurredOn,
                rAmountCents,
                clean,
                clean,
                MoneyDescriptions.mask(request.note()),
                Boolean.TRUE.equals(request.pending()));
        if (rCategoryId != null) {
            category(userId, rCategoryId);
            t.categorise(rCategoryId, true);
        } else {
            // Your rules, then the starter words (FR-MON-05).
            MoneyCategoriser.Placed placed = categoriser.forUser(userId).place(rAccountId, rAmountCents, clean);
            if (placed != null) {
                t.categorise(placed.categoryId(), placed.confirmed());
            }
        }
        transactions.save(t);
        Changeset changeset = changesets.open(
                userId, said ? ChangeOrigin.CHAT : ChangeOrigin.FORM, "Added a money record", null, null);
        changesets.record(changeset, MoneyTransactionRevisionStore.ENTITY_TYPE, t.getId(), null, revisions.state(t));
        return transactionView(t, changeset.getId());
    }

    /** A change to a record, with Undo. Choosing a category confirms it (FR-MON-05). */
    @Transactional
    public MoneyTransactionView updateTransaction(UUID userId, UUID id, MoneyTransactionRequest request) {
        UUID rAccountId = request.accountId();
        LocalDate rOccurredOn = request.occurredOn();
        Long rAmountCents = request.amountCents();
        String rDescription = request.description();
        String rNote = request.note();
        Boolean rPending = request.pending();
        UUID rCategoryId = request.categoryId();
        on(userId);
        MoneyTransaction t = transaction(userId, id);
        JsonNode before = revisions.state(t);
        UUID accountId = rAccountId != null ? account(userId, rAccountId).getId() : t.getAccountId();
        LocalDate day = rOccurredOn != null ? rOccurredOn : t.getOccurredOn();
        checkDay(userId, day);
        long amount = rAmountCents != null ? rAmountCents : t.getAmountCents();
        if (amount == 0) {
            throw Problems.badRequest("A record needs an amount.");
        }
        String clean = rDescription != null ? MoneyDescriptions.mask(rDescription) : t.getDescriptionClean();
        String raw = rDescription != null ? clean : t.getDescriptionRaw();
        String note = rNote != null ? MoneyDescriptions.mask(rNote) : t.getNote();
        boolean pending = rPending != null ? rPending : t.isPending();
        t.set(accountId, day, amount, raw, clean, note, pending);
        if (rCategoryId != null) {
            category(userId, rCategoryId);
            t.categorise(rCategoryId, true);
        }
        transactions.save(t);
        Changeset changeset = changesets.open(userId, ChangeOrigin.FORM, "Changed a money record", null, null);
        changesets.record(changeset, MoneyTransactionRevisionStore.ENTITY_TYPE, t.getId(), before, revisions.state(t));
        return transactionView(t, changeset.getId());
    }

    /** Deletes a record, with Undo. */
    @Transactional
    public MoneyTransactionView deleteTransaction(UUID userId, UUID id) {
        on(userId);
        MoneyTransaction t = transaction(userId, id);
        JsonNode before = revisions.state(t);
        t.delete(clock.instant());
        transactions.save(t);
        Changeset changeset = changesets.open(userId, ChangeOrigin.FORM, "Deleted a money record", null, null);
        changesets.record(changeset, MoneyTransactionRevisionStore.ENTITY_TYPE, t.getId(), before, revisions.state(t));
        return transactionView(t, changeset.getId());
    }

    private void checkDay(UUID userId, LocalDate day) {
        if (day.isAfter(today(userId))) {
            throw Problems.badRequest("A record is of something that happened, so it can't be in the future.");
        }
    }

    // --- The month's figures (FR-MON-09, FR-MON-10, FR-MON-12) ---

    /** The money month holding {@code day} (today when null), judged only as far as every account is covered. */
    @Transactional(readOnly = true)
    public MoneySummaryResponse summary(UUID userId, @Nullable LocalDate day) {
        MoneySettings s = on(userId);
        LocalDate today = today(userId);
        Period month = MoneyPeriods.monthOf(day == null ? today : day, s.getMonthStartDay());
        LocalDate end = month.to().isAfter(today) ? today : month.to();
        Data data = data(userId, today);
        List<Acct> live = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (MoneyAccount a : data.accounts) {
            if (a.getArchivedAt() != null) {
                continue;
            }
            Acct acct = acct(a);
            live.add(acct);
            LocalDate covered = a.getCoveredTo();
            if (!a.isKeptByHand() && (covered == null || covered.isBefore(end))) {
                missing.add(a.getName());
            }
        }
        LocalDate judged = MoneyFigures.judgedTo(live, end);
        if (judged != null && judged.isBefore(month.from())) {
            judged = null;
        }
        Totals totals = MoneyFigures.totals(data.txns, data.cats, month.from(), month.to());
        Map<UUID, String> names = new HashMap<>();
        for (MoneyCategory c : data.categories) {
            names.put(c.getId(), c.getName());
        }
        Map<UUID, Long> usual = usual(data, live, today, month, s.getMonthStartDay());
        java.util.Set<UUID> shown = new java.util.LinkedHashSet<>();
        totals.byCategory().forEach((c, v) -> {
            if (v != 0) {
                shown.add(c);
            }
        });
        usual.forEach((c, v) -> {
            if (v != 0) {
                shown.add(c);
            }
        });
        List<MoneyCategoryFigure> byCategory = shown.stream()
                .map(c -> new MoneyCategoryFigure(
                        c,
                        names.getOrDefault(c, ""),
                        totals.byCategory().getOrDefault(c, 0L),
                        usual.isEmpty() ? null : usual.getOrDefault(c, 0L)))
                .sorted(java.util.Comparator.comparingLong(MoneyCategoryFigure::spentCents)
                        .reversed())
                .toList();
        int toReview = (int) data.records.stream()
                .filter(t -> month.contains(t.getOccurredOn()))
                .filter(t -> !t.isCategoryConfirmed() && t.getTransferPairId() == null)
                .count();
        return new MoneySummaryResponse(
                month.from(),
                month.to(),
                judged,
                missing,
                totals.spentCents(),
                totals.inCents(),
                totals.savedCents(),
                totals.uncategorisedCents(),
                byCategory,
                data.accounts.stream().map(a -> accountView(a, data, today)).toList(),
                toReview);
    }

    /** How many earlier months make a category's usual (FR-MON-12, FR-TRD-13). */
    static final int USUAL_MONTHS = 6;

    /**
     * Each spending category's usual month: the median of the last {@value #USUAL_MONTHS} money
     * months before this one that every account covers and that have records. Empty when there are
     * none, so nothing is compared with a usual that isn't known.
     */
    private Map<UUID, Long> usual(Data data, List<Acct> live, LocalDate today, Period month, int startDay) {
        LocalDate judged = MoneyFigures.judgedTo(live, today);
        if (judged == null) {
            return Map.of();
        }
        List<Totals> months = new ArrayList<>();
        Period at = month;
        for (int i = 0; i < USUAL_MONTHS; i++) {
            at = MoneyPeriods.monthOf(at.from().minusDays(1), startDay);
            Period p = at;
            if (p.to().isAfter(judged) || data.txns.stream().noneMatch(t -> p.contains(t.on()))) {
                continue;
            }
            months.add(MoneyFigures.totals(data.txns, data.cats, p.from(), p.to()));
        }
        if (months.isEmpty()) {
            return Map.of();
        }
        java.util.Set<UUID> cats = new java.util.HashSet<>();
        months.forEach(t -> cats.addAll(t.byCategory().keySet()));
        Map<UUID, Long> out = new HashMap<>();
        for (UUID c : cats) {
            out.put(
                    c,
                    MoneyFigures.median(months.stream()
                            .map(t -> t.byCategory().getOrDefault(c, 0L))
                            .toList()));
        }
        return out;
    }

    // --- Export (FR-MON-15, FR-DATA-01) ---

    /** Everything about your money, for the export. Only cleaned descriptions leave. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        List<Map<String, Object>> out = new ArrayList<>();
        settings.findById(userId).ifPresent(s -> out.add(Map.of("settings", view(s))));
        LocalDate today = today(userId);
        Data data = data(userId, today);
        for (MoneyAccount a : data.accounts) {
            out.add(Map.of("account", accountView(a, data, today)));
        }
        for (MoneyCategory c : data.categories) {
            out.add(Map.of("category", categoryView(c)));
        }
        for (MoneyTransaction t : data.records) {
            out.add(Map.of("record", transactionView(t, null)));
        }
        for (MoneyBalance b : balances.findByUserIdOrderByOnDate(userId)) {
            Map<String, Object> reading = new LinkedHashMap<>();
            reading.put("accountId", b.getAccountId());
            reading.put("onDate", b.getOnDate());
            reading.put("balanceCents", b.getBalanceCents());
            reading.put("source", b.getSource().name());
            out.add(Map.of("balance", reading));
        }
        return out;
    }

    // --- Helpers ---

    private void available() {
        if (!properties.enabled()) {
            throw Problems.notFound("Money isn't available yet.");
        }
    }

    /** The person's settings, once they've turned Money on (FR-MON-01). */
    MoneySettings on(UUID userId) {
        available();
        rowLevelSecurity.bindUser(userId);
        MoneySettings s = settings.findById(userId).orElse(null);
        if (s == null || !s.isEnabled()) {
            throw Problems.conflict("Money is off. Turn it on in Settings first.");
        }
        return s;
    }

    /** The day the person's money month starts (FR-MON-10): the 1st until they choose another. */
    public int monthStartDay(UUID userId) {
        return settings.findById(userId).map(MoneySettings::getMonthStartDay).orElse(1);
    }

    /**
     * Today on the person's own calendar, with no day cut-off: banks date records by calendar day, so
     * a purchase at 1 AM is dated the new day and must not read as the future. Goals are still judged
     * by the person's day ({@code UserDay}, SPEC §5.1), so such a record counts toward a money goal
     * once that day ends.
     */
    LocalDate today(UUID userId) {
        ZoneId zone =
                users.findById(userId).map(AppUser::getTimezone).map(ZoneId::of).orElse(ZoneId.of("UTC"));
        return LocalDate.ofInstant(clock.instant(), zone);
    }

    private AccountKind kind(String key) {
        return starters.kind(key).orElseThrow(() -> Problems.badRequest("There's no account kind " + key + "."));
    }

    private static CategoryKind categoryKind(String value) {
        try {
            return CategoryKind.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw Problems.badRequest("A category is spending, income, transfer or savings.");
        }
    }

    MoneyAccount account(UUID userId, UUID id) {
        return accounts.findByIdAndUserId(id, userId)
                .orElseThrow(() -> Problems.notFound("There's no such money account."));
    }

    private MoneyCategory category(UUID userId, UUID id) {
        return categories
                .findByIdAndUserId(id, userId)
                .orElseThrow(() -> Problems.badRequest("That category isn't one of yours."));
    }

    private MoneyTransaction transaction(UUID userId, UUID id) {
        return transactions
                .findByIdAndUserId(id, userId)
                .filter(t -> t.getDeletedAt() == null)
                .orElseThrow(() -> Problems.notFound("There's no such money record."));
    }

    /** Everything the figures need, read once. */
    record Data(
            List<MoneyAccount> accounts,
            List<MoneyCategory> categories,
            List<MoneyTransaction> records,
            List<Txn> txns,
            List<Cat> cats,
            List<Reading> readings) {}

    Data data(UUID userId, LocalDate today) {
        List<MoneyAccount> accts = accounts.findByUserIdOrderByCreatedAt(userId);
        List<MoneyCategory> cats = categories.findByUserIdOrderByPosition(userId);
        List<MoneyTransaction> records =
                transactions.findByUserIdAndOccurredOnLessThanEqualAndDeletedAtIsNull(userId, today);
        List<Txn> txns = records.stream()
                .map(t -> new Txn(
                        t.getAccountId(),
                        t.getOccurredOn(),
                        t.getAmountCents(),
                        t.getCategoryId(),
                        t.getTransferPairId() != null))
                .toList();
        List<Cat> catFigures = cats.stream()
                .map(c -> new Cat(c.getId(), c.getParentId(), c.getKind()))
                .toList();
        List<Reading> readings = balances.findByUserIdOrderByOnDate(userId).stream()
                .map(b -> new Reading(b.getAccountId(), b.getOnDate(), b.getBalanceCents()))
                .toList();
        return new Data(accts, cats, records, txns, catFigures, readings);
    }

    static Acct acct(MoneyAccount a) {
        return new Acct(a.getId(), a.isKeptByHand(), a.getCoveredTo(), a.getOpeningBalanceCents(), a.getOpeningOn());
    }

    private static MoneyAccountView accountView(MoneyAccount a, Data data, LocalDate today) {
        return new MoneyAccountView(
                a.getId(),
                a.getName(),
                a.getKind(),
                a.isCountsAsSavings(),
                a.isKeptByHand(),
                a.getLast4(),
                a.getOpeningBalanceCents(),
                a.getOpeningOn(),
                a.isKeptByHand() ? today : a.getCoveredTo(),
                MoneyFigures.balance(acct(a), data.readings, data.txns, today),
                a.getArchivedAt() != null);
    }

    private static MoneyCategoryView categoryView(MoneyCategory c) {
        return new MoneyCategoryView(
                c.getId(),
                c.getParentId(),
                c.getName(),
                c.getKind().name(),
                c.getIcon(),
                c.getPosition(),
                c.getArchivedAt() != null);
    }

    private static MoneyTransactionView transactionView(MoneyTransaction t, @Nullable UUID changesetId) {
        return new MoneyTransactionView(
                t.getId(),
                t.getAccountId(),
                t.getOccurredOn(),
                t.getAmountCents(),
                t.getDescriptionClean(),
                t.getCategoryId(),
                t.isCategoryConfirmed(),
                t.getNote(),
                t.isPending(),
                t.getTransferPairId() != null,
                t.getSource().name(),
                changesetId);
    }
}
