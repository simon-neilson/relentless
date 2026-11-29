package app.relentless.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** Days and closing (SPEC §5.1), including timezone and daylight-saving edges. */
class DayRulesTest {

    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");
    private static final LocalDate DAY = LocalDate.of(2026, 6, 15);

    @Test
    void entriesBeforeTheCutoffBelongToThePreviousDay() {
        assertThat(DayRules.dayOf(LocalDateTime.of(2026, 6, 16, 2, 59), 3)).isEqualTo(DAY);
        assertThat(DayRules.dayOf(LocalDateTime.of(2026, 6, 16, 3, 0), 3)).isEqualTo(DAY.plusDays(1));
        assertThat(DayRules.dayOf(LocalDateTime.of(2026, 6, 16, 0, 30), 0)).isEqualTo(DAY.plusDays(1));
    }

    @Test
    void theDayIsTheUsersLocalDate() {
        // 15:30 UTC on 15 June is 01:30 on 16 June in Sydney: before the cut-off, so the 15th.
        Instant at = Instant.parse("2026-06-15T15:30:00Z");
        assertThat(DayRules.dayOf(at, SYDNEY, 3)).isEqualTo(DAY);
        // The same instant in London is 16:30 on the 15th.
        assertThat(DayRules.dayOf(at, ZoneId.of("Europe/London"), 3)).isEqualTo(DAY);
        // 17:30 UTC is 03:30 in Sydney on the 16th.
        assertThat(DayRules.dayOf(Instant.parse("2026-06-15T17:30:00Z"), SYDNEY, 3))
                .isEqualTo(DAY.plusDays(1));
    }

    @Test
    void anOpenDayClosesAfterTheCutoffNextDay() {
        Instant before = Instant.parse("2026-06-15T16:59:00Z"); // 02:59 on the 16th, AEST
        Instant after = Instant.parse("2026-06-15T17:00:00Z"); // 03:00

        assertThat(DayRules.effectiveStatus(DAY, null, true, before, SYDNEY, 3)).isEqualTo(DayStatus.OPEN);
        assertThat(DayRules.effectiveStatus(DAY, DayStatus.OPEN, true, after, SYDNEY, 3))
                .isEqualTo(DayStatus.CLOSED);
        assertThat(DayRules.effectiveStatus(DAY, null, false, after, SYDNEY, 3)).isEqualTo(DayStatus.UNLOGGED);
    }

    @Test
    void closedAndReconstructedDaysStayAsTheyAre() {
        Instant early = Instant.parse("2026-06-15T01:00:00Z");
        assertThat(DayRules.effectiveStatus(DAY, DayStatus.CLOSED, false, early, SYDNEY, 3))
                .isEqualTo(DayStatus.CLOSED);
        assertThat(DayRules.effectiveStatus(DAY, DayStatus.RECONSTRUCTED, true, early, SYDNEY, 3))
                .isEqualTo(DayStatus.RECONSTRUCTED);
    }

    @Test
    void autoCloseMovesPastADaylightSavingGap() {
        // Sydney skips 02:00–03:00 on 4 October 2026. A cut-off of 2 closes 3 October at 03:00 AEDT.
        Instant closes = DayRules.autoCloseAt(LocalDate.of(2026, 10, 3), SYDNEY, 2);
        assertThat(closes).isEqualTo(Instant.parse("2026-10-03T16:00:00Z"));
    }

    @Test
    void todayBeforeTheCutoffIsStillYesterday() {
        assertThat(DayRules.today(Instant.parse("2026-06-15T16:00:00Z"), SYDNEY, 3))
                .isEqualTo(DAY);
    }
}
