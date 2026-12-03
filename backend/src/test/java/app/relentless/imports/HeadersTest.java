package app.relentless.imports;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.imports.ImportsApi.ImportMapping;
import app.relentless.imports.ImportsApi.MeasurementColumn;
import java.util.List;
import org.junit.jupiter.api.Test;

class HeadersTest {

    private static final List<String> NEWER = List.of(
            "Date",
            "weight",
            "waist",
            "Thigh circumference (cm)",
            "kCal in",
            "Visceral Fat cm2",
            "Workout",
            "Protein",
            "Carbs",
            "Fat");

    private static final List<List<String>> ROWS =
            List.of(List.of("3/03/2025", "80.0", "90", "55", "2000", "120", "x", "150", "200", "60"));

    private static List<MeasurementColumn> measurements(List<String> headers) {
        ImportMapping mapping = Headers.dietSheet("Diet", headers, ROWS).orElseThrow();
        return mapping.measurements();
    }

    @Test
    void aSheetThatWorksOutVisceralFatBringsItsThighInAsUpperThigh() {
        assertThat(measurements(NEWER))
                .containsExactly(
                        new MeasurementColumn("weight", "weight", null),
                        new MeasurementColumn("waist", "waist", null),
                        new MeasurementColumn("Thigh circumference (cm)", "upper_thigh", "cm"));
    }

    @Test
    void aPlainThighWithNoVisceralFatColumnIsMidThigh() {
        List<String> headers =
                NEWER.stream().filter(h -> !h.startsWith("Visceral")).toList();
        assertThat(measurements(headers)).extracting(MeasurementColumn::typeKey).contains("thigh");
    }

    @Test
    void aHeaderThatNamesTheSiteKeepsIt() {
        List<String> headers =
                NEWER.stream().map(h -> h.startsWith("Thigh") ? "Mid-thigh" : h).toList();
        assertThat(measurements(headers)).extracting(MeasurementColumn::typeKey).contains("thigh");
        headers = NEWER.stream()
                .filter(h -> !h.startsWith("Visceral"))
                .map(h -> h.startsWith("Thigh") ? "Upper thigh (cm)" : h)
                .toList();
        assertThat(measurements(headers)).extracting(MeasurementColumn::typeKey).contains("upper_thigh");
    }

    @Test
    void workedOutColumnsAreNotRecognised() {
        assertThat(Headers.role("Visceral Fat cm2")).isNull();
        assertThat(Headers.role("Thigh circumference")).isEqualTo(Headers.Role.THIGH);
    }
}
