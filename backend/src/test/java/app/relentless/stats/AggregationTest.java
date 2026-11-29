package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import app.relentless.engine.ProvenanceMix;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class AggregationTest {

    private static final LocalDate D0 = LocalDate.of(2026, 3, 2);
    private static final ResolvedWindow FORTNIGHT = new ResolvedWindow("last:14", D0, D0.plusDays(13));

    private static DailyValue v(int day, double value) {
        return new DailyValue(D0.plusDays(day), value, ProvenanceMix.NONE, false, false);
    }

    private final List<DailyValue> values = List.of(v(0, 4), v(3, 1), v(7, 3), v(13, 8));

    @Test
    void eachAggregation() {
        assertThat(Aggregation.SUM.apply(values, FORTNIGHT)).isEqualTo(16);
        assertThat(Aggregation.MEAN.apply(values, FORTNIGHT)).isEqualTo(4);
        assertThat(Aggregation.MEDIAN.apply(values, FORTNIGHT)).isEqualTo(3.5);
        assertThat(Aggregation.MIN.apply(values, FORTNIGHT)).isEqualTo(1);
        assertThat(Aggregation.MAX.apply(values, FORTNIGHT)).isEqualTo(8);
        assertThat(Aggregation.COUNT.apply(values, FORTNIGHT)).isEqualTo(4);
        assertThat(Aggregation.FIRST.apply(values, FORTNIGHT)).isEqualTo(4);
        assertThat(Aggregation.LAST.apply(values, FORTNIGHT)).isEqualTo(8);
        assertThat(Aggregation.DELTA.apply(values, FORTNIGHT)).isEqualTo(4);
        assertThat(Aggregation.PER_WEEK.apply(values, FORTNIGHT)).isEqualTo(8); // 16 over 2 weeks
    }

    @Test
    void slopeIsTheLeastSquaresChangePerWeek() {
        List<DailyValue> line = List.of(v(0, 100), v(7, 99), v(14, 98));
        assertThat(Aggregation.SLOPE.apply(line, FORTNIGHT)).isCloseTo(-1, within(1e-9));
        assertThat(Aggregation.SLOPE.apply(List.of(v(0, 1)), FORTNIGHT)).isNull();
    }

    @Test
    void noDataIsNullNeverZero() {
        for (Aggregation aggregation : Aggregation.values()) {
            assertThat(aggregation.apply(List.of(), FORTNIGHT))
                    .as(aggregation.key())
                    .isNull();
        }
    }

    @Test
    void keysParse() {
        assertThat(Aggregation.parse("perWeek")).isEqualTo(Aggregation.PER_WEEK);
        assertThatThrownBy(() -> Aggregation.parse("average")).hasMessageContaining("perWeek");
    }
}
