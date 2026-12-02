package app.relentless.training;

import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * A Train session's figures by quantity, and its type's headline total worked out from its sets
 * (FR-TRN-40): what targets and "beat last time" use. Only sets that count are added up.
 */
final class SessionHeadlines {

    private SessionHeadlines() {}

    /** A session's sets, added up by quantity. */
    record Totals(int seconds, BigDecimal meters, int count, int sets) {

        static Totals of(List<SetEntry> sets) {
            int seconds = 0;
            BigDecimal meters = BigDecimal.ZERO;
            int count = 0;
            int n = 0;
            for (SetEntry s : sets) {
                if (!s.getKind().counts()) {
                    continue;
                }
                n++;
                seconds += s.getDurationSeconds() == null ? 0 : s.getDurationSeconds();
                meters = s.getDistanceMeters() == null ? meters : meters.add(s.getDistanceMeters());
                count += s.getCount() == null ? 0 : s.getCount();
            }
            return new Totals(seconds, meters, count, n);
        }
    }

    /**
     * The type's headline total for a session, or empty when the type has none or the sets hold
     * nothing it's worked out from.
     *
     * @param minutes the session's own length, for a total from minutes when no set was timed
     */
    static Optional<BigDecimal> value(SessionRegistry.Type type, List<SetEntry> sets, long minutes) {
        return headline(type).flatMap(total -> value(total, sets, minutes));
    }

    /** The type's headline total, if it names one. */
    static Optional<SessionCatalog.Total> headline(SessionRegistry.Type type) {
        if (type == null || type.headline() == null) {
            return Optional.empty();
        }
        return type.totals().stream()
                .filter(t -> t.key().equals(type.headline()))
                .findFirst();
    }

    static Optional<BigDecimal> value(SessionCatalog.Total total, List<SetEntry> sets, long minutes) {
        List<SetEntry> counted = sets.stream().filter(s -> s.getKind().counts()).toList();
        List<BigDecimal> each = counted.stream()
                .map(s -> amount(total.from(), total.unit(), s))
                .filter(v -> v != null)
                .toList();
        BigDecimal result = switch (total.report()) {
            case SUM ->
                each.isEmpty()
                        ? (total.from() == SessionCatalog.Source.MINUTES && minutes > 0
                                ? BigDecimal.valueOf(minutes)
                                : null)
                        : each.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            case LATEST -> each.isEmpty() ? null : each.getLast();
            case BEST ->
                each.stream()
                        .reduce(total.better() == SessionCatalog.Better.LESS ? BigDecimal::min : BigDecimal::max)
                        .orElse(null);
            case RATE -> rate(total, counted);
        };
        return Optional.ofNullable(result).map(v -> v.setScale(2, RoundingMode.HALF_EVEN));
    }

    private static BigDecimal rate(SessionCatalog.Total total, List<SetEntry> sets) {
        BigDecimal top = BigDecimal.ZERO;
        BigDecimal bottom = BigDecimal.ZERO;
        for (SetEntry s : sets) {
            BigDecimal a = amount(total.from(), null, s);
            BigDecimal b = amount(total.per(), null, s);
            if (a != null && b != null && b.signum() > 0) {
                top = top.add(a);
                bottom = bottom.add(b);
            }
        }
        return bottom.signum() == 0 ? null : top.divide(bottom, 4, RoundingMode.HALF_EVEN);
    }

    /** One set's amount of a quantity: minutes from its time, kilometres (or metres) from its distance. */
    private static BigDecimal amount(SessionCatalog.Source from, String unit, SetEntry s) {
        if (from == SessionCatalog.Source.RECORDED) {
            // A source's figure isn't in any set (FR-SRC-04).
            return null;
        }
        if (from == SessionCatalog.Source.MINUTES) {
            return s.getDurationSeconds() == null
                    ? null
                    : BigDecimal.valueOf(s.getDurationSeconds())
                            .divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_EVEN);
        }
        if (s.getDistanceMeters() == null) {
            return null;
        }
        boolean metres = unit != null && unit.toLowerCase(Locale.ROOT).equals("m");
        return metres
                ? s.getDistanceMeters()
                : s.getDistanceMeters().divide(BigDecimal.valueOf(1000), 4, RoundingMode.HALF_EVEN);
    }
}
