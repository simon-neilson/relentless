package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.bodyphoto.BodyPhotoAnalyst.BodyFat;
import app.relentless.bodyphoto.BodyPhotoAnalyst.Reading;
import app.relentless.bodyphoto.BodyPhotoAnalyst.Region;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoBodyFat;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The sums and limits around Claude's fat and muscle reading (FR-PHOTO-12). */
class BodyPhotoAnalysisTest {

    @Test
    void theCapFollowsTheWeakerPhoto() {
        assertThat(BodyPhotoAnalysisService.cap(null, figures(1.0, false))).isEqualTo(0.9);
        assertThat(BodyPhotoAnalysisService.cap(figures(0.6, false), figures(1.0, false)))
                .isEqualTo(0.6);
        assertThat(BodyPhotoAnalysisService.cap(figures(1.0, false), figures(0.7, true)))
                .isCloseTo(0.55, org.assertj.core.data.Offset.offset(1e-9));
        // Never below the floor: a poor photo still says something.
        assertThat(BodyPhotoAnalysisService.cap(null, figures(0.1, true))).isEqualTo(0.2);
        // Figures from before pose confidence was kept count as square on.
        assertThat(BodyPhotoAnalysisService.cap(null, figures(null, null))).isEqualTo(0.9);
        assertThat(BodyPhotoAnalysisService.photoLimits(figures(0.6, false), figures(1.0, true)))
                .containsExactly("POSE", "PARTLY_IN_FRAME");
    }

    @Test
    void fatAndLeanAddUpToTheWeightChange() {
        var c = BodyPhotoAnalysisService.composition(
                new BodyPhotoBodyFat(21, 25, 0.6), new BodyPhotoBodyFat(18, 22, 0.6), 84.0, 82.6);
        assertThat(c.fatChangeKg()).isEqualTo(-2.8);
        assertThat(c.leanChangeKg()).isEqualTo(1.4);
        assertThat(c.weightChangeKg()).isEqualTo(-1.4);
        assertThat(c.plusMinusKg()).isEqualTo(1.7);
        // No weight near one of the photos: no kilograms.
        assertThat(BodyPhotoAnalysisService.composition(
                        new BodyPhotoBodyFat(21, 25, 0.6), new BodyPhotoBodyFat(18, 22, 0.6), null, 82.6))
                .isNull();
    }

    @Test
    void weightsInPoundsAreTurnedIntoKilograms() {
        assertThat(BodyPhotoAnalysisService.toKg(new BigDecimal("180"), "lb"))
                .isCloseTo(81.65, org.assertj.core.data.Offset.offset(0.01));
        assertThat(BodyPhotoAnalysisService.toKg(new BigDecimal("80"), null)).isEqualTo(80.0);
        assertThat(BodyPhotoAnalysisService.toKg(new BigDecimal("80"), "furlongs"))
                .isNull();
    }

    @Test
    void aReadingIsCleanedToTheWordsAndRangesTheAppKnows() {
        Reading raw = new Reading(
                List.of(
                        new Region("Waist", true, "less", "SAME", "clear", 1.4, "  Narrower.  "),
                        new Region("waist", true, "MORE", "MORE", "SHARP", 1, "A second waist is dropped."),
                        new Region("back", false, "LESS", "MORE", "SHARP", 0.9, "Can't see it."),
                        new Region("tail", true, "LESS", "MORE", "SHARP", 0.9, "Not a region.")),
                new BodyFat(25, 21, 2),
                new BodyFat(19.6, 20, 0.5),
                "SHREDDED",
                -1,
                "Summary.",
                java.util.Arrays.asList("lighting", "MADE_UP", null));

        Reading clean = BodyPhotoAnalyst.clean(raw, false);

        assertThat(clean.regions()).extracting(Region::region).containsExactlyElementsOf(BodyPhotoAnalyst.REGIONS);
        Region waist = clean.regions().get(4);
        assertThat(waist.fat()).isEqualTo("LESS");
        assertThat(waist.definition()).isEqualTo("CLEAR");
        assertThat(waist.confidence()).isEqualTo(1.0);
        assertThat(waist.note()).isEqualTo("Narrower.");
        Region back = clean.regions().get(3);
        assertThat(back.visible()).isFalse();
        assertThat(back.muscle()).isEqualTo("UNKNOWN");
        // Missing regions are filled in as not visible.
        assertThat(clean.regions().get(0).visible()).isFalse();
        // Ranges the right way round, at least 2 points wide.
        assertThat(clean.earlierBodyFat().low()).isEqualTo(21.0);
        assertThat(clean.earlierBodyFat().confidence()).isEqualTo(1.0);
        assertThat(clean.laterBodyFat().high() - clean.laterBodyFat().low()).isGreaterThanOrEqualTo(2);
        assertThat(clean.verdict()).isEqualTo("NO_CLEAR_CHANGE");
        assertThat(clean.verdictConfidence()).isZero();
        assertThat(clean.limits()).containsExactly("LIGHTING");

        // One photo on its own: no change to report.
        Reading single = BodyPhotoAnalyst.clean(raw, true);
        assertThat(single.regions().get(4).fat()).isEqualTo("UNKNOWN");
        assertThat(single.earlierBodyFat()).isEqualTo(single.laterBodyFat());
    }

    private static BodyFigures figures(Double poseConfidence, Boolean heightEstimated) {
        return new BodyFigures(
                BodyFigures.VERSION,
                BodyPose.FRONT,
                1000,
                Map.of(),
                new BodyFigures.Frame(100, 100, 720, 960, 1, 0, 0, 0, 1, 0),
                0.99,
                null,
                poseConfidence,
                null,
                heightEstimated);
    }
}
