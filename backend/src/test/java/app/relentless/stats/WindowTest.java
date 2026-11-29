package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WindowTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 8, 8); // a Saturday

    private ResolvedWindow resolve(String spec) {
        return Window.parse(spec).resolve(TODAY, DayOfWeek.MONDAY, Optional.of(LocalDate.of(2025, 12, 13)));
    }

    @Test
    void everyKindResolves() {
        assertThat(resolve("last:7")).isEqualTo(new ResolvedWindow("last:7", LocalDate.of(2026, 8, 2), TODAY));
        assertThat(resolve("last:21@2026-06-30").from()).isEqualTo(LocalDate.of(2026, 6, 10));
        assertThat(resolve("range:2026-01-01..2026-01-31").days()).isEqualTo(31);
        assertThat(resolve("week"))
                .isEqualTo(new ResolvedWindow("week", LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 9)));
        assertThat(resolve("month:2026-02").to()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(resolve("since:2026-08-01").days()).isEqualTo(8);
        assertThat(resolve("all").from()).isEqualTo(LocalDate.of(2025, 12, 13));
    }

    @Test
    void allTimeWithNoDataIsJustToday() {
        assertThat(new Window.AllTime()
                        .resolve(TODAY, DayOfWeek.MONDAY, Optional.empty())
                        .days())
                .isEqualTo(1);
    }

    @Test
    void theWeekStartsOnTheUsersDay() {
        ResolvedWindow sunday = Window.parse("week").resolve(TODAY, DayOfWeek.SUNDAY, Optional.empty());
        assertThat(sunday.from()).isEqualTo(LocalDate.of(2026, 8, 2));
    }

    @Test
    void nonsenseIsRefusedWithAReason() {
        assertThatThrownBy(() -> Window.parse("fortnight")).isInstanceOf(InvalidWindowException.class);
        assertThatThrownBy(() -> Window.parse("last:0")).hasMessageContaining("between 1 and");
        assertThatThrownBy(() -> Window.parse("range:2026-02-01..2026-01-01")).hasMessageContaining("forwards");
        assertThatThrownBy(() -> Window.parse("since:yesterday")).hasMessageContaining("Can't read");
        assertThatThrownBy(() -> Window.parse(" ")).hasMessageContaining("required");
    }
}
