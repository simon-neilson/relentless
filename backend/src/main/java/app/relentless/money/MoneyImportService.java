package app.relentless.money;

import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.money.MoneyApi.MoneyCsvMapping;
import app.relentless.money.MoneyApi.MoneyImportRequest;
import app.relentless.money.MoneyApi.MoneyImportRowView;
import app.relentless.money.MoneyApi.MoneyImportView;
import app.relentless.money.MoneyApi.MoneyImportsResponse;
import app.relentless.money.MoneyFiles.CsvMapping;
import app.relentless.money.MoneyFiles.Parsed;
import app.relentless.money.MoneyFiles.Row;
import app.relentless.money.MoneyFiles.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Files from internet banking (FR-MON-06): read in code, shown as a draft to review, and saved as
 * one changeset that Undo takes back whole, with the statement balance (FR-MON-08) and the days the
 * account is now loaded to (FR-MON-09). Records already here aren't added again, so overlapping
 * exports are safe. Logs carry ids and counts only, never amounts or descriptions (NFR-OBS-01).
 */
@Service
public class MoneyImportService {

    static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_ROWS_SHOWN = 2_000;
    private static final Duration DRAFTS_KEPT = Duration.ofDays(7);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);

    private static final Logger log = LoggerFactory.getLogger(MoneyImportService.class);

    private final MoneyService money;
    private final MoneyImportRepository imports;
    private final MoneyFileMappingRepository mappings;
    private final MoneyAccountRepository accounts;
    private final MoneyTransactionRepository transactions;
    private final MoneyBalanceRepository balances;
    private final MoneyTransactionRevisionStore transactionRevisions;
    private final MoneyBalanceRevisionStore balanceRevisions;
    private final MoneyCoverageRevisionStore coverageRevisions;
    private final ChangesetService changesets;
    private final JsonMapper json;
    private final Clock clock;
    private final MoneyCategoriserFactory categoriser;

    MoneyImportService(
            MoneyService money,
            MoneyImportRepository imports,
            MoneyFileMappingRepository mappings,
            MoneyAccountRepository accounts,
            MoneyTransactionRepository transactions,
            MoneyBalanceRepository balances,
            MoneyTransactionRevisionStore transactionRevisions,
            MoneyBalanceRevisionStore balanceRevisions,
            MoneyCoverageRevisionStore coverageRevisions,
            ChangesetService changesets,
            JsonMapper json,
            Clock clock,
            MoneyCategoriserFactory categoriser) {
        this.money = money;
        this.imports = imports;
        this.mappings = mappings;
        this.accounts = accounts;
        this.transactions = transactions;
        this.balances = balances;
        this.transactionRevisions = transactionRevisions;
        this.balanceRevisions = balanceRevisions;
        this.coverageRevisions = coverageRevisions;
        this.changesets = changesets;
        this.json = json;
        this.clock = clock;
        this.categoriser = categoriser;
    }

    /** Reads a file into a draft to review. A CSV of a shape seen before uses its saved mapping. */
    @Transactional
    public MoneyImportView upload(UUID userId, @Nullable String fileName, byte[] content, @Nullable UUID accountId) {
        money.on(userId);
        if (content.length == 0) {
            throw Problems.badRequest("That file is empty.");
        }
        if (content.length > MAX_BYTES) {
            throw Problems.of(HttpStatus.CONTENT_TOO_LARGE, "A bank file can be at most 5 MB.");
        }
        clearOldDrafts(userId);
        String text = MoneyFiles.text(content);
        Parsed parsed = parse(text, null);
        MoneyFileMapping saved = null;
        String signature = parsed.signature();
        if (signature != null) {
            saved = mappings.findByUserIdAndSignature(userId, signature).orElse(null);
            CsvMapping savedMapping = saved == null ? null : readMapping(saved.getMapping());
            if (savedMapping != null) {
                parsed = parse(text, savedMapping);
            }
        }
        MoneyImport draft = new MoneyImport(
                UUID.randomUUID(), userId, parsed.format(), MoneyDescriptions.mask(fileName), text, signature);
        CsvMapping mapping = parsed.mapping();
        draft.setMapping(mapping == null ? null : json.writeValueAsString(mapping));
        draft.setAccountId(matchAccount(userId, accountId, parsed, saved));
        imports.saveAndFlush(draft);
        log.info(
                "Money import {} read: {} with {} records",
                draft.getId(),
                parsed.format(),
                parsed.rows().size());
        return view(draft, parsed, true);
    }

    @Transactional(readOnly = true)
    public MoneyImportView get(UUID userId, UUID id) {
        money.on(userId);
        MoneyImport i = load(userId, id);
        return view(i, parsedOrNull(i), true);
    }

    @Transactional(readOnly = true)
    public MoneyImportsResponse list(UUID userId) {
        money.on(userId);
        return new MoneyImportsResponse(imports.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(i -> view(i, parsedOrNull(i), false))
                .toList());
    }

    /** Chooses the account, or corrects a CSV's mapping. */
    @Transactional
    public MoneyImportView update(UUID userId, UUID id, MoneyImportRequest request) {
        UUID rAccountId = request.accountId();
        MoneyCsvMapping rMapping = request.mapping();
        money.on(userId);
        MoneyImport i = draft(userId, id);
        if (rAccountId != null) {
            MoneyAccount a = money.account(userId, rAccountId);
            if (a.getArchivedAt() != null) {
                throw Problems.badRequest("That account is archived.");
            }
            i.setAccountId(a.getId());
        }
        if (rMapping != null) {
            if (i.getFormat() != MoneyFiles.Format.CSV) {
                throw Problems.badRequest("Only a CSV file has columns to map.");
            }
            CsvMapping mapping = fromApi(rMapping);
            Parsed parsed = parse(content(i), mapping);
            if (parsed.mapping() == null) {
                throw Problems.badRequest("That mapping doesn't fit the file: check the columns and the date layout.");
            }
            i.setMapping(json.writeValueAsString(mapping));
        }
        imports.flush();
        return view(i, parsedOrNull(i), true);
    }

    /**
     * Saves the draft's new records into its account as one changeset (D23), with the statement
     * balance as a reading and the account loaded to the file's last day, when the file follows on
     * from what's loaded. A CSV's mapping is kept for the next file of its shape.
     */
    @Transactional
    public MoneyImportView commit(UUID userId, UUID id) {
        money.on(userId);
        MoneyImport i = draft(userId, id);
        UUID accountId = i.getAccountId();
        if (accountId == null) {
            throw Problems.conflict("Choose the account these records are for first.");
        }
        MoneyAccount account = money.account(userId, accountId);
        Parsed parsed = parsedOrNull(i);
        CsvMapping mapping = parsed == null ? null : parsed.mapping();
        if (parsed == null || (parsed.format() == MoneyFiles.Format.CSV && mapping == null)) {
            throw Problems.conflict("Choose which columns hold the date and the amount first.");
        }
        LocalDate today = money.today(userId);
        Checked checked = check(userId, accountId, parsed, today);
        Changeset changeset = changesets.open(userId, ChangeOrigin.IMPORT, "Loaded a bank file", null, null);
        MoneyCategoriser places = categoriser.forUser(userId);
        for (int n = 0; n < checked.rows().size(); n++) {
            if (checked.duplicate().get(n)) {
                continue;
            }
            Row r = checked.rows().get(n);
            String clean = MoneyDescriptions.clean(r.description());
            MoneyTransaction t = new MoneyTransaction(UUID.randomUUID(), userId, MoneyTransaction.Source.FILE);
            t.set(accountId, r.on(), r.cents(), MoneyDescriptions.mask(r.description()), clean, null, false);
            t.setSourceRef(r.sourceId(), i.getId());
            MoneyCategoriser.Placed placed = places.place(accountId, r.cents(), clean);
            if (placed != null) {
                t.categorise(placed.categoryId(), placed.confirmed());
            }
            transactions.save(t);
            changesets.record(
                    changeset,
                    MoneyTransactionRevisionStore.ENTITY_TYPE,
                    t.getId(),
                    null,
                    transactionRevisions.state(t));
        }
        Statement statement = parsed.statement();
        if (statement != null && !statement.on().isAfter(today)) {
            MoneyBalance b = new MoneyBalance(
                    UUID.randomUUID(),
                    userId,
                    accountId,
                    statement.on(),
                    statement.cents(),
                    MoneyBalance.Source.STATEMENT);
            balances.save(b);
            changesets.record(
                    changeset, MoneyBalanceRevisionStore.ENTITY_TYPE, b.getId(), null, balanceRevisions.state(b));
        }
        LocalDate coveredTo = coverage(account, checked, parsed, today);
        if (coveredTo != null && !account.isKeptByHand()) {
            var before = coverageRevisions.state(account);
            account.coveredTo(coveredTo);
            accounts.save(account);
            changesets.record(
                    changeset,
                    MoneyCoverageRevisionStore.ENTITY_TYPE,
                    account.getId(),
                    before,
                    coverageRevisions.state(account));
        }
        String signature = i.getSignature();
        if (mapping != null && signature != null) {
            String stored = json.writeValueAsString(mapping);
            MoneyFileMapping kept =
                    mappings.findByUserIdAndSignature(userId, signature).orElse(null);
            if (kept == null) {
                mappings.save(new MoneyFileMapping(UUID.randomUUID(), userId, signature, stored, accountId));
            } else {
                kept.update(stored, accountId);
            }
        }
        i.saved(
                checked.fresh(),
                checked.duplicates(),
                checked.from(),
                checked.to(),
                changeset.getId(),
                clock.instant());
        imports.flush();
        log.info("Money import {} saved: {} new, {} duplicates", i.getId(), checked.fresh(), checked.duplicates());
        return view(i, null, false);
    }

    /** Throws a draft away. A saved import is taken back with Undo instead. */
    @Transactional
    public void discard(UUID userId, UUID id) {
        money.on(userId);
        imports.delete(draft(userId, id));
    }

    // --- Export (FR-DATA-01) ---

    /** Each import's counts and dates; a file's own text is never exported. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> export(UUID userId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (MoneyImport i : imports.findByUserIdOrderByCreatedAtDesc(userId)) {
            Map<String, Object> row = new HashMap<>();
            row.put("id", i.getId());
            row.put("status", i.getStatus().name());
            row.put("format", i.getFormat().name());
            row.put("fileName", i.getFileName());
            row.put("accountId", i.getAccountId());
            row.put("newRecords", i.getNewRecords());
            row.put("duplicates", i.getDuplicates());
            row.put("coveredFrom", i.getCoveredFrom());
            row.put("coveredTo", i.getCoveredTo());
            row.put("savedAt", i.getSavedAt());
            out.add(Map.of("import", row));
        }
        for (MoneyFileMapping m : mappings.findByUserId(userId)) {
            Map<String, Object> row = new HashMap<>();
            row.put("mapping", json.readTree(m.getMapping()));
            row.put("accountId", m.getAccountId());
            out.add(Map.of("fileMapping", row));
        }
        return out;
    }

    // --- Checking against what's here ---

    /**
     * The file's records, newest first, each marked new or already here: the same source id, or the
     * same day, amount and cleaned description as a record in the account (FR-MON-06). Records dated
     * after today are left out.
     */
    record Checked(
            List<Row> rows,
            List<Boolean> duplicate,
            int fresh,
            int duplicates,
            int future,
            long outCents,
            long inCents,
            @Nullable LocalDate from,
            @Nullable LocalDate to) {}

    private Checked check(UUID userId, @Nullable UUID accountId, Parsed parsed, LocalDate today) {
        List<Row> rows = new ArrayList<>();
        int future = 0;
        for (Row r : parsed.rows()) {
            if (r.on().isAfter(today)) {
                future++;
            } else {
                rows.add(r);
            }
        }
        rows.sort(Comparator.comparing(Row::on).reversed());
        LocalDate from = rows.isEmpty() ? null : rows.getLast().on();
        LocalDate to = rows.isEmpty() ? null : rows.getFirst().on();
        Set<String> ids = new HashSet<>();
        Map<String, Integer> keys = new HashMap<>();
        if (accountId != null && from != null && to != null) {
            for (MoneyTransaction t :
                    transactions.findByUserIdAndOccurredOnBetweenAndDeletedAtIsNull(userId, from, to)) {
                if (!t.getAccountId().equals(accountId)) {
                    continue;
                }
                String sourceId = t.getSourceId();
                if (sourceId != null) {
                    ids.add(sourceId);
                }
                keys.merge(key(t.getOccurredOn(), t.getAmountCents(), t.getDescriptionClean()), 1, Integer::sum);
            }
        }
        List<Boolean> duplicate = new ArrayList<>(rows.size());
        int fresh = 0;
        long out = 0;
        long in = 0;
        Set<String> seen = new HashSet<>();
        for (Row r : rows) {
            String key = key(r.on(), r.cents(), MoneyDescriptions.clean(r.description()));
            boolean dup;
            if (ids.contains(r.sourceId()) || !seen.add(r.sourceId())) {
                dup = true;
                keys.computeIfPresent(key, (k, n) -> n > 1 ? n - 1 : null);
            } else if (keys.containsKey(key)) {
                dup = true;
                keys.computeIfPresent(key, (k, n) -> n > 1 ? n - 1 : null);
            } else {
                dup = false;
            }
            duplicate.add(dup);
            if (!dup) {
                fresh++;
                if (r.cents() < 0) {
                    out -= r.cents();
                } else {
                    in += r.cents();
                }
            }
        }
        return new Checked(rows, duplicate, fresh, rows.size() - fresh, future, out, in, from, to);
    }

    private static String key(LocalDate on, long cents, @Nullable String description) {
        return on + "|" + cents + "|" + (description == null ? "" : description.toLowerCase(Locale.ROOT));
    }

    /**
     * The day the account is loaded to after this file: the file's last day (or the last day it says
     * it covers), when the file starts no later than the day after what's loaded. A gap would make the
     * missing days read as no spend, so the account stays where it was (FR-MON-09).
     */
    private static @Nullable LocalDate coverage(MoneyAccount account, Checked checked, Parsed parsed, LocalDate today) {
        LocalDate from = checked.from();
        LocalDate end = checked.to();
        LocalDate periodEnd = parsed.periodEnd();
        if (periodEnd != null && (end == null || periodEnd.isAfter(end))) {
            end = periodEnd;
        }
        if (end == null) {
            return null;
        }
        if (end.isAfter(today)) {
            end = today;
        }
        LocalDate covered = account.getCoveredTo();
        if (covered != null && from != null && from.isAfter(covered.plusDays(1))) {
            return null;
        }
        return end;
    }

    // --- Helpers ---

    private @Nullable UUID matchAccount(
            UUID userId, @Nullable UUID chosen, Parsed parsed, @Nullable MoneyFileMapping saved) {
        if (chosen != null) {
            MoneyAccount a = money.account(userId, chosen);
            if (a.getArchivedAt() != null) {
                throw Problems.badRequest("That account is archived.");
            }
            return a.getId();
        }
        List<MoneyAccount> open = accounts.findByUserIdOrderByCreatedAt(userId).stream()
                .filter(a -> a.getArchivedAt() == null)
                .toList();
        String last4 = parsed.accountLast4();
        if (last4 != null) {
            List<MoneyAccount> matched =
                    open.stream().filter(a -> last4.equals(a.getLast4())).toList();
            if (matched.size() == 1) {
                return matched.getFirst().getId();
            }
        }
        UUID savedAccount = saved == null ? null : saved.getAccountId();
        if (savedAccount != null && open.stream().anyMatch(a -> savedAccount.equals(a.getId()))) {
            return savedAccount;
        }
        return null;
    }

    private @Nullable String matchedBy(UUID userId, MoneyImport i, @Nullable Parsed parsed) {
        UUID accountId = i.getAccountId();
        if (accountId == null) {
            return null;
        }
        String last4 = parsed == null ? null : parsed.accountLast4();
        if (last4 != null) {
            MoneyAccount a = accounts.findByIdAndUserId(accountId, userId).orElse(null);
            if (a != null && last4.equals(a.getLast4())) {
                return "FILE";
            }
        }
        String signature = i.getSignature();
        if (signature != null) {
            MoneyFileMapping saved =
                    mappings.findByUserIdAndSignature(userId, signature).orElse(null);
            if (saved != null && accountId.equals(saved.getAccountId())) {
                return "MAPPING";
            }
        }
        return "CHOSEN";
    }

    private MoneyImportView view(MoneyImport i, @Nullable Parsed parsed, boolean withRows) {
        UUID userId = i.getUserId();
        if (i.getStatus() == MoneyImport.Status.SAVED || parsed == null) {
            return new MoneyImportView(
                    i.getId(),
                    i.getStatus().name(),
                    i.getFormat().name(),
                    i.getFileName(),
                    i.getAccountId(),
                    null,
                    List.of(),
                    List.of(),
                    null,
                    MoneyFiles.DATE_FORMATS,
                    false,
                    i.getNewRecords() + i.getDuplicates(),
                    i.getNewRecords(),
                    i.getDuplicates(),
                    0,
                    0,
                    0,
                    i.getCoveredFrom(),
                    i.getCoveredTo(),
                    0,
                    0,
                    null,
                    null,
                    List.of(),
                    List.of(),
                    i.getChangesetId());
        }
        LocalDate today = money.today(userId);
        UUID accountId = i.getAccountId();
        Checked checked = check(userId, accountId, parsed, today);
        List<String> notes = new ArrayList<>();
        CsvMapping mapping = parsed.mapping();
        if (parsed.format() == MoneyFiles.Format.CSV && mapping == null) {
            notes.add("Choose which columns hold the date and the amount.");
        }
        if (accountId == null) {
            notes.add("Choose the account these records are for, so records already here aren't added twice.");
        }
        if (parsed.unreadable() > 0) {
            notes.add(count(parsed.unreadable(), "row", "rows") + " couldn't be read, with no date or amount, so "
                    + (parsed.unreadable() == 1 ? "it's" : "they're") + " left out.");
        }
        if (checked.future() > 0) {
            notes.add(count(checked.future(), "record is", "records are") + " dated after today, so left out.");
        }
        if (accountId != null) {
            MoneyAccount a = accounts.findByIdAndUserId(accountId, userId).orElse(null);
            LocalDate covered = a == null ? null : a.getCoveredTo();
            LocalDate from = checked.from();
            if (a != null
                    && !a.isKeptByHand()
                    && covered != null
                    && from != null
                    && from.isAfter(covered.plusDays(1))) {
                notes.add("Nothing is loaded from " + DAY.format(covered.plusDays(1)) + " to "
                        + DAY.format(from.minusDays(1)) + ", so the account stays loaded to " + DAY.format(covered)
                        + " until a file covers those days.");
            }
        }
        List<MoneyImportRowView> rows = new ArrayList<>();
        int placedByRules = 0;
        int suggested = 0;
        MoneyCategoriser places = categoriser.forUser(userId);
        UUID placeIn = accountId == null ? new UUID(0, 0) : accountId;
        for (int n = 0; n < checked.rows().size(); n++) {
            Row r = checked.rows().get(n);
            boolean dup = checked.duplicate().get(n);
            String clean = MoneyDescriptions.clean(r.description());
            MoneyCategoriser.Placed placed = dup ? null : places.place(placeIn, r.cents(), clean);
            if (placed != null && placed.confirmed()) {
                placedByRules++;
            } else if (placed != null) {
                suggested++;
            }
            if (withRows && n < MAX_ROWS_SHOWN) {
                rows.add(new MoneyImportRowView(
                        r.on(),
                        r.cents(),
                        clean,
                        dup,
                        placed == null ? null : placed.categoryId(),
                        placed != null && placed.confirmed()));
            }
        }
        Statement statement = parsed.statement();
        boolean statementShown = statement != null && !statement.on().isAfter(today);
        String signature = i.getSignature();
        boolean mappingSaved = signature != null
                && mapping != null
                && mappings.findByUserIdAndSignature(userId, signature)
                        .map(m -> mapping.equals(readMapping(m.getMapping())))
                        .orElse(false);
        return new MoneyImportView(
                i.getId(),
                i.getStatus().name(),
                i.getFormat().name(),
                i.getFileName(),
                accountId,
                matchedBy(userId, i, parsed),
                parsed.headers(),
                parsed.sample(),
                mapping == null ? null : toApi(mapping),
                MoneyFiles.DATE_FORMATS,
                mappingSaved,
                checked.rows().size(),
                checked.fresh(),
                checked.duplicates(),
                placedByRules,
                suggested,
                parsed.unreadable(),
                checked.from(),
                checked.to(),
                checked.outCents(),
                checked.inCents(),
                statementShown ? statement.cents() : null,
                statementShown ? statement.on() : null,
                notes,
                rows,
                null);
    }

    private @Nullable Parsed parsedOrNull(MoneyImport i) {
        String content = i.getContent();
        if (i.getStatus() != MoneyImport.Status.DRAFT || content == null) {
            return null;
        }
        String stored = i.getMapping();
        return parse(content, stored == null ? null : readMapping(stored));
    }

    private static Parsed parse(String text, @Nullable CsvMapping mapping) {
        try {
            return MoneyFiles.parse(text, mapping);
        } catch (IllegalArgumentException e) {
            throw Problems.of(HttpStatus.CONTENT_TOO_LARGE, e.getMessage());
        }
    }

    private static String content(MoneyImport i) {
        String content = i.getContent();
        if (content == null) {
            throw Problems.conflict("This import is already saved.");
        }
        return content;
    }

    private @Nullable CsvMapping readMapping(String stored) {
        return json.readValue(stored, CsvMapping.class);
    }

    private static CsvMapping fromApi(MoneyCsvMapping m) {
        return new CsvMapping(
                m.header(),
                m.dateColumn(),
                m.dateFormat(),
                m.amountColumn(),
                m.moneyOutColumn(),
                m.moneyInColumn(),
                List.copyOf(m.descriptionColumns()),
                m.balanceColumn(),
                m.negate());
    }

    private static MoneyCsvMapping toApi(CsvMapping m) {
        return new MoneyCsvMapping(
                m.header(),
                m.date(),
                m.dateFormat(),
                m.amount(),
                m.moneyOut(),
                m.moneyIn(),
                m.description(),
                m.balance(),
                m.negate());
    }

    private MoneyImport load(UUID userId, UUID id) {
        return imports.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("There's no such import."));
    }

    private MoneyImport draft(UUID userId, UUID id) {
        MoneyImport i = load(userId, id);
        if (i.getStatus() != MoneyImport.Status.DRAFT) {
            throw Problems.conflict("This import is already saved. Undo it from your history to take it back.");
        }
        return i;
    }

    private void clearOldDrafts(UUID userId) {
        List<MoneyImport> old = imports.findByUserIdAndStatusAndCreatedAtBefore(
                userId, MoneyImport.Status.DRAFT, clock.instant().minus(DRAFTS_KEPT));
        imports.deleteAll(old);
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
