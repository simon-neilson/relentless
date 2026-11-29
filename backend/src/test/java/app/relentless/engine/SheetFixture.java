package app.relentless.engine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The daily fixture shaped like the old sheet (see {@code engine/make_sheet_fixture.py}): intake,
 * active kcal, weigh-ins and waist, 13 Dec 2025 to 8 Aug 2026.
 */
record SheetFixture(List<DayInput> days, List<Reading> weighIns, List<Reading> waist) {

    static final LocalDate FIRST = LocalDate.of(2025, 12, 13);
    static final LocalDate LAST = LocalDate.of(2026, 8, 8);
    static final LocalDate THIN_FROM = LocalDate.of(2026, 6, 1);

    static SheetFixture load() {
        List<DayInput> days = new ArrayList<>();
        List<Reading> weighIns = new ArrayList<>();
        List<Reading> waist = new ArrayList<>();
        try (InputStream in = SheetFixture.class.getResourceAsStream("/engine/sheet-sparse-logging.csv");
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            reader.readLine();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] cells = line.split(",", -1);
                LocalDate date = LocalDate.parse(cells[0]);
                DayStatus status = DayStatus.valueOf(cells[1]);
                Double intake = cells[2].isEmpty() ? null : Double.valueOf(cells[2]);
                ProvenanceMix mix =
                        intake == null ? ProvenanceMix.NONE : ProvenanceMix.of(Provenance.valueOf(cells[3]), intake);
                days.add(new DayInput(date, status, intake, mix, Double.valueOf(cells[4]), null));
                if (!cells[5].isEmpty()) {
                    weighIns.add(new Reading(date, null, Double.parseDouble(cells[5]), 0, Provenance.PRECISE));
                }
                if (!cells[6].isEmpty()) {
                    waist.add(new Reading(date, null, Double.parseDouble(cells[6]), 0, Provenance.PRECISE));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new SheetFixture(days, weighIns, waist);
    }

    EngineInputs inputs() {
        return new EngineInputs(days, weighIns, BodyProfile.UNKNOWN);
    }
}
