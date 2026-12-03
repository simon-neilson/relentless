package app.relentless.recap;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.targets.TargetCadence;
import app.relentless.goals.GoalWeek;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalMilestone;
import app.relentless.goals.GoalsApi.GoalMilestones;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.goals.GoalsService;
import app.relentless.goals.TodayLayouts;
import app.relentless.recap.RecapApi.RecapAgainstUsual;
import app.relentless.recap.RecapApi.RecapCategory;
import app.relentless.recap.RecapApi.RecapDay;
import app.relentless.recap.RecapApi.RecapFigure;
import app.relentless.recap.RecapApi.RecapFood;
import app.relentless.recap.RecapApi.RecapGoal;
import app.relentless.recap.RecapApi.RecapGoalFigure;
import app.relentless.recap.RecapApi.RecapMoment;
import app.relentless.recap.RecapApi.RecapMomentKind;
import app.relentless.recap.RecapApi.RecapNext;
import app.relentless.recap.RecapApi.RecapNextKind;
import app.relentless.recap.RecapApi.RecapSessions;
import app.relentless.recap.RecapApi.RecapType;
import app.relentless.recap.RecapApi.RecapWeekItem;
import app.relentless.recap.RecapApi.WeekRecap;
import app.relentless.sessions.SessionRegistry;
import app.relentless.settings.SettingsService;
import app.relentless.stats.MetricSeries;
import app.relentless.stats.Metrics;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.DayRecord;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Your week (FR-COACH-11): a week told as a short story, worked out by code from what was
 * recorded, with no AI, so it costs nothing. Nothing in it is estimated or filled in (FR-TRN-45).
 */
@Service
public class RecapService {

    /**
     * The figures on the Your figures card, in order (Appendix B {@code recap.metrics}). They're
     * read only for a person with data on them, and a figure with a goal of its own has its goal's
     * card instead.
     */
    static final List<String> FIGURES =
            List.of("activity.steps", "sleep.duration", "heart.resting", "activity.activeMinutes");

    /** Days before the week the person's usual is worked out over, as their normal is (FR-TRD-13). */
    static final int USUAL_DAYS = 56;

    /** Days with data needed before the week for a usual (FR-TRD-13). */
    static final int USUAL_MIN_DAYS = 14;

    /** Weeks Earlier weeks looks back over, at most. */
    static final int MAX_WEEKS = 104;

    private final SnapshotLoader loader;
    private final GoalsService goals;
    private final Metrics metrics;
    private final SettingsService settings;
    private final TodayLayouts layouts;
    private final RowLevelSecurity rowLevelSecurity;

    RecapService(
            SnapshotLoader loader,
            GoalsService goals,
            Metrics metrics,
            SettingsService settings,
            TodayLayouts layouts,
            RowLevelSecurity rowLevelSecurity) {
        this.loader = loader;
        this.goals = goals;
        this.metrics = metrics;
        this.settings = settings;
        this.layouts = layouts;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    /** Settings that shape the story (Appendix B). */
    record Limits(int todayDays, int minDays, int maxGoalCards, int metricMinDays, int cardSeconds) {}

    /**
     * The story of the week holding {@code date}, or of the last week that has ended when it's
     * null.
     */
    @Transactional(readOnly = true)
    public WeekRecap week(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        Snapshot snapshot = loader.load(userId);
        LocalDate thisWeek = weekOf(snapshot.today(), snapshot);
        LocalDate start = date == null ? thisWeek.minusWeeks(1) : weekOf(date, snapshot);
        if (start.isAfter(thisWeek)) {
            throw Problems.badRequest("That week hasn't started yet.");
        }
        Limits limits = limits(userId);
        List<GoalWeek> weeks = goals.week(userId, snapshot, start);
        boolean foodInUse = layouts.foodInUse(userId);
        WeekRecap recap = build(snapshot, start, weeks, limits, foodInUse);
        LocalDate previous = start.minusWeeks(1);
        boolean previousHasData =
                snapshot.earliest().map(e -> !e.isAfter(previous.plusDays(6))).orElse(false)
                        && daysWithData(snapshot, previous).size() >= limits.minDays();
        LocalDate next = start.plusWeeks(1);
        return new WeekRecap(
                recap.weekStart(),
                recap.weekEnd(),
                recap.ended(),
                recap.hasStory(),
                recap.onToday(),
                recap.goalsTotal(),
                recap.goalsOnTrack(),
                recap.goals(),
                recap.moreGoals(),
                recap.daysWithData(),
                recap.moments(),
                recap.sessions(),
                recap.figures(),
                recap.food(),
                recap.next(),
                previousHasData ? previous : null,
                next.isBefore(thisWeek) ? next : null,
                recap.cardSeconds());
    }

    /** The weeks with a story, newest first, for Earlier weeks: the last that ended back to the first data. */
    @Transactional(readOnly = true)
    public List<RecapWeekItem> weeks(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Snapshot snapshot = loader.load(userId);
        if (snapshot.earliest().isEmpty()) {
            return List.of();
        }
        int minDays = limits(userId).minDays();
        LocalDate first = weekOf(snapshot.earliest().get(), snapshot);
        List<RecapWeekItem> found = new ArrayList<>();
        LocalDate start = weekOf(snapshot.today(), snapshot).minusWeeks(1);
        for (int i = 0; i < MAX_WEEKS && !start.isBefore(first); i++, start = start.minusWeeks(1)) {
            int days = daysWithData(snapshot, start).size();
            if (days >= minDays) {
                found.add(new RecapWeekItem(start, start.plusDays(6), days));
            }
        }
        return found;
    }

    private Limits limits(UUID userId) {
        return new Limits(
                settings.value(userId, "recap.todayDays").asInt(),
                settings.value(userId, "recap.minDays").asInt(),
                settings.value(userId, "recap.maxGoalCards").asInt(),
                settings.value(userId, "recap.metricMinDays").asInt(),
                settings.value(userId, "recap.cardSeconds").asInt());
    }

    /** The story, from the week's goals and the snapshot. Separate from the database for tests. */
    WeekRecap build(Snapshot snapshot, LocalDate start, List<GoalWeek> weeks, Limits limits, boolean foodInUse) {
        LocalDate end = start.plusDays(6);
        LocalDate today = snapshot.today();
        boolean ended = end.isBefore(today);

        List<GoalWeek> judged = weeks.stream().filter(GoalWeek::judged).toList();
        int onTrack = (int) judged.stream().filter(GoalWeek::onTrack).count();
        List<RecapGoal> cards = weeks.stream()
                .filter(w -> w.progress().status() != GoalStatus.PAUSED)
                .map(w -> goal(w, start))
                .toList();
        int more = Math.max(0, cards.size() - limits.maxGoalCards());
        cards = cards.subList(0, Math.min(cards.size(), limits.maxGoalCards()));

        Set<String> goalMetrics = new TreeSet<>();
        for (GoalWeek w : weeks) {
            if (w.progress().metric() != null) {
                goalMetrics.add(w.progress().metric());
            }
        }
        RecapSessions sessions = sessions(snapshot, start, end);
        List<RecapFigure> figures = figures(snapshot, start, end, goalMetrics, limits.metricMinDays());
        RecapFood food = foodInUse ? food(snapshot, start, end) : null;
        Set<LocalDate> data = daysWithData(snapshot, start);
        boolean hasStory = data.size() >= limits.minDays() || !judged.isEmpty();
        boolean onToday = hasStory && ended && !today.isAfter(end.plusDays(limits.todayDays()));
        return new WeekRecap(
                start,
                end,
                ended,
                hasStory,
                onToday,
                judged.size(),
                onTrack,
                cards,
                more,
                data.size(),
                moments(weeks, start),
                sessions,
                figures,
                food,
                next(weeks),
                null,
                null,
                limits.cardSeconds());
    }

    static RecapGoal goal(GoalWeek w, LocalDate start) {
        GoalProgress g = w.progress();
        boolean daily = g.cadence() == TargetCadence.DAILY;
        RecapGoalFigure figure;
        if (!w.judged() && w.weekFigure() == null) {
            figure = RecapGoalFigure.NO_DATA;
        } else {
            figure = switch (g.cadence()) {
                case DAILY -> g.kind() == GoalKind.HABIT ? RecapGoalFigure.DAYS_TICKED : RecapGoalFigure.DAYS_MET;
                case WEEKLY -> RecapGoalFigure.WEEK_TOTAL;
                case MONTHLY -> RecapGoalFigure.MONTH_SO_FAR;
                case BY_DATE -> RecapGoalFigure.CHANGE_BY_DATE;
                case ONGOING -> RecapGoalFigure.CHANGE_ONGOING;
            };
        }
        List<RecapDay> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            GoalStatus s = daily && i < w.dayStatuses().size() ? w.dayStatuses().get(i) : null;
            Boolean met = s == null || !isJudged(s) ? null : (s == GoalStatus.DONE || s == GoalStatus.ON_TRACK);
            days.add(new RecapDay(start.plusDays(i), w.dayValues().get(i), met));
        }
        return new RecapGoal(
                g.id(),
                g.name(),
                g.kind(),
                g.metric(),
                g.comparator(),
                g.target(),
                g.targetHigh(),
                g.unit(),
                g.cadence(),
                figure,
                w.weekStatus(),
                w.daysMet(),
                w.daysJudged(),
                w.weekFigure(),
                w.change(),
                w.aheadOfLine(),
                g.due(),
                w.streak(),
                days);
    }

    private static boolean isJudged(GoalStatus s) {
        return s == GoalStatus.DONE || s == GoalStatus.ON_TRACK || s == GoalStatus.BEHIND || s == GoalStatus.OFF_TRACK;
    }

    /**
     * The week's moments, biggest first: goals reached, milestones reached (FR-GOAL-19), new lows
     * and highs, best weeks, then streaks reaching 3, 5, 10 or a multiple of 10.
     */
    static List<RecapMoment> moments(List<GoalWeek> weeks, LocalDate weekStart) {
        LocalDate weekEnd = weekStart.plusDays(6);
        List<RecapMoment> found = new ArrayList<>();
        for (GoalWeek w : weeks) {
            GoalProgress g = w.progress();
            if (w.reached()) {
                found.add(moment(RecapMomentKind.GOAL_REACHED, g, w.weekFigure(), null));
            }
        }
        for (GoalWeek w : weeks) {
            GoalProgress g = w.progress();
            if (g.milestones() == null) {
                continue;
            }
            for (GoalMilestone m : g.milestones().items()) {
                LocalDate on = m.reachedOn();
                if (!m.last() && on != null && !on.isBefore(weekStart) && !on.isAfter(weekEnd)) {
                    found.add(moment(RecapMomentKind.MILESTONE_REACHED, g, m.value(), m.number()));
                }
            }
        }
        for (GoalWeek w : weeks) {
            GoalProgress g = w.progress();
            if (w.newLow()) {
                found.add(moment(RecapMomentKind.NEW_LOW, g, w.weekFigure(), null));
            } else if (w.newHigh()) {
                found.add(moment(RecapMomentKind.NEW_HIGH, g, w.weekFigure(), null));
            }
        }
        for (GoalWeek w : weeks) {
            if (w.bestWeek()) {
                found.add(moment(RecapMomentKind.BEST_WEEK, w.progress(), w.weekFigure(), null));
            }
        }
        for (GoalWeek w : weeks) {
            if (w.streakReached() > 0) {
                found.add(moment(RecapMomentKind.STREAK, w.progress(), null, w.streakReached()));
            }
        }
        return found;
    }

    private static RecapMoment moment(RecapMomentKind kind, GoalProgress g, Double value, Integer count) {
        return new RecapMoment(kind, g.id(), g.name(), value, g.unit(), count, g.cadence());
    }

    /**
     * What next week needs: the goal furthest behind, else the next milestone and its date
     * (FR-GOAL-20), else keep going (FR-COACH-11).
     */
    static RecapNext next(List<GoalWeek> weeks) {
        List<GoalWeek> active = weeks.stream()
                .filter(w -> w.progress().status() != GoalStatus.PAUSED)
                .toList();
        if (active.isEmpty()) {
            return new RecapNext(RecapNextKind.SET_GOALS, null, null, null, null, null, null);
        }
        GoalWeek worst = active.stream()
                .filter(w -> w.judged() && !w.onTrack())
                .max(Comparator.comparingDouble((GoalWeek w) -> w.weekStatus() == GoalStatus.OFF_TRACK ? 1 : 0)
                        .thenComparingDouble(w -> w.progress().severity()))
                .orElse(null);
        if (worst == null) {
            boolean any = active.stream().anyMatch(GoalWeek::judged);
            if (!any) {
                return new RecapNext(RecapNextKind.NOTHING_JUDGED, null, null, null, null, null, null);
            }
            for (GoalWeek w : active) {
                GoalProgress g = w.progress();
                GoalMilestones ms = g.milestones();
                if (ms == null || ms.next() == null) {
                    continue;
                }
                for (GoalMilestone m : ms.items()) {
                    if (m.number() == ms.next() && !m.last()) {
                        return new RecapNext(
                                RecapNextKind.NEXT_MILESTONE,
                                g.id(),
                                g.name(),
                                m.value(),
                                g.unit(),
                                g.comparator(),
                                m.due());
                    }
                }
            }
            return new RecapNext(RecapNextKind.KEEP_GOING, null, null, null, null, null, null);
        }
        GoalProgress g = worst.progress();
        double target = g.target().doubleValue();
        RecapNextKind kind;
        Double amount;
        if (g.kind() == GoalKind.HABIT) {
            kind = RecapNextKind.TICKS;
            amount = g.cadence() == TargetCadence.WEEKLY ? target : null;
        } else {
            switch (g.cadence()) {
                case DAILY -> {
                    kind = RecapNextKind.EACH_DAY;
                    amount = target;
                }
                case WEEKLY -> {
                    kind = RecapNextKind.WEEK_TARGET;
                    amount = target;
                }
                case MONTHLY -> {
                    kind = RecapNextKind.MONTH_LEFT;
                    amount = Math.max(0, target - (g.value() == null ? 0 : g.value()));
                }
                case BY_DATE -> {
                    kind = RecapNextKind.BACK_TO_LINE;
                    amount = worst.aheadOfLine() == null ? null : Math.abs(worst.aheadOfLine());
                }
                default -> {
                    kind = RecapNextKind.KEEP_MOVING;
                    amount = null;
                }
            }
        }
        return new RecapNext(kind, g.id(), g.name(), amount, g.unit(), g.comparator(), g.due());
    }

    /** The week's sessions, by category and type, most first (FR-TRN-39). */
    RecapSessions sessions(Snapshot snapshot, LocalDate start, LocalDate end) {
        SessionRegistry registry = snapshot.sessions();
        List<RecapCategory> categories = new ArrayList<>();
        Set<LocalDate> allDays = new TreeSet<>();
        int count = 0;
        double minutes = 0;
        for (SessionRegistry.Category c : registry.categories()) {
            String base = SessionRegistry.PREFIX + c.key() + ".";
            Map<LocalDate, Double> counts = values(snapshot, base + SessionRegistry.COUNT, start, end);
            int n = (int) Math.round(
                    counts.values().stream().mapToDouble(Double::doubleValue).sum());
            if (n == 0) {
                continue;
            }
            double mins = sum(values(snapshot, base + SessionRegistry.MINUTES, start, end));
            List<LocalDate> days = counts.entrySet().stream()
                    .filter(e -> e.getValue() > 0)
                    .map(Map.Entry::getKey)
                    .toList();
            List<RecapType> types = new ArrayList<>();
            for (SessionRegistry.Type t : registry.typesIn(c)) {
                String tb = base + t.key() + ".";
                int tn = (int) Math.round(sum(values(snapshot, tb + SessionRegistry.COUNT, start, end)));
                if (tn > 0) {
                    types.add(new RecapType(
                            t.key(),
                            t.name(),
                            tn,
                            round(sum(values(snapshot, tb + SessionRegistry.MINUTES, start, end)))));
                }
            }
            types.sort(Comparator.comparingInt(RecapType::count).reversed());
            categories.add(new RecapCategory(c.key(), c.name(), c.icon(), n, round(mins), days, types));
            allDays.addAll(days);
            count += n;
            minutes += mins;
        }
        if (count == 0) {
            return null;
        }
        categories.sort(Comparator.comparingInt(RecapCategory::count).reversed());
        return new RecapSessions(count, round(minutes), List.copyOf(allDays), categories);
    }

    /** The person's figures against their usual, leaving out any with a goal (FR-COACH-11, FR-TRD-13). */
    // INTEGRATION(normal): read the normal from the stats service once FR-TRD-13 is built (M14), so both agree.
    List<RecapFigure> figures(Snapshot snapshot, LocalDate start, LocalDate end, Set<String> goalMetrics, int minDays) {
        List<RecapFigure> found = new ArrayList<>();
        for (String metric : FIGURES) {
            if (goalMetrics.contains(metric) || !Metrics.isKnown(metric, snapshot)) {
                continue;
            }
            MetricSeries series = metrics.series(metric, snapshot, start.minusDays(USUAL_DAYS), end);
            if (!series.available()) {
                continue;
            }
            List<Double> week = new ArrayList<>();
            List<Double> before = new ArrayList<>();
            for (DailyValue v : series.complete()) {
                if (v.date().isBefore(start)) {
                    before.add(v.value());
                } else {
                    week.add(v.value());
                }
            }
            if (week.size() < minDays) {
                continue;
            }
            double average =
                    week.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            Double low = null;
            Double high = null;
            Double usual = null;
            Double change = null;
            RecapAgainstUsual against = RecapAgainstUsual.UNKNOWN;
            if (before.size() >= USUAL_MIN_DAYS) {
                List<Double> sorted = before.stream().sorted().toList();
                low = round(percentile(sorted, 0.25));
                high = round(percentile(sorted, 0.75));
                usual = round(percentile(sorted, 0.5));
                change = round(average - usual);
                against = average > high
                        ? RecapAgainstUsual.ABOVE
                        : average < low ? RecapAgainstUsual.BELOW : RecapAgainstUsual.WITHIN;
            }
            found.add(new RecapFigure(
                    metric,
                    series.label(),
                    series.unit(),
                    round(average),
                    week.size(),
                    low,
                    high,
                    usual,
                    change,
                    against));
        }
        return found;
    }

    /** Food over the week's days with any logged (FR-TRD-12); null with none. */
    RecapFood food(Snapshot snapshot, LocalDate start, LocalDate end) {
        Map<LocalDate, Double> kcal = new TreeMap<>();
        for (Map.Entry<LocalDate, DayRecord> e :
                snapshot.records().subMap(start, true, end, true).entrySet()) {
            DayRecord r = e.getValue();
            if (r.nutrition() != null
                    && r.nutrition().kcal() != null
                    && r.nutrition().kcal() > 0) {
                kcal.put(e.getKey(), r.nutrition().kcal());
            }
        }
        if (kcal.isEmpty()) {
            return null;
        }
        Double protein = average(values(snapshot, "intake.protein", start, end), kcal.keySet());
        Double balance = average(values(snapshot, "energy.balance", start, end), kcal.keySet());
        return new RecapFood(
                kcal.size(),
                round(kcal.values().stream()
                        .mapToDouble(Double::doubleValue)
                        .average()
                        .orElse(0)),
                protein == null ? null : round(protein),
                balance == null ? null : round(balance));
    }

    /**
     * The week's days with anything recorded: entries, steps or a device's burn, a session, or one
     * of the figures.
     */
    Set<LocalDate> daysWithData(Snapshot snapshot, LocalDate start) {
        LocalDate end = start.plusDays(6);
        Set<LocalDate> days = new TreeSet<>();
        for (DayRecord r : snapshot.records().subMap(start, true, end, true).values()) {
            if (r.entryCount() > 0
                    || r.steps() != null
                    || r.deviceActiveKcal() != null
                    || r.movement().sessions() != null) {
                days.add(r.date());
            }
        }
        for (String metric : FIGURES) {
            if (Metrics.isKnown(metric, snapshot)) {
                days.addAll(values(snapshot, metric, start, end).keySet());
            }
        }
        return days;
    }

    private Map<LocalDate, Double> values(Snapshot snapshot, String metric, LocalDate from, LocalDate to) {
        Map<LocalDate, Double> found = new TreeMap<>();
        if (!Metrics.isKnown(metric, snapshot)) {
            return found;
        }
        MetricSeries series = metrics.series(metric, snapshot, from, to);
        if (!series.available()) {
            return found;
        }
        for (DailyValue v : series.complete()) {
            found.put(v.date(), v.value());
        }
        return found;
    }

    private static Double average(Map<LocalDate, Double> values, Set<LocalDate> on) {
        List<Double> picked = values.entrySet().stream()
                .filter(e -> on.contains(e.getKey()))
                .map(Map.Entry::getValue)
                .toList();
        return picked.isEmpty()
                ? null
                : picked.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private static double sum(Map<LocalDate, Double> values) {
        return values.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    /** The value at a share of the way through sorted figures, between neighbours. */
    static double percentile(List<Double> sorted, double share) {
        double at = share * (sorted.size() - 1);
        int lo = (int) Math.floor(at);
        int hi = (int) Math.ceil(at);
        return sorted.get(lo) + (sorted.get(hi) - sorted.get(lo)) * (at - lo);
    }

    static LocalDate weekOf(LocalDate date, Snapshot snapshot) {
        return date.with(TemporalAdjusters.previousOrSame(snapshot.weekStart()));
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
