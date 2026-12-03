package app.relentless.stats;

import app.relentless.engine.BodyProfile;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayStatus;
import app.relentless.engine.EnergyModel;
import app.relentless.engine.EngineInputs;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.engine.Reading;
import app.relentless.settings.SettingDefinition;
import app.relentless.settings.SettingsCatalog;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.source.MeasurementReading;
import app.relentless.stats.working.CalculationCards;
import app.relentless.user.Sex;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Made-up people for the resting burn working, built without a database: their days and weigh-ins,
 * run through the real model, and explained as the API would. Every figure is invented.
 */
final class RestingBurnCases {

    static final LocalDate TODAY = LocalDate.of(2026, 6, 30);
    private static final ZoneId ZONE = ZoneOffset.UTC;

    /** Mid-afternoon on {@link #TODAY}, so today is an open day partly gone. */
    private static final Instant NOW = TODAY.atTime(15, 0).toInstant(ZoneOffset.UTC);

    /** The settings as the app describes and names them, so a sheet lists them as the API sends them. */
    private static final SettingsCatalog CATALOG = new SettingsCatalog();

    private static final Map<String, String> DESCRIPTIONS =
            CATALOG.all().stream().collect(Collectors.toMap(SettingDefinition::key, SettingDefinition::description));
    private static final CalculationCards CARDS = new CalculationCards(CATALOG);

    private final Map<String, Object> settings = new HashMap<>();
    private final NavigableMap<LocalDate, DayInput> days = new TreeMap<>();
    private final List<MeasurementReading> weighIns = new ArrayList<>();
    private BodyProfile profile = BodyProfile.UNKNOWN;

    private RestingBurnCases() {}

    static RestingBurnCases someone() {
        return new RestingBurnCases();
    }

    /** A profile the starting figure can be worked out from. */
    RestingBurnCases withProfile() {
        profile = new BodyProfile(LocalDate.of(1986, 6, 30), Sex.MALE, 180.0);
        return this;
    }

    RestingBurnCases set(String key, Object value) {
        settings.put(key, value);
        return this;
    }

    /** Days logged at the time, from {@code first} to {@code last} days ago (first ≥ last). */
    RestingBurnCases logged(int first, int last, double intake, double active) {
        for (int ago = first; ago >= last; ago--) {
            day(ago, DayStatus.CLOSED, intake, Provenance.PRECISE, active);
        }
        return this;
    }

    /** Days filled in later from recall, which the server worked out from the figure itself. */
    RestingBurnCases filledLater(int first, int last, double intake, double active) {
        for (int ago = first; ago >= last; ago--) {
            day(ago, DayStatus.RECONSTRUCTED, intake, Provenance.RECONSTRUCTED, active);
        }
        return this;
    }

    /** Today, still open, with some food logged so far. */
    RestingBurnCases openToday(double intakeSoFar, double activeSoFar) {
        day(0, DayStatus.OPEN, intakeSoFar, Provenance.PRECISE, activeSoFar);
        return this;
    }

    RestingBurnCases weighIn(int daysAgo, double kg) {
        weighIns.add(
                new MeasurementReading(TODAY.minusDays(daysAgo), null, kg, null, 0, Provenance.PRECISE, "chat", false));
        return this;
    }

    /** A weigh-in on each day from {@code first} to {@code last} days ago, changing evenly. */
    RestingBurnCases weighIns(int first, int last, double from, double to) {
        for (int ago = first; ago >= last; ago--) {
            double share = first == last ? 0 : (first - ago) / (double) (first - last);
            // A little day-to-day wobble, the same every run, so the line isn't suspiciously exact.
            double wobble = ((ago * 7) % 5 - 2) * 0.1;
            weighIn(ago, Math.round((from + (to - from) * share + wobble) * 10) / 10.0);
        }
        return this;
    }

    private void day(int ago, DayStatus status, double intake, Provenance provenance, double active) {
        LocalDate date = TODAY.minusDays(ago);
        days.put(date, new DayInput(date, status, intake, ProvenanceMix.of(provenance, intake), active, null));
    }

    Snapshot snapshot() {
        EngineParams params = StepsKcalTest.params().with(settings);
        Optional<LocalDate> earliest = earliest();
        Map<String, List<MeasurementReading>> cache = Snapshot.cache();
        cache.put(SnapshotLoader.WEIGHT, List.copyOf(weighIns));
        return new Snapshot(
                UUID.randomUUID(),
                NOW,
                TODAY,
                ZONE,
                DayOfWeek.MONDAY,
                earliest,
                params,
                profile,
                new TreeMap<>(),
                days,
                EnergyModel.standard()
                        .run(
                                new EngineInputs(
                                        new ArrayList<>(days.values()), Snapshot.toReadings(weighIns), profile),
                                params,
                                TODAY),
                null,
                cache,
                null);
    }

    private Optional<LocalDate> earliest() {
        LocalDate first = days.isEmpty() ? null : days.firstKey();
        for (MeasurementReading reading : weighIns) {
            first = first == null || reading.date().isBefore(first) ? reading.date() : first;
        }
        return Optional.ofNullable(first);
    }

    /** The working for today. */
    Explanation explain() {
        return explain(0);
    }

    /** The working for a day some days ago, with its settings named and described as the API sends them. */
    Explanation explain(int daysAgo) {
        return Explainer.named(
                new RestingBurnExplainer(null, EnergyModel.standard(), Clock.fixed(NOW, ZONE))
                        .explain(UUID.randomUUID(), snapshot(), TODAY.minusDays(daysAgo), DESCRIPTIONS, false),
                CARDS);
    }

    /** The few words under the figure on Today and Trends for a day some days ago; null with none. */
    String note(int daysAgo) {
        var day = snapshot().timeline().on(TODAY.minusDays(daysAgo));
        return day == null ? null : RestingBurnExplainer.note(day.bmr());
    }

    static List<Reading> none() {
        return List.of();
    }
}
