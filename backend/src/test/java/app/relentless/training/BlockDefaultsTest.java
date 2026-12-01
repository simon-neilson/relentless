package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.training.BlockDefaults.Prescription;
import app.relentless.training.BlockDefaults.Role;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/** The sets, reps and rest each role gets when the coach builds a block (FR-TRN-34). */
class BlockDefaultsTest {

    private final BlockDefaults defaults = new BlockDefaults();

    @Test
    void eachRoleHasItsOwnSetsRepsAndRest() {
        assertThat(defaults.prescribe("muscle", Role.MAIN)).isEqualTo(new Prescription(3, 5, 8, 180));
        assertThat(defaults.prescribe("muscle", Role.SECONDARY)).isEqualTo(new Prescription(3, 8, 12, 120));
        assertThat(defaults.prescribe("fat_loss", Role.ISOLATION)).isEqualTo(new Prescription(3, 10, 15, 90));
        // Other keeps the exercise's own rest.
        assertThat(defaults.prescribe("muscle", Role.OTHER)).isEqualTo(new Prescription(2, 10, 15, null));
    }

    @Test
    void whatTheBlockIsForShiftsTheRolesItNames() {
        assertThat(defaults.prescribe("strength", Role.MAIN)).isEqualTo(new Prescription(3, 3, 6, 240));
        assertThat(defaults.prescribe("strength", Role.ISOLATION)).isEqualTo(new Prescription(3, 10, 15, 90));
        assertThat(defaults.prescribe("fitness", Role.ISOLATION)).isEqualTo(new Prescription(2, 12, 20, 60));
        assertThat(defaults.prescribe("made_up", Role.MAIN)).isEqualTo(new Prescription(3, 5, 8, 180));
        assertThat(defaults.purposes())
                .extracting(BlockDefaults.Purpose::key)
                .containsExactly("muscle", "fat_loss", "strength", "fitness");
    }

    @Test
    void aFileOutOfRangeIsRefusedAtStartUp() {
        String bad = """
                {"roles": {"main": {"sets": 9, "repMin": 5, "repMax": 8, "restSeconds": 180},
                           "secondary": {"sets": 3, "repMin": 8, "repMax": 12, "restSeconds": 120},
                           "isolation": {"sets": 3, "repMin": 10, "repMax": 15, "restSeconds": 90},
                           "other": {"sets": 2, "repMin": 10, "repMax": 15, "restSeconds": null}},
                 "purposes": {"muscle": {"label": "Build muscle", "roles": {}}}}""";
        assertThatThrownBy(() -> new BlockDefaults(new ByteArrayResource(bad.getBytes(StandardCharsets.UTF_8))))
                .hasMessageContaining("main is out of range");
    }
}
