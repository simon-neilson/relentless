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

    /**
     * A day with only a device's data: no food logged, and closed on its own at the cut-off, as every
     * day is for someone who doesn't log food.
     */
    static DayInput deviceOnly(int n, double active) {
        return new DayInput(day(n), DayStatus.CLOSED, null, ProvenanceMix.NONE, active, null);
    }

    /** A day the person closed by hand with no food logged: a day they ate nothing. */
    static DayInput fasting(int n, double active) {
        return DayInput.fasting(day(n), active);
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
