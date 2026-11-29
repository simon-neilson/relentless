package app.relentless.engine;

import java.time.LocalDate;

/** Short ways to make engine inputs in tests. */
final class Days {

    static final LocalDate D0 = LocalDate.of(2026, 3, 1);

    private Days() {}

    static LocalDate day(int n) {
        return D0.plusDays(n);
    }

    static DayInput closed(int n, double intake, double active) {
        return closed(n, intake, active, Provenance.PRECISE);
    }

    static DayInput closed(int n, double intake, double active, Provenance provenance) {
        return new DayInput(day(n), DayStatus.CLOSED, intake, ProvenanceMix.of(provenance, intake), active, null);
    }

    static DayInput reconstructed(int n, double intake, double active) {
        return new DayInput(
                day(n),
                DayStatus.RECONSTRUCTED,
                intake,
                ProvenanceMix.of(Provenance.RECONSTRUCTED, intake),
                active,
                null);
    }

    static DayInput open(int n, double intake, double active) {
        return new DayInput(day(n), DayStatus.OPEN, intake, ProvenanceMix.of(Provenance.PRECISE, intake), active, null);
    }

    static Reading weighIn(int n, double kg) {
        return new Reading(day(n), null, kg, 0, Provenance.PRECISE);
    }
}
