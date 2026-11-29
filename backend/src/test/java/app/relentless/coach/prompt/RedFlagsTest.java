package app.relentless.coach.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.tools.MedicalAlert;
import org.junit.jupiter.api.Test;

/** Common warning signs always get a prompt to seek care (FR-COACH-08). */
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
}
