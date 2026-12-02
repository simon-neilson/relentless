package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Common warning signs always get a prompt to seek care (FR-COACH-08, FR-COACH-09). */
class RedFlagsTest {

    private final RedFlags flags = new RedFlags();

    @Test
    void chestPainIsUrgent() {
        assertThat(flags.scan("Had some chest pain on the treadmill this morning"))
                .singleElement()
                .satisfies(sign -> {
                    assertThat(sign.name()).isEqualTo("chest pain");
                    assertThat(sign.level()).isEqualTo(MedicalAlert.Level.URGENT);
                    assertThat(sign.careLine()).contains("000");
                });
    }

    @Test
    void matchingIgnoresCaseCurlyApostrophesAndLineBreaks() {
        assertThat(flags.scan("I CAN’T BREATHE properly"))
                .extracting(RedFlags.Sign::name)
                .contains("trouble breathing");
        assertThat(flags.scan("my heart\nwas racing"))
                .extracting(RedFlags.Sign::name)
                .contains("irregular heartbeat");
    }

    @Test
    void wordsMustMatchWhole() {
        assertThat(flags.scan("I faintedly remember the session")).isEmpty();
        assertThat(flags.scan("Bench felt great, chest pumped")).isEmpty();
    }

    @Test
    void aSignCanCarryItsOwnCareLine() {
        assertThat(flags.scan("feeling suicidal"))
                .singleElement()
                .satisfies(sign -> assertThat(sign.careLine()).contains("13 11 14"));
    }

    @Test
    void theMostUrgentComesFirst() {
        assertThat(flags.scan("blood in my urine and I fainted"))
                .extracting(RedFlags.Sign::level)
                .containsExactly(MedicalAlert.Level.URGENT, MedicalAlert.Level.SEE_DOCTOR);
    }

    @Test
    void nothingToFindInEmptyText() {
        assertThat(flags.scan(null)).isEmpty();
        assertThat(flags.scan("  ")).isEmpty();
    }

    @Test
    void aSuddenChangeInSightIsUrgentWithItsOwnLine() {
        assertThat(flags.scan("My vision suddenly went blurry in my left eye"))
                .singleElement()
                .satisfies(sign -> {
                    assertThat(sign.name()).isEqualTo("a sudden change in your sight");
                    assertThat(sign.level()).isEqualTo(MedicalAlert.Level.URGENT);
                    assertThat(sign.careLine()).contains("emergency department").contains("000");
                });
    }

    @Test
    void doubleVisionFlashesAndFloatersAreUrgent() {
        assertThat(flags.scan("Seeing double since lunch"))
                .extracting(RedFlags.Sign::name)
                .containsExactly("double vision");
        assertThat(flags.scan("Lots of floaters and flashes of light in my right eye"))
                .singleElement()
                .satisfies(sign -> {
                    assertThat(sign.name()).isEqualTo("flashes of light or new floaters");
                    assertThat(sign.level()).isEqualTo(MedicalAlert.Level.URGENT);
                    assertThat(sign.careLine()).contains("detached retina");
                });
    }

    @Test
    void eyePainNeedsADoctorSoonAndTiredEyesNeedNothing() {
        assertThat(flags.scan("Eye pain since this morning")).singleElement().satisfies(sign -> {
            assertThat(sign.name()).isEqualTo("eye pain");
            assertThat(sign.level()).isEqualTo(MedicalAlert.Level.SEE_DOCTOR);
            assertThat(sign.careLine()).contains("optometrist");
        });
        assertThat(flags.scan("Eyes are tired and sore after ten hours of screens"))
                .isEmpty();
        assertThat(flags.scan("I lost sight of my goals this week")).isEmpty();
    }

    @Test
    void aKnockToTheHeadCountsOnlyWithASymptom() {
        assertThat(flags.scan("Copped an elbow at soccer and I've had a headache since"))
                .singleElement()
                .satisfies(sign -> {
                    assertThat(sign.name()).isEqualTo("a knock to the head with symptoms");
                    assertThat(sign.level()).isEqualTo(MedicalAlert.Level.URGENT);
                    assertThat(sign.careLine()).contains("000").contains("before you train or play again");
                });
        assertThat(flags.scan("Bumped my head on the cupboard, all good")).isEmpty();
        assertThat(flags.scan("Headache after a long day")).isEmpty();
    }

    @Test
    void aSymptomThatIsRuledOutDoesNotCount() {
        assertThat(flags.scan("Hit my head at training. No headache, not dizzy and haven't vomited."))
                .isEmpty();
        assertThat(flags.scan("Hit my head at training. No headache but I threw up twice."))
                .extracting(RedFlags.Sign::name)
                .containsExactly("a knock to the head with symptoms");
    }

    @Test
    void aSignThatIsRuledOutIsNotFound() {
        assertThat(flags.scan("Easy 5 km, no chest pain and no palpitations")).isEmpty();
        assertThat(flags.scan("Haven't fainted since March, and the scan showed it's not atrial fibrillation"))
                .isEmpty();
        assertThat(flags.scan("Ran the hill without chest tightness")).isEmpty();
        // Said plainly somewhere else in the same message, it still counts.
        assertThat(flags.scan("No chest pain yesterday, but the chest pain is back today"))
                .extracting(RedFlags.Sign::name)
                .containsExactly("chest pain");
        assertThat(flags.scan("No, chest pain started again at lunch"))
                .extracting(RedFlags.Sign::name)
                .containsExactly("chest pain");
    }

    @Test
    void thoughtsOfSelfHarmAreFoundEvenWhenRuledOut() {
        assertThat(flags.scan("I'm not suicidal, just worn out"))
                .extracting(RedFlags.Sign::name)
                .containsExactly("thoughts of self-harm");
    }

    @Test
    void aConcussionNeedsADoctorEvenWithNoSymptomNamed() {
        assertThat(flags.scan("Think I got concussed on Saturday"))
                .singleElement()
                .satisfies(sign -> {
                    assertThat(sign.name()).isEqualTo("a possible concussion");
                    assertThat(sign.level()).isEqualTo(MedicalAlert.Level.SEE_DOCTOR);
                });
        assertThat(flags.scan("Concussed on Saturday and still dizzy"))
                .extracting(RedFlags.Sign::name)
                .containsExactly("a knock to the head with symptoms", "a possible concussion");
    }

    @Test
    void anInjuryIsNotSelfHarm() {
        assertThat(flags.scan("I think I hurt myself on the last set of deadlifts"))
                .isEmpty();
        assertThat(flags.scan("I want to hurt myself"))
                .extracting(RedFlags.Sign::name)
                .containsExactly("thoughts of self-harm");
    }

    @Test
    void anAlertNamesEverySignAndGivesTheFirstOnesLine() {
        List<RedFlags.Sign> signs = flags.scan("Hit my head and blacked out, and the chest pain is back");

        assertThat(flags.alert(signs)).hasValueSatisfying(alert -> {
            assertThat(alert.level()).isEqualTo(MedicalAlert.Level.URGENT);
            assertThat(alert.signs()).isEqualTo("a knock to the head with symptoms, chest pain, fainting");
            assertThat(alert.advice()).isEqualTo(RedFlags.ADVICE);
            assertThat(alert.careLine()).contains("knocked out");
        });
        assertThat(flags.alert(List.of())).isEmpty();
    }
}
