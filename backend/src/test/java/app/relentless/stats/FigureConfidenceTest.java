package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.FigureConfidence.ConfidenceTier;
import org.junit.jupiter.api.Test;

/** Confidence tiers by how many readings stand behind a figure (FR-COACH-13). */
class FigureConfidenceTest {

    @Test
    void aFigureIsUsedFromTheThirdReadingAndFirmFromTheSeventh() {
        assertThat(FigureConfidence.of(0, "weigh-ins").tier()).isEqualTo(ConfidenceTier.NONE);
        assertThat(FigureConfidence.of(1, "weigh-ins").tier()).isEqualTo(ConfidenceTier.FEW);
        assertThat(FigureConfidence.of(2, "weigh-ins").tier()).isEqualTo(ConfidenceTier.FEW);
        assertThat(FigureConfidence.of(3, "weigh-ins").tier()).isEqualTo(ConfidenceTier.EARLY);
        assertThat(FigureConfidence.of(6, "weigh-ins").tier()).isEqualTo(ConfidenceTier.EARLY);
        assertThat(FigureConfidence.of(7, "weigh-ins").tier()).isEqualTo(ConfidenceTier.FIRM);
    }

    @Test
    void theNoteSaysWhatTheFigureRestsOn() {
        assertThat(FigureConfidence.of(4, "weigh-ins").note()).isEqualTo("Early read, based on 4 weigh-ins");
        assertThat(FigureConfidence.of(1, "logged days").note())
                .isEqualTo("Only 1 logged day: a reading, not yet a direction");
        assertThat(FigureConfidence.of(12, "days").note()).isEqualTo("Based on 12 days");
        assertThat(FigureConfidence.of(0, "weigh-ins").note()).isEqualTo("No weigh-ins yet");
    }

    @Test
    void eachKindOfFigureCountsItsOwnReadings() {
        assertThat(FigureConfidence.noun("weight.trend")).isEqualTo("weigh-ins");
        assertThat(FigureConfidence.noun("measurement.weight")).isEqualTo("weigh-ins");
        assertThat(FigureConfidence.noun("measurement.waist.trend")).isEqualTo("measurements");
        assertThat(FigureConfidence.noun("intake.protein")).isEqualTo("logged days");
        assertThat(FigureConfidence.noun("bmr.estimate")).isEqualTo("logged days");
        assertThat(FigureConfidence.noun("training.volume")).isEqualTo("days with a session");
        assertThat(FigureConfidence.noun("activity.steps")).isEqualTo("days");
    }
}
