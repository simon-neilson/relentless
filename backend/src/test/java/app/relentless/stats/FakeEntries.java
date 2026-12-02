package app.relentless.stats;

import app.relentless.engine.DayStatus;
import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.sessions.SessionCatalog;
import app.relentless.stats.source.DailyEntries;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.MeasurementReading;
import app.relentless.stats.source.Movement;
import app.relentless.stats.source.NutritionTotals;
import app.relentless.stats.source.Sessions;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An in-memory stand-in for the entries model (M4), for testing the stats API end to end. Each user's
 * data is kept apart.
 */
public class FakeEntries implements DailyEntries {

    private static final Movement SESSION = new Movement(
            null,
            null,
            null,
            null,
            new Sessions(0, Map.of(SessionCatalog.starter().existing(), Sessions.Tally.NONE.plus(null, null))));

    private final Map<UUID, List<DayRecord>> days = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, List<MeasurementReading>>> readings = new ConcurrentHashMap<>();

    public void put(UUID userId, List<DayRecord> records, Map<String, List<MeasurementReading>> measurements) {
        days.put(userId, List.copyOf(records));
        readings.put(userId, Map.copyOf(measurements));
    }

    /** Loads the sheet-shaped regression fixture (engine/sheet-sparse-logging.csv) for a user. */
    public void loadSheetFixture(UUID userId) {
        List<DayRecord> records = new ArrayList<>();
        List<MeasurementReading> weight = new ArrayList<>();
        List<MeasurementReading> waist = new ArrayList<>();
        try (InputStream in = FakeEntries.class.getResourceAsStream("/engine/sheet-sparse-logging.csv");
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            reader.readLine();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] c = line.split(",", -1);
                LocalDate date = LocalDate.parse(c[0]);
                Double kcal = c[2].isEmpty() ? null : Double.valueOf(c[2]);
                double active = Double.parseDouble(c[4]);
                // Protein at a fifth of the energy, so macros have something to show.
                NutritionTotals nutrition = kcal == null
                        ? null
                        : new NutritionTotals(kcal, kcal * 0.2 / 4, kcal * 0.45 / 4, kcal * 0.35 / 9, 40.0, 25.0, 0.0);
                records.add(new DayRecord(
                        date,
                        DayStatus.valueOf(c[1]),
                        kcal == null ? 0 : 3,
                        nutrition,
                        kcal == null ? ProvenanceMix.NONE : ProvenanceMix.of(Provenance.valueOf(c[3]), kcal),
                        null,
                        active,
                        ProvenanceMix.of(Provenance.PRECISE, active),
                        // The sheet's active kcal already hold its walking, so no steps: they'd only
                        // matter where they came to more than the device's figure.
                        null,
                        0,
                        false,
                        null,
                        // A session on Monday to Wednesday, of the type everything so far is.
                        date.getDayOfWeek().getValue() <= 3 ? SESSION : Movement.NONE));
                if (!c[5].isEmpty()) {
                    weight.add(reading(date, Double.parseDouble(c[5])));
                }
                if (!c[6].isEmpty()) {
                    waist.add(reading(date, Double.parseDouble(c[6])));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        put(userId, records, Map.of("weight", weight, "waist", waist));
    }

    private static MeasurementReading reading(LocalDate date, double value) {
        return new MeasurementReading(date, null, value, null, 0, Provenance.PRECISE, "chat", false);
    }

    @Override
    public List<DayRecord> days(UUID userId, LocalDate from, LocalDate to) {
        return days.getOrDefault(userId, List.of()).stream()
                .filter(r -> !r.date().isBefore(from) && !r.date().isAfter(to))
                .toList();
    }

    @Override
    public List<MeasurementReading> measurements(UUID userId, String typeKey, LocalDate from, LocalDate to) {
        return readings.getOrDefault(userId, Map.of()).getOrDefault(typeKey, List.of()).stream()
                .filter(r -> !r.date().isBefore(from) && !r.date().isAfter(to))
                .toList();
    }

    @Override
    public Optional<LocalDate> earliestDate(UUID userId) {
        return days.getOrDefault(userId, List.of()).stream()
                .map(DayRecord::date)
                .min(LocalDate::compareTo);
    }

    @Override
    public Optional<String> measurementUnit(UUID userId, String typeKey) {
        return Optional.ofNullable(Map.of("weight", "kg", "waist", "cm").get(typeKey));
    }
}
