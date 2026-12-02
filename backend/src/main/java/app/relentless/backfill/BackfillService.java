package app.relentless.backfill;

import app.relentless.backfill.BackfillApi.BackfillActivity;
import app.relentless.backfill.BackfillApi.BackfillActivityBasis;
import app.relentless.backfill.BackfillApi.BackfillDay;
import app.relentless.backfill.BackfillApi.BackfillGap;
import app.relentless.backfill.BackfillApi.BackfillGapsResponse;
import app.relentless.backfill.BackfillApi.BackfillHistoryResponse;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayResult;
import app.relentless.engine.EngineParams;
import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.ChangeResult;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MealSlot;
import app.relentless.logging.Provenance;
import app.relentless.nutrition.FoodEnergy;
import app.relentless.settings.SettingsService;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.MeasurementReading;
import app.relentless.stats.source.NutritionTotals;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Backfilled estimates (FR-BACK-08): finds gaps in food logging that weigh-ins bound, shows the
 * estimate for each day, and saves it as ordinary entries, so every total, chart and the coach use
 * them like any other. They're reconstructed, so Estimated BMR gives them its reconstructed weight.
 */
@Service
public class BackfillService {

    /** The description every backfilled entry carries. */
    public static final String DESCRIPTION = "Backfilled estimate";

    static final String ACTIVITY_TYPE = "usual_activity";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    private final RowLevelSecurity rowLevelSecurity;
    private final SnapshotLoader snapshots;
    private final EntryService entries;
    private final SettingsService settings;

    BackfillService(
            RowLevelSecurity rowLevelSecurity,
            SnapshotLoader snapshots,
            EntryService entries,
            SettingsService settings) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.snapshots = snapshots;
        this.entries = entries;
        this.settings = settings;
    }

    /** Gaps that can be backfilled, newest first, each with its day-by-day estimate. */
    @Transactional(readOnly = true)
    public BackfillGapsResponse gaps(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new BackfillGapsResponse(
                find(userId).stream().map(BackfillService::view).toList());
    }

    /**
     * Saves a gap's estimate as one change that can be undone. The gap is worked out again, so what's
     * saved matches the data as it is now; a gap that's no longer there is a conflict.
     */
    @Transactional
    public ChangeResult save(UUID userId, LocalDate from, LocalDate to, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        ChangeMeta meta = new ChangeMeta(
                ChangeOrigin.ESTIMATE, DESCRIPTION + ", " + range(from, to), idempotencyKey, null, null, null);
        var replay = entries.replayBound(userId, idempotencyKey);
        if (replay.isPresent()) {
            return replay.get();
        }
        GapEstimator.Gap gap = find(userId).stream()
                .filter(g -> g.from().equals(from) && g.to().equals(to))
                .findFirst()
                .orElse(null);
        if (gap == null) {
            throw Problems.conflict("That gap has changed or been filled. Look at the gaps again.");
        }
        List<EntryInput> inputs = inputs(List.of(gap));
        if (inputs.isEmpty()) {
            throw Problems.conflict("What's logged already covers that gap.");
        }
        return entries.logBound(userId, inputs, meta);
    }

    private static List<EntryInput> inputs(List<GapEstimator.Gap> gaps) {
        List<EntryInput> inputs = new ArrayList<>();
        for (GapEstimator.DayEstimate day :
                gaps.stream().flatMap(g -> g.days().stream()).toList()) {
            if (day.food() != null) {
                inputs.add(new EntryInput(
                        EntryKind.FOOD,
                        day.date(),
                        null,
                        DESCRIPTION,
                        Provenance.RECONSTRUCTED,
                        null,
                        day.foodWorking(),
                        food(day.food()),
                        null,
                        null));
            }
            if (day.activity() != null) {
                inputs.add(new EntryInput(
                        EntryKind.ACTIVITY,
                        day.date(),
                        null,
                        DESCRIPTION + ": everyday movement",
                        Provenance.RECONSTRUCTED,
                        null,
                        day.activityWorking(),
                        null,
                        new ActivityFields(
                                ACTIVITY_TYPE,
                                null,
                                day.activity().steps(),
                                null,
                                day.activity().activeKcal(),
                                null),
                        null));
            }
        }
        return inputs;
    }

    /**
     * The whole history's gaps, oldest first (FR-BACK-09): from the first day with data, ignoring
     * when the app was first used, and with weigh-ins up to {@code backfill.historyMaxAnchorDays}
     * from a gap. Nothing is saved.
     */
    @Transactional(readOnly = true)
    public BackfillHistoryResponse history(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return historyView(find(userId, true));
    }

    /** Saves every gap in the history as one change that can be undone (FR-BACK-09). */
    @Transactional
    public ChangeResult saveHistory(UUID userId, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        var replay = entries.replayBound(userId, idempotencyKey);
        if (replay.isPresent()) {
            return replay.get();
        }
        List<GapEstimator.Gap> gaps = find(userId, true);
        List<EntryInput> inputs = inputs(gaps);
        if (inputs.isEmpty()) {
            throw Problems.conflict("There are no gaps in your history to fill.");
        }
        String description = DESCRIPTION + "s, " + gaps.size() + (gaps.size() == 1 ? " gap, " : " gaps, ")
                + range(gaps.getFirst().from(), gaps.getLast().to());
        return entries.logBound(
                userId, inputs, new ChangeMeta(ChangeOrigin.ESTIMATE, description, idempotencyKey, null, null, null));
    }

    private static BackfillHistoryResponse historyView(List<GapEstimator.Gap> gaps) {
        List<BackfillGap> views = gaps.stream().map(BackfillService::view).toList();
        return new BackfillHistoryResponse(
                views,
                views.stream().mapToInt(g -> g.days().size()).sum(),
                views.stream().mapToInt(BackfillGap::estimatedKcal).sum());
    }

    private List<GapEstimator.Gap> find(UUID userId) {
        return find(userId, false);
    }

    private List<GapEstimator.Gap> find(UUID userId, boolean history) {
        var firstUse = entries.firstUseDayBound(userId);
        if (firstUse.isEmpty()) {
            return List.of();
        }
        Snapshot snapshot = snapshots.load(userId);
        if (snapshot.earliest().isEmpty()) {
            return List.of();
        }
        NavigableMap<LocalDate, GapEstimator.DayFacts> days = new TreeMap<>();
        for (Map.Entry<LocalDate, DayRecord> e : snapshot.records().entrySet()) {
            DayRecord record = e.getValue();
            DayInput input = snapshot.inputs().get(e.getKey());
            DayResult result = snapshot.timeline().on(e.getKey());
            NutritionTotals n = record.nutrition();
            days.put(
                    e.getKey(),
                    new GapEstimator.DayFacts(
                            n == null ? null : n.kcal(),
                            n == null ? null : nutrition(n),
                            activeKcal(record, input, snapshot.params()),
                            record.steps(),
                            result == null || result.bmr() == null
                                    ? null
                                    : result.bmr().estimate(),
                            result == null ? null : result.balanceSmoothed(),
                            record.movement().sessionsKcal()));
        }
        List<GapEstimator.WeighIn> weighIns = new ArrayList<>();
        LocalDate last = null;
        for (MeasurementReading r : snapshot.measurements("weight")) {
            if (!r.date().equals(last)) {
                weighIns.add(new GapEstimator.WeighIn(r.date(), r.value()));
                last = r.date();
            }
        }
        int anchorDays = settings.value(userId, "backfill.anchorDays").asInt();
        GapEstimator.Params params = new GapEstimator.Params(
                history
                        ? (int) java.time.temporal.ChronoUnit.DAYS.between(
                                snapshot.earliest().get(), snapshot.today())
                        : settings.value(userId, "backfill.lookbackDays").asInt(),
                anchorDays,
                settings.value(userId, "backfill.fullTrustDays").asInt(),
                settings.value(userId, "backfill.maxDailyBalance").asDouble(),
                // A day's total from an old sheet is the whole day, so history fills only empty days.
                settings.value(userId, history ? "backfill.historyPartialShare" : "backfill.partialShare")
                        .asDouble(),
                settings.value(userId, "backfill.typicalDays").asInt(),
                settings.value(userId, "bmr.kcalPerKg").asDouble(),
                settings.value(userId, FoodEnergy.GRAMS_PER_DRINK).asDouble(),
                history
                        ? settings.value(userId, "backfill.historyMaxAnchorDays")
                                .asInt()
                        : anchorDays);
        List<GapEstimator.Gap> gaps = GapEstimator.gaps(
                new GapEstimator.Inputs(snapshot.today(), history ? null : firstUse.get(), days, weighIns, params));
        return history ? gaps.reversed() : gaps;
    }

    /**
     * The day's active kcal from the source the user counts. A day the device or a log has, whose
     * chosen source counts nothing (say, logged only on a day with just the watch), counts 0: it was
     * recorded, so it isn't given the everyday movement.
     */
    static Double activeKcal(DayRecord record, DayInput input, EngineParams params) {
        Double active = input == null ? null : input.activeKcal(params);
        if (active != null) {
            return active;
        }
        boolean recorded =
                record.deviceActiveKcal() != null || record.loggedActiveKcal() != null || record.steps() != null;
        return recorded ? 0.0 : null;
    }

    private static GapEstimator.Nutrition nutrition(NutritionTotals n) {
        return new GapEstimator.Nutrition(
                z(n.proteinG()), z(n.carbsG()), z(n.fatG()), z(n.sugarG()), z(n.fibreG()), z(n.alcoholStd()));
    }

    private static double z(Double value) {
        return value == null ? 0 : value;
    }

    private static FoodFields food(GapEstimator.Food f) {
        return new FoodFields(
                MealSlot.SNACK,
                null,
                null,
                f.kcal(),
                f.proteinG(),
                f.carbsG(),
                f.fatG(),
                f.sugarG(),
                f.fibreG(),
                f.alcoholStd(),
                null);
    }

    private static BackfillGap view(GapEstimator.Gap gap) {
        int estimated = gap.days().stream()
                .filter(d -> d.food() != null)
                .mapToInt(d -> d.food().kcal().intValue())
                .sum();
        return new BackfillGap(
                gap.from(),
                gap.to(),
                gap.weight().weighIns(),
                gap.weight().first(),
                gap.weight().last(),
                BigDecimal.valueOf(gap.weight().kgPerDay()).setScale(3, RoundingMode.HALF_EVEN),
                (int) Math.round(gap.weightBalance()),
                gap.recentBalance() == null ? null : (int) Math.round(gap.recentBalance()),
                (int) Math.round(gap.trust() * 100),
                (int) Math.round(gap.balance()),
                gap.capped(),
                (int) Math.round(gap.bmr()),
                gap.split().daysUsed(),
                estimated,
                gap.days().stream().map(BackfillService::view).toList());
    }

    private static BackfillDay view(GapEstimator.DayEstimate d) {
        return new BackfillDay(
                d.date(),
                (int) Math.round(d.loggedKcal()),
                (int) Math.round(d.activeKcal()),
                BackfillActivityBasis.valueOf(d.activityBasis().name()),
                (int) Math.round(d.burn()),
                (int) Math.round(d.target()),
                d.food() == null
                        ? null
                        : new BackfillApi.BackfillFood(
                                d.food().kcal(),
                                d.food().proteinG(),
                                d.food().carbsG(),
                                d.food().fatG(),
                                d.food().sugarG(),
                                d.food().fibreG(),
                                d.food().alcoholStd()),
                d.activity() == null
                        ? null
                        : new BackfillActivity(
                                d.activity().steps(), d.activity().activeKcal()),
                d.foodWorking(),
                d.activityWorking());
    }

    static String range(LocalDate from, LocalDate to) {
        return from.equals(to) ? DAY.format(from) : DAY.format(from) + " to " + DAY.format(to);
    }
}
