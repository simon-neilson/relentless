package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.money.MoneyPeriods.Period;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** The money month runs from the day the person chooses (FR-MON-10). */
class MoneyPeriodsTest {

    @Test
    void aMonthFromTheFirst() {
        Period p = MoneyPeriods.monthOf(LocalDate.of(2026, 2, 14), 1);
        assertThat(p.from()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(p.to()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(p.days()).isEqualTo(28);
    }

    @Test
    void aMonthFromPayday() {
        assertThat(MoneyPeriods.monthOf(LocalDate.of(2026, 12, 3), 15))
                .isEqualTo(new Period(LocalDate.of(2026, 11, 15), LocalDate.of(2026, 12, 14)));
        assertThat(MoneyPeriods.monthOf(LocalDate.of(2026, 12, 15), 15))
                .isEqualTo(new Period(LocalDate.of(2026, 12, 15), LocalDate.of(2027, 1, 14)));
        assertThat(MoneyPeriods.monthOf(LocalDate.of(2027, 1, 5), 28))
                .isEqualTo(new Period(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 27)));
    }

    @Test
    void aStartDayMustFitEveryMonth() {
        assertThatThrownBy(() -> MoneyPeriods.monthOf(LocalDate.of(2026, 1, 1), 31))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
