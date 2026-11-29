package app.relentless.stats.source;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Stands in for the entries model until M4 provides a {@link DailyEntries}: there are no entries, so
 * every figure is null with coverage 0. The seeded measurement types' units are known, so charts can
 * label their axes.
 */
// INTEGRATION(M4): replaced by EntryTables, which reads M4's tables (PR #35).
public class NoEntries implements DailyEntries {

    private static final Map<String, String> SEEDED_UNITS = Map.of("weight", "kg", "waist", "cm");

    @Override
    public List<DayRecord> days(UUID userId, LocalDate from, LocalDate to) {
        return List.of();
    }

    @Override
    public List<MeasurementReading> measurements(UUID userId, String typeKey, LocalDate from, LocalDate to) {
        return List.of();
    }

    @Override
    public Optional<LocalDate> earliestDate(UUID userId) {
        return Optional.empty();
    }

    @Override
    public Optional<String> measurementUnit(UUID userId, String typeKey) {
        return Optional.ofNullable(SEEDED_UNITS.get(typeKey));
    }
}
