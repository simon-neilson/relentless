package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BurnFingerprintTest {

    private static final UUID BENCH = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ROW = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static final String SETS =
            BurnFingerprint.signature(List.of(new BurnFingerprint.Done(ROW, 3), new BurnFingerprint.Done(BENCH, 4)));

    private static BurnFingerprint of(String context, String bodyweight, String volume) {
        return new BurnFingerprint(
                SETS,
                BurnFingerprint.hash(context),
                bodyweight == null ? null : new BigDecimal(bodyweight),
                new BigDecimal(volume));
    }

    @Test
    void theSignatureIsTheExercisesDoneWhateverTheirOrderOrNumberOfSets() {
        assertThat(BurnFingerprint.signature(List.of(
                        new BurnFingerprint.Done(BENCH, 4),
                        new BurnFingerprint.Done(ROW, 3),
                        new BurnFingerprint.Done(UUID.randomUUID(), 0))))
                .isEqualTo(SETS);
        // More or fewer sets of the same exercises is a similar session: the volume scales it.
        assertThat(BurnFingerprint.signature(
                        List.of(new BurnFingerprint.Done(BENCH, 3), new BurnFingerprint.Done(ROW, 5))))
                .isEqualTo(SETS);
        assertThat(BurnFingerprint.signature(List.of(new BurnFingerprint.Done(BENCH, 4))))
                .isNotEqualTo(SETS);
    }

    @Test
    void aMatchNeedsTheSameContextABodyweightWithin2KgAndAVolumeWithinRange() {
        BurnFingerprint earlier = of("ctx", "100.0", "5000");

        assertThat(of("ctx", "101.5", "5500").matches(earlier)).isTrue();
        assertThat(of("ctx", "100.0", "3350").matches(earlier)).isTrue();
        assertThat(of("ctx", "100.0", "7500").matches(earlier)).isTrue();
        assertThat(of("other ctx", "100.0", "5000").matches(earlier)).isFalse();
        assertThat(of("ctx", "102.5", "5000").matches(earlier)).isFalse();
        assertThat(of("ctx", null, "5000").matches(earlier)).isFalse();
        assertThat(of("ctx", "100.0", "3349").matches(earlier)).isFalse();
        assertThat(of("ctx", "100.0", "7501").matches(earlier)).isFalse();
        assertThat(of("ctx", "100.0", "0").matches(of("ctx", "100.0", "0"))).isFalse();
        assertThat(of("ctx", null, "5000").matches(of("ctx", null, "5100"))).isTrue();
    }

    @Test
    void theBurnScalesWithVolume() {
        assertThat(of("ctx", "100.0", "5500").scale(420, of("ctx", "100.0", "5000")))
                .isEqualTo(462);
        assertThat(of("ctx", "100.0", "4500").scale(420, of("ctx", "100.0", "5000")))
                .isEqualTo(378);
    }

    @Test
    void theSameSessionIsOneMadeFromExactlyTheSameThings() {
        BurnFingerprint made = of("ctx", "90.0", "5000");

        // The same figures at another scale are the same; any change in what it was made from isn't.
        assertThat(made.sameAs(of("ctx", "90", "5000.00"))).isTrue();
        assertThat(made.sameAs(of("ctx", "90.0", "5001"))).isFalse();
        assertThat(made.sameAs(of("ctx", "91.0", "5000"))).isFalse();
        assertThat(made.sameAs(of("other", "90.0", "5000"))).isFalse();
        assertThat(made.sameAs(of("ctx", null, "5000"))).isFalse();
        assertThat(of("ctx", null, "5000").sameAs(of("ctx", null, "5000"))).isTrue();
        assertThat(made.sameAs(null)).isFalse();
    }
}
