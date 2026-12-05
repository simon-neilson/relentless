package app.relentless.sync;

import app.relentless.sync.seams.ActiveKcalMethod;
import app.relentless.sync.seams.DeviceDay;
import app.relentless.sync.seams.DeviceProvenance;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * One hub's totals for a day: what its phone worked out, each app's records totalled on their own
 * and the largest app winning (FR-DEV-06). Each value is null when the type is off or had no data.
 *
 * @param origins the apps that contributed, comma-separated
 */
record HubDay(
        @Nullable Integer steps,
        @Nullable List<Integer> stepsByHour,
        @Nullable Double totalKcal,
        @Nullable Double activeKcal,
        ActiveKcalMethod activeMethod,
        @Nullable Double distanceM,
        @Nullable Double floors,
        Instant asOf,
        @Nullable String origins) {

    /**
     * The day across hubs (FR-DEV-12): for each metric the larger of the hubs' figures, never a sum,
     * as two apps compete (FR-DEV-06). The hourly steps are the hours of the hub whose steps won, and
     * active calories keep the method of the hub whose figure won. With one hub, it's that hub's day.
     */
    static HubDay combine(List<HubDay> days) {
        if (days.isEmpty()) {
            throw new IllegalArgumentException("No hub has this day");
        }
        if (days.size() == 1) {
            return days.getFirst();
        }
        HubDay stepsWinner = winner(days, HubDay::steps);
        HubDay activeWinner = winner(days, HubDay::activeKcal);
        Set<String> origins = new LinkedHashSet<>();
        for (HubDay day : days) {
            String apps = day.origins();
            if (apps != null) {
                for (String origin : apps.split(",")) {
                    if (!origin.isBlank()) {
                        origins.add(origin.strip());
                    }
                }
            }
        }
        return new HubDay(
                stepsWinner == null ? null : stepsWinner.steps(),
                stepsWinner == null ? null : stepsWinner.stepsByHour(),
                largest(days, HubDay::totalKcal),
                activeWinner == null ? null : activeWinner.activeKcal(),
                activeWinner == null ? ActiveKcalMethod.UNKNOWN : activeWinner.activeMethod(),
                largest(days, HubDay::distanceM),
                largest(days, HubDay::floors),
                days.stream().map(HubDay::asOf).max(Comparator.naturalOrder()).orElseThrow(),
                origins.isEmpty() ? null : String.join(",", origins));
    }

    /** The hub with the larger figure; the first on a tie. Null when none has the figure. */
    private static <T extends Number & Comparable<T>> @Nullable HubDay winner(
            List<HubDay> days, Function<HubDay, @Nullable T> figure) {
        HubDay best = null;
        for (HubDay day : days) {
            T value = figure.apply(day);
            if (value != null && (best == null || value.compareTo(Objects.requireNonNull(figure.apply(best))) > 0)) {
                best = day;
            }
        }
        return best;
    }

    private static @Nullable Double largest(List<HubDay> days, Function<HubDay, @Nullable Double> figure) {
        HubDay best = winner(days, figure);
        return best == null ? null : figure.apply(best);
    }

    /** As the day's one device entry. */
    DeviceDay asEntry(LocalDate date) {
        return new DeviceDay(
                date,
                steps,
                steps == null ? null : stepsByHour,
                totalKcal,
                activeKcal,
                activeMethod,
                distanceM,
                floors,
                asOf,
                new DeviceProvenance(origins, null));
    }

    /** Whether the hub had nothing for the day. */
    boolean isEmpty() {
        return steps == null && totalKcal == null && activeKcal == null && distanceM == null && floors == null;
    }

    static List<HubDay> present(List<@Nullable HubDay> days) {
        List<HubDay> present = new ArrayList<>();
        for (HubDay day : days) {
            if (day != null && !day.isEmpty()) {
                present.add(day);
            }
        }
        return present;
    }
}
