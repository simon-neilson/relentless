package app.relentless.engine;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * One measurement reading, such as a weigh-in.
 *
 * @param occurredAt when it was taken, or null when only the date is known
 * @param definitionGroup readings are compared only within one group. It changes when the type's
 *     definition changes and the user hasn't said the versions are equivalent (FR-MEAS-05)
 */
public record Reading(LocalDate date, Instant occurredAt, double value, int definitionGroup, Provenance provenance) {

    private static final Comparator<Reading> FIRST_IN_DAY =
            Comparator.comparing(Reading::occurredAt, Comparator.nullsLast(Comparator.naturalOrder()));

    /**
     * One reading per day: the first that day, by time (SPEC §5.2). Readings with no time come after
     * timed ones; among those, the first in the list wins, so the source decides.
     */
    public static List<Reading> firstPerDay(List<Reading> readings) {
        Map<LocalDate, Reading> byDay = new TreeMap<>();
        for (Reading reading : readings) {
            byDay.merge(reading.date(), reading, (kept, next) -> FIRST_IN_DAY.compare(next, kept) < 0 ? next : kept);
        }
        return new ArrayList<>(byDay.values());
    }
}
