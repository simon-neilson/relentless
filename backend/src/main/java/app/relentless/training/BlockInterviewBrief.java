package app.relentless.training;

import app.relentless.goals.GoalsApi;
import app.relentless.goals.GoalsService;
import app.relentless.sessions.SessionCatalog;
import app.relentless.settings.SettingsService;
import app.relentless.stats.StatsApi;
import app.relentless.stats.StatsService;
import app.relentless.training.BlockInterviewState.Facts;
import app.relentless.training.BlockInterviewState.Ref;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * What the coach is told before it asks anything (FR-TRN-32): goals, attendance, session lengths,
 * blocks, the latest block's exercises and stalls, weekly sets by muscle group and the exercises it
 * may use. Every figure is worked out here, by the engine and reports (P2); the coach only reads
 * them.
 *
 * <p>Called inside a transaction bound to the user.
 */
@Component
class BlockInterviewBrief {

    static final int ATTENDANCE_WEEKS = 8;
    static final int SESSIONS_FOR_LENGTH = 10;
    static final int GROUP_WEEKS = 4;
    static final int STALL_WEEKS = 3;
    static final int BLOCKS_SHOWN = 3;

    private final BlockService blocks;
    private final ReportService reports;
    private final ExerciseService exercises;
    private final ExerciseHistory history;
    private final WorkoutSessionRepository sessions;
    private final GoalsService goals;
    private final StatsService stats;
    private final SplitTemplates templates;
    private final BlockDefaults defaults;
    private final SettingsService settings;
    private final UserCalendar calendar;

    BlockInterviewBrief(
            BlockService blocks,
            ReportService reports,
            ExerciseService exercises,
            ExerciseHistory history,
            WorkoutSessionRepository sessions,
            GoalsService goals,
            StatsService stats,
            SplitTemplates templates,
            BlockDefaults defaults,
            SettingsService settings,
            UserCalendar calendar) {
        this.blocks = blocks;
        this.reports = reports;
        this.exercises = exercises;
        this.history = history;
        this.sessions = sessions;
        this.goals = goals;
        this.stats = stats;
        this.templates = templates;
        this.defaults = defaults;
        this.settings = settings;
        this.calendar = calendar;
    }

    /** The brief, and the block it builds on (null when there's none). */
    record Built(String text, List<Ref> refs, Facts facts, BlockApi.BlockItem base) {}

    Built build(UUID userId, UUID fromBlockId) {
        LocalDate today = calendar.today(userId);
        List<BlockApi.BlockItem> all = blocks.list(userId).blocks();
        BlockApi.BlockItem base = base(all, fromBlockId);
        Set<UUID> inBase = new HashSet<>();
        if (base != null) {
            base.sessions().forEach(s -> s.exercises().forEach(e -> inBase.add(e.exerciseId())));
        }

        StringBuilder out = new StringBuilder();
        out.append("<today>").append(today).append("</today>\n\n");
        goals(userId, today, out);
        Double days = attendance(userId, today, out);
        Integer minutes = sessionLength(userId, out);
        blocks(all, base, out);
        if (base != null) {
            baseExercises(userId, base, out);
        }
        Facts groupFacts = groups(userId, today, out);
        List<Ref> refs = library(userId, inBase, out);
        splits(out);
        purposes(out);

        Facts facts = new Facts(
                days,
                minutes,
                groupFacts.groupSets(),
                groupFacts.groupNames(),
                settings.value(userId, "training.setSeconds").intValue());
        return new Built(out.toString(), refs, facts, base);
    }

    /** The block an interview builds on: the one named, or the latest; null when there's none. */
    private static BlockApi.BlockItem base(List<BlockApi.BlockItem> all, UUID fromBlockId) {
        return fromBlockId == null
                ? all.stream().findFirst().orElse(null)
                : all.stream()
                        .filter(b -> b.id().equals(fromBlockId))
                        .findFirst()
                        .orElseThrow(() -> TrainingProblems.notFound("block"));
    }

    /**
     * The sessions of the block an interview builds on that a clinician set (FR-TRN-43). The new
     * block keeps them exactly as they are: the coach never changes them.
     */
    List<BlockApi.SessionItem> clinicianSessions(UUID userId, UUID fromBlockId) {
        BlockApi.BlockItem base = base(blocks.list(userId).blocks(), fromBlockId);
        return base == null
                ? List.of()
                : base.sessions().stream()
                        .filter(s -> s.clinicianPlan() != null)
                        .toList();
    }

    private void goals(UUID userId, LocalDate today, StringBuilder out) {
        List<GoalsApi.GoalProgress> active = goals.progressBound(userId, today).goals();
        out.append("<goals>\n");
        if (active.isEmpty()) {
            out.append("No goals set yet.\n");
        }
        for (GoalsApi.GoalProgress g : active) {
            out.append("- ")
                    .append(esc(g.name()))
                    .append(": ")
                    .append(esc(g.summary()))
                    .append(" (")
                    .append(g.status().name().toLowerCase(Locale.ROOT).replace('_', ' '))
                    .append(")\n");
        }
        out.append("</goals>\n\n");
    }

    private Double attendance(UUID userId, LocalDate today, StringBuilder out) {
        LocalDate lastFullWeekEnd = today.with(TemporalAdjusters.previousOrSame(calendar.weekStart(userId)))
                .minusDays(1);
        // Which sessions attendance counts is configuration, with the starter session types.
        String attendance = SessionCatalog.starter().attendance();
        StatsApi.StatResponse attended = attendance == null
                ? null
                : stats.stat(
                        userId, attendance, "last:" + (ATTENDANCE_WEEKS * 7) + "@" + lastFullWeekEnd, "sum", false);
        out.append("<attendance>\n");
        Double perWeek = null;
        if (attended != null && attended.available() && attended.value() != null && attended.value() > 0) {
            perWeek = round1(attended.value() / ATTENDANCE_WEEKS);
            out.append("Days trained a week, averaged over the last ")
                    .append(ATTENDANCE_WEEKS)
                    .append(" full weeks: ")
                    .append(perWeek)
                    .append('\n');
        } else {
            out.append("No training days recorded in the last ")
                    .append(ATTENDANCE_WEEKS)
                    .append(" weeks.\n");
        }
        out.append("</attendance>\n\n");
        return perWeek;
    }

    private Integer sessionLength(UUID userId, StringBuilder out) {
        List<Long> lengths = sessions.findByUserIdAndStatusOrderByStartedAtDesc(userId, WorkoutStatus.FINISHED).stream()
                .filter(s -> s.getStartedAt() != null && s.getEndedAt() != null)
                .limit(SESSIONS_FOR_LENGTH)
                .map(s -> Duration.between(s.getStartedAt(), s.getEndedAt()).toMinutes())
                .filter(m -> m > 0)
                .sorted()
                .toList();
        out.append("<session_length>\n");
        Integer median = null;
        if (lengths.isEmpty()) {
            out.append("No finished sessions yet.\n");
        } else {
            int n = lengths.size();
            long mid =
                    n % 2 == 1 ? lengths.get(n / 2) : Math.round((lengths.get(n / 2 - 1) + lengths.get(n / 2)) / 2.0);
            median = (int) mid;
            out.append("Median length of the last ")
                    .append(n)
                    .append(" finished sessions: ")
                    .append(median)
                    .append(" min\n");
        }
        out.append("</session_length>\n\n");
        return median;
    }

    private void blocks(List<BlockApi.BlockItem> all, BlockApi.BlockItem base, StringBuilder out) {
        out.append("<blocks>\n");
        if (all.isEmpty()) {
            out.append("No blocks yet.\n");
        }
        for (BlockApi.BlockItem b : all.stream().limit(BLOCKS_SHOWN).toList()) {
            out.append("- ")
                    .append(esc(b.name()))
                    .append(" (")
                    .append(b.status().name().toLowerCase(Locale.ROOT))
                    .append(", ")
                    .append(b.weeks())
                    .append(" weeks")
                    .append(b.startDate() == null ? "" : ", started " + b.startDate())
                    .append(Objects.equals(b, base) ? ", the one this block builds on" : "")
                    .append(")\n");
            for (BlockApi.SessionItem s : b.sessions()) {
                out.append("  - ")
                        .append(esc(s.name()))
                        .append(
                                s.clinicianPlan() == null
                                        ? ""
                                        : " [a clinician's plan: the new block keeps it exactly as it is, so leave"
                                                + " it out of your draft and don't change, replace or drop it]")
                        .append(": ")
                        .append(esc(String.join(
                                ", ",
                                s.exercises().stream()
                                        .map(e ->
                                                e.exerciseName() + " " + e.sets() + "×" + e.repMin() + "–" + e.repMax())
                                        .toList())))
                        .append('\n');
            }
        }
        out.append("</blocks>\n\n");
    }

    private void baseExercises(UUID userId, BlockApi.BlockItem base, StringBuilder out) {
        ReportApi.BlockGrid grid = reports.blockGrid(userId, base.id());
        out.append("<last_block_progress>\n");
        int done = grid.weekTotals().stream()
                .mapToInt(ReportApi.GridWeek::sessionsDone)
                .sum();
        int planned = grid.weekTotals().stream()
                .mapToInt(ReportApi.GridWeek::sessionsPlanned)
                .sum();
        out.append("Sessions done: ")
                .append(done)
                .append(" of ")
                .append(planned)
                .append('\n');
        Set<UUID> seen = new HashSet<>();
        for (ReportApi.GridSession s : grid.sessions()) {
            for (ReportApi.GridExercise e : s.exercises()) {
                if (!seen.add(e.exerciseId())) {
                    continue;
                }
                List<ReportApi.GridExerciseCell> logged = e.cells().stream()
                        .filter(c -> c.volume() != null && c.volume().signum() > 0)
                        .toList();
                out.append("- ").append(esc(e.name())).append(": ");
                if (logged.isEmpty()) {
                    out.append("not logged in this block\n");
                    continue;
                }
                ReportApi.GridExerciseCell first = logged.getFirst();
                ReportApi.GridExerciseCell last = logged.getLast();
                out.append("latest week ")
                        .append(last.week())
                        .append(" sets ")
                        .append(esc(String.join(
                                ", ",
                                last.sets().stream()
                                        .map(set -> typed(set) + "×" + set.reps())
                                        .toList())));
                if (logged.size() > 1 && first.volume().signum() > 0) {
                    double change = last.volume()
                                    .subtract(first.volume())
                                    .divide(first.volume(), 4, RoundingMode.HALF_EVEN)
                                    .doubleValue()
                            * 100;
                    out.append("; volume ")
                            .append(change >= 0 ? "+" : "")
                            .append(round1(change))
                            .append("% since week ")
                            .append(first.week());
                }
                out.append('\n');
            }
        }
        List<ReportApi.Stall> stalls =
                reports.sessions(userId, base.id(), STALL_WEEKS).stalls();
        if (!stalls.isEmpty()) {
            out.append("Stalled (no improvement for ")
                    .append(STALL_WEEKS)
                    .append("+ weeks): ")
                    .append(esc(String.join(
                            ", ",
                            stalls.stream()
                                    .map(st -> st.name() + " " + st.weeks() + " weeks")
                                    .toList())))
                    .append('\n');
        }
        out.append("</last_block_progress>\n\n");
    }

    private Facts groups(UUID userId, LocalDate today, StringBuilder out) {
        LocalDate lastFullWeek = today.with(TemporalAdjusters.previousOrSame(calendar.weekStart(userId)))
                .minusDays(1);
        ReportApi.MuscleReport report = reports.muscles(userId, true, GROUP_WEEKS, lastFullWeek);
        Map<String, Double> sets = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        out.append("<weekly_sets_by_muscle_group>\nAverage over the last ")
                .append(GROUP_WEEKS)
                .append(" full weeks (secondary muscles at ")
                .append(plain(report.secondaryWeight()))
                .append("):\n");
        for (ReportApi.MuscleRow row : report.rows()) {
            names.put(row.key(), row.name());
            double avg = row.averageWeeklySets() == null
                    ? 0
                    : row.averageWeeklySets().doubleValue();
            sets.put(row.key(), round1(avg));
            out.append("- ")
                    .append(esc(row.name()))
                    .append(": ")
                    .append(round1(avg))
                    .append('\n');
        }
        out.append("</weekly_sets_by_muscle_group>\n\n");
        return new Facts(null, null, sets, names, 0);
    }

    private List<Ref> library(UUID userId, Set<UUID> inBase, StringBuilder out) {
        double secondary =
                settings.value(userId, "training.secondaryMuscleWeight").doubleValue();
        int defaultRest = settings.value(userId, "training.defaultRestSeconds").intValue();
        Set<UUID> logged = history.withHistory(userId);
        List<Ref> refs = new ArrayList<>();
        out.append("<your_exercises>\nref | name | equipment | muscle groups (primary; secondary) | history\n");
        int n = 0;
        List<ExerciseApi.ExerciseItem> own = exercises.list(userId, null, null, null, false).exercises().stream()
                .filter(e -> e.mergedIntoId() == null)
                .sorted(Comparator.comparing((ExerciseApi.ExerciseItem e) -> !inBase.contains(e.id()))
                        .thenComparing(e -> !logged.contains(e.id()))
                        .thenComparing(ExerciseApi.ExerciseItem::name))
                .toList();
        for (ExerciseApi.ExerciseItem e : own) {
            String ref = "L" + (++n);
            Map<String, Double> groups = groups(e.muscles(), secondary);
            refs.add(new Ref(
                    ref,
                    e.id(),
                    e.catalogKey(),
                    e.name(),
                    e.equipment().name(),
                    e.defaultRestSeconds(),
                    groups,
                    inBase.contains(e.id())));
            out.append(ref)
                    .append(" | ")
                    .append(esc(e.name()))
                    .append(" | ")
                    .append(e.equipment().name().toLowerCase(Locale.ROOT))
                    .append(" | ")
                    .append(groupWords(e.muscles()))
                    .append(" | ")
                    .append(
                            inBase.contains(e.id())
                                    ? "in the last block"
                                    : logged.contains(e.id()) ? "logged before" : "never logged")
                    .append('\n');
        }
        out.append("</your_exercises>\n\n<starter_exercises>\nref | name | equipment | muscle groups (primary;"
                + " secondary)\n");
        for (ExerciseApi.CatalogExerciseItem c : exercises.catalog(userId).exercises()) {
            String ref = "c:" + c.key();
            refs.add(new Ref(
                    ref,
                    null,
                    c.key(),
                    c.name(),
                    c.equipment().name(),
                    defaultRest,
                    groups(c.muscles(), secondary),
                    false));
            out.append(ref)
                    .append(" | ")
                    .append(esc(c.name()))
                    .append(" | ")
                    .append(c.equipment().name().toLowerCase(Locale.ROOT))
                    .append(" | ")
                    .append(groupWords(c.muscles()))
                    .append('\n');
        }
        out.append("</starter_exercises>\n\n");
        return refs;
    }

    /** Each group's share of a set: 1 when a primary muscle is in it, else the secondary weight. */
    static Map<String, Double> groups(List<ExerciseApi.ExerciseMuscleItem> muscles, double secondary) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (ExerciseApi.ExerciseMuscleItem m : muscles) {
            if (m.groupKey() == null) {
                continue;
            }
            double share = m.role() == MuscleRole.PRIMARY ? 1.0 : secondary;
            out.merge(m.groupKey(), share, Math::max);
        }
        return out;
    }

    private static String groupWords(List<ExerciseApi.ExerciseMuscleItem> muscles) {
        List<String> primary = new ArrayList<>();
        List<String> secondary = new ArrayList<>();
        for (ExerciseApi.ExerciseMuscleItem m : muscles) {
            String g = m.groupKey() == null ? m.key() : m.groupKey();
            List<String> into = m.role() == MuscleRole.PRIMARY ? primary : secondary;
            if (!into.contains(g)) {
                into.add(g);
            }
        }
        secondary.removeAll(primary);
        return String.join(", ", primary) + (secondary.isEmpty() ? "" : "; " + String.join(", ", secondary));
    }

    private void splits(StringBuilder out) {
        out.append("<split_templates>\n");
        for (SplitTemplates.Template t : templates.all()) {
            out.append("- ")
                    .append(t.name())
                    .append(": ")
                    .append(String.join(
                            ", ",
                            t.sessions().stream()
                                    .map(SplitTemplates.Session::name)
                                    .toList()))
                    .append(". ")
                    .append(t.description())
                    .append('\n');
        }
        out.append("</split_templates>\n\n");
    }

    private void purposes(StringBuilder out) {
        out.append("<purposes>\n");
        for (BlockDefaults.Purpose p : defaults.purposes()) {
            out.append("- ").append(p.key()).append(": ").append(p.label()).append('\n');
        }
        out.append("Roles and their sets, reps and rest for each purpose:\n");
        for (BlockDefaults.Purpose p : defaults.purposes()) {
            out.append("- ").append(p.key()).append(": ");
            List<String> parts = new ArrayList<>();
            for (BlockDefaults.Role role : BlockDefaults.Role.values()) {
                BlockDefaults.Prescription rx = defaults.prescribe(p.key(), role);
                parts.add(role.key() + " " + rx.sets() + "×" + rx.repMin() + "–" + rx.repMax() + ", rest "
                        + (rx.restSeconds() == null ? "the exercise's own" : rx.restSeconds() + " s"));
            }
            out.append(String.join("; ", parts)).append('\n');
        }
        out.append("</purposes>\n");
    }

    static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private static String plain(BigDecimal value) {
        return value == null ? "?" : value.stripTrailingZeros().toPlainString();
    }

    /** Names and words the person typed can't pass for tags (FR-CTX-09). */
    /** The weight as typed: kg goes without saying, as it always has; pounds say so (FR-TRN-49). */
    private static String typed(ReportApi.GridSet set) {
        return plain(set.enteredAmount()) + (set.enteredUnit() == WeightUnit.LB ? " lb" : "");
    }

    static String esc(String text) {
        return text == null ? "" : text.replace("<", "&lt;").replace(">", "&gt;");
    }
}
