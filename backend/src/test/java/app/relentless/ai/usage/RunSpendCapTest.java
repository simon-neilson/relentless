package app.relentless.ai.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** A test or development run stops calling Claude once it has spent its cap (TEST-STRATEGY §4.4). */
class RunSpendCapTest {

    @Test
    void stopsOnceTheRunHasSpentItsCap() {
        RunSpendCap cap = new RunSpendCap("1.00", new MockEnvironment());

        cap.add(new BigDecimal("0.60"));
        assertThatCode(cap::check).doesNotThrowAnyException();
        cap.add(new BigDecimal("0.45"));

        assertThat(cap.reached()).isTrue();
        assertThat(cap.spent()).isEqualByComparingTo("1.05");
        assertThatThrownBy(cap::check)
                .isInstanceOf(RunSpendCap.Reached.class)
                .hasMessageContaining("A$1.0500")
                .hasMessageContaining("cap of A$1.00");
    }

    @Test
    void withoutACapNothingStops() {
        RunSpendCap cap = new RunSpendCap("", new MockEnvironment());

        cap.add(new BigDecimal("500"));

        assertThat(cap.reached()).isFalse();
        assertThatCode(cap::check).doesNotThrowAnyException();
    }

    @Test
    void prodRefusesACap() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> new RunSpendCap("1.00", prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod has no run cap");
        assertThatCode(() -> new RunSpendCap("", prod)).doesNotThrowAnyException();
    }
}
