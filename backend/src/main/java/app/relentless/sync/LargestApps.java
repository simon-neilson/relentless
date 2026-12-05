package app.relentless.sync;

import app.relentless.sync.SyncApi.AppDayTotals;
import app.relentless.sync.SyncApi.DeviceDayTotals;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * A day's totals from more than one app, a watch and the phone, say (FR-DEV-06, D74): they're never
 * added up, and the hub's own app priority isn't used. For each type, the app with the largest total
 * counts, whatever the app, and the steps by hour are that app's. A total the hub works out across
 * apps itself, which Apple Health has, is one more app among them. Pure, so the rule is tested on its
 * own; settled here so every platform gets the same answer.
 */
final class LargestApps {

    private LargestApps() {}

    /** The day's totals, each type from the app with the largest; as sent, from a phone that chose. */
    static DeviceDayTotals choose(DeviceDayTotals day) {
        if (day.apps() == null) {
            return day;
        }
        List<AppDayTotals> apps = day.apps().stream()
                .filter(app -> !OwnRecords.isOwn(app.dataOrigin()))
                .sorted(Comparator.comparing(app -> Objects.requireNonNullElse(app.dataOrigin(), "")))
                .toList();
        if (apps.isEmpty()) {
            // Only what Relentless wrote: never read back (FR-DEV-13).
            List<String> own = day.apps().stream()
                    .map(AppDayTotals::dataOrigin)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            return new DeviceDayTotals(
                    day.date(), day.asOf(), null, null, null, null, null, null, own.isEmpty() ? null : own, null);
        }
        TreeSet<String> origins = new TreeSet<>();
        AppDayTotals steps =
                largest(apps, app -> app.steps() == null ? null : app.steps().doubleValue(), origins);
        AppDayTotals total = largest(apps, AppDayTotals::totalKcal, origins);
        AppDayTotals active = largest(apps, AppDayTotals::activeKcal, origins);
        AppDayTotals distance = largest(apps, AppDayTotals::distanceM, origins);
        AppDayTotals floors = largest(apps, AppDayTotals::floors, origins);
        return new DeviceDayTotals(
                day.date(),
                day.asOf(),
                steps == null ? null : steps.steps(),
                steps == null ? null : steps.stepsByHour(),
                total == null ? null : total.totalKcal(),
                active == null ? null : active.activeKcal(),
                distance == null ? null : distance.distanceM(),
                floors == null ? null : floors.floors(),
                origins.isEmpty() ? null : new ArrayList<>(origins),
                null);
    }

    /** The app with the largest figure of a type, the first by name on a tie; null if none has one. */
    private static @Nullable AppDayTotals largest(
            List<AppDayTotals> apps, Function<AppDayTotals, @Nullable Double> figure, TreeSet<String> origins) {
        AppDayTotals best = null;
        double most = 0;
        for (AppDayTotals app : apps) {
            Double value = figure.apply(app);
            if (value != null && (best == null || value > most)) {
                best = app;
                most = value;
            }
        }
        if (best != null && best.dataOrigin() != null) {
            origins.add(best.dataOrigin());
        }
        return best;
    }
}
