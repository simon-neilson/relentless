package app.relentless.goals;

import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.goals.GoalsApi.MovingFigure;
import app.relentless.goals.GoalsApi.MovingVerdict;
import app.relentless.stats.MetricSeries;
import app.relentless.stats.Metrics;
import app.relentless.stats.Snapshot;
import app.relentless.stats.source.DailyValue;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * What's moving with a goal (FR-GOAL-17, D51): the figures that tend to move a goal of its kind,
 * each judged against the person's own recent past, by code with no AI.
 *
 * <p>Which figures go with which kind of goal is configuration ({@value #RESOURCE}). Each is
 * compared over the last {@value #RECENT_DAYS} complete days with the {@value #USUAL_DAYS} before
 * them, in the direction that helps the goal, against its usual week-to-week spread.
 */
@Component
public final class MovingWith {

    static final String RESOURCE = "goals/moving-with.yml";

    /** The recent stretch, in complete days up to yesterday. */
    static final int RECENT_DAYS = 28;

    /** The stretch before it that's the person's usual. */
    static final int USUAL_DAYS = 56;

    /** Days with data each stretch needs, or the figure is left out. */
    static final int MIN_DAYS = 14;

    /** A week of the usual stretch counts towards the spread with at least this many days. */
    static final int MIN_DAYS_IN_WEEK = 3;

    /** Weeks the spread needs. */
    static final int MIN_WEEKS = 3;

    /** The smallest spread, as a share of the usual figure, so a very steady figure isn't jumpy. */
    static final double MIN_SPREAD_SHARE = 0.05;

    /** A move of this many spreads fills the bar. */
    static final double FULL_BAR = 3;

    /** Which way a figure goes. */
    public enum Way {
        UP,
        DOWN
    }

    record Related(String metric, Way helps) {}

    record Kind(String metric, Way wants, List<Related> related) {}

    record ConfigFile(int version, List<Kind> goals) {}

    /** A figure judged against its usual (FR-GOAL-17). */
    record Judged(double recent, double usual, MovingVerdict verdict, double size) {}

    private final Metrics metrics;
    private final List<Kind> kinds;

    @Autowired
    MovingWith(Metrics metrics) {
        this(metrics, new ClassPathResource(RESOURCE));
    }

    MovingWith(Metrics metrics, Resource resource) {
        this.metrics = metrics;
        this.kinds = read(resource).goals();
        for (Kind kind : kinds) {
            if (kind.metric() == null || kind.wants() == null || kind.related() == null) {
                throw new IllegalStateException("Every goal kind in " + RESOURCE + " needs metric, wants and related");
            }
            for (Related related : kind.related()) {
                if (related.metric() == null || related.helps() == null || !Metrics.isKnown(related.metric())) {
                    throw new IllegalStateException("Unknown related figure in " + RESOURCE + ": " + related.metric());
                }
            }
        }
    }

    /**
     * The figures moving with {@code goal}, in the configured order. {@code all} is every goal, so
     * a figure with a goal of its own takes that goal's status. Food figures show only while food
     * is in use (FR-TRD-12).
     */
    List<MovingFigure> of(Snapshot snapshot, GoalProgress goal, List<GoalProgress> all, boolean foodInUse) {
        Optional<Way> wants = wants(goal);
        if (goal.metric() == null || wants.isEmpty()) {
            return List.of();
        }
        LocalDate end = snapshot.today();
        LocalDate from = end.minusDays(RECENT_DAYS + USUAL_DAYS);
        List<MovingFigure> found = new ArrayList<>();
        for (Related related : related(goal.metric(), wants.get())) {
            if (!foodInUse && isFood(related.metric())) {
                continue;
            }
            if (!Metrics.isKnown(related.metric(), snapshot)) {
                continue;
            }
            MetricSeries series = metrics.series(related.metric(), snapshot, from, end.minusDays(1));
            if (!series.available()) {
                continue;
            }
            Optional<Judged> judged = judge(series.values(), end, related.helps());
            if (judged.isEmpty()) {
                continue;
            }
            Judged j = judged.get();
            Optional<GoalStatus> own = all.stream()
                    .filter(other -> other != goal && related.metric().equals(other.metric()))
                    .map(GoalProgress::status)
                    .findFirst();
            MovingVerdict verdict = own.map(MovingWith::verdictOf).orElse(j.verdict());
            found.add(new MovingFigure(
                    related.metric(),
                    series.label(),
                    series.unit(),
                    related.helps() == Way.UP,
                    round(j.recent()),
                    round(j.usual()),
                    verdict,
                    round(j.size()),
                    own.isPresent()));
        }
        return found;
    }

    /** The figures configured for a goal metric that wants to go one way. */
    List<Related> related(String goalMetric, Way wants) {
        return kinds.stream()
                .filter(kind -> kind.wants() == wants && matches(kind.metric(), goalMetric))
                .findFirst()
                .map(Kind::related)
                .orElse(List.of());
    }

    /**
     * Judges a figure's daily values: the last {@value #RECENT_DAYS} complete days before {@code
     * end} against the {@value #USUAL_DAYS} before them. Empty when either has too few days, or the
     * usual has too few weeks to know its spread.
     */
    static Optional<Judged> judge(List<DailyValue> values, LocalDate end, Way helps) {
        LocalDate recentFrom = end.minusDays(RECENT_DAYS);
        LocalDate usualFrom = recentFrom.minusDays(USUAL_DAYS);
        List<DailyValue> recent = within(values, recentFrom, end);
        List<DailyValue> usual = within(values, usualFrom, recentFrom);
        if (recent.size() < MIN_DAYS || usual.size() < MIN_DAYS) {
            return Optional.empty();
        }
        List<Double> weeks = new ArrayList<>();
        for (int week = 0; week < USUAL_DAYS / 7; week++) {
            List<DailyValue> days = within(values, usualFrom.plusDays(week * 7L), usualFrom.plusDays(week * 7L + 7));
            if (days.size() >= MIN_DAYS_IN_WEEK) {
                weeks.add(mean(days));
            }
        }
        if (weeks.size() < MIN_WEEKS) {
            return Optional.empty();
        }
        double recentMean = mean(recent);
        double usualMean = mean(usual);
        double spread = Math.max(spread(weeks), Math.max(Math.abs(usualMean) * MIN_SPREAD_SHARE, 1e-9));
        double move = recentMean - usualMean;
        double helpful = helps == Way.UP ? move : -move;
        double z = helpful / spread;
        MovingVerdict verdict = z > 1 ? MovingVerdict.HELPING : z < -1 ? MovingVerdict.WATCH : MovingVerdict.USUAL;
        double size = Math.max(-1, Math.min(1, z / FULL_BAR));
        return Optional.of(new Judged(recentMean, usualMean, verdict, size));
    }

    /** Which way a goal wants its figure to go, when it can be told. */
    static Optional<Way> wants(GoalProgress goal) {
        if (goal.comparator() == TargetComparator.AT_MOST) {
            return Optional.of(Way.DOWN);
        }
        if (goal.comparator() == TargetComparator.AT_LEAST) {
            return Optional.of(Way.UP);
        }
        if (goal.start() != null && goal.target() != null) {
            double target = goal.target().doubleValue();
            if (target < goal.start()) {
                return Optional.of(Way.DOWN);
            }
            if (target > goal.start()) {
                return Optional.of(Way.UP);
            }
        }
        return Optional.empty();
    }

    static MovingVerdict verdictOf(GoalStatus status) {
        return switch (status) {
            case DONE, ON_TRACK -> MovingVerdict.HELPING;
            case BEHIND, OFF_TRACK -> MovingVerdict.WATCH;
            default -> MovingVerdict.USUAL;
        };
    }

    /** Food and drink figures, shown only while food is in use (FR-TRD-12). */
    static boolean isFood(String metric) {
        return metric.startsWith("intake.")
                || metric.startsWith("energy.")
                || metric.startsWith("meals.")
                || metric.startsWith("alcohol.");
    }

    private static boolean matches(String pattern, String metric) {
        if (pattern.equals("measurement.*.trend")) {
            return metric.startsWith("measurement.") && metric.endsWith(".trend");
        }
        return pattern.equals(metric);
    }

    /** Complete days with a figure, from {@code from} up to but not including {@code to}. */
    private static List<DailyValue> within(List<DailyValue> values, LocalDate from, LocalDate to) {
        return values.stream()
                .filter(v -> !v.partial()
                        && v.value() != 0
                        && !v.date().isBefore(from)
                        && v.date().isBefore(to))
                .toList();
    }

    private static double mean(List<DailyValue> values) {
        return values.stream().mapToDouble(DailyValue::value).average().orElse(0);
    }

    private static double spread(List<Double> values) {
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double variance = values.stream()
                .mapToDouble(v -> (v - mean) * (v - mean))
                .average()
                .orElse(0);
        return Math.sqrt(variance);
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static ConfigFile read(Resource resource) {
        YAMLMapper mapper = YAMLMapper.builder()
                .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .build();
        try (InputStream in = resource.getInputStream()) {
            return mapper.readValue(in, ConfigFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }
}
