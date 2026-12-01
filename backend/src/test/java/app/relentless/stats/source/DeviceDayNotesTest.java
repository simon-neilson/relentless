package app.relentless.stats.source;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** What the steps burn reads from a device day beyond its columns, with made-up figures. */
class DeviceDayNotesTest {

    @Test
    void floorsComeFromTheDeviceDaysNotes() {
        assertThat(EntryTables.floors("Total calories 2900 kcal|Floors climbed 12"))
                .isEqualTo(12.0);
        assertThat(EntryTables.floors("Total calories 2900 kcal")).isNull();
        assertThat(EntryTables.floors(null)).isNull();
    }
}
