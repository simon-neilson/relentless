package app.relentless.coach.tools;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import tools.jackson.databind.JsonNode;

/**
 * A figure the coach quoted, and where it came from (FR-COACH-06). Coaching text cites it as
 * {@code {{stat:s1}}}; the app shows it as a tappable reference.
 *
 * @param id unique within one output, such as {@code s1}
 * @param tool the tool that produced it, such as {@code get_stats}
 * @param label a short description of what was asked for
 * @param input what the coach asked the tool for
 * @param value the headline value, when the result has one
 * @param from first day of the window the figure covers
 * @param to last day of the window
 * @param coverage share of the window with data, 0 to 1 (SPEC §5)
 * @param provenanceMix share of precise, estimated and reconstructed data behind it
 * @param result the tool's result as Claude saw it, without any daily series
 * @param name what the figure is, in plain words, such as "Protein, daily average"; added when
 *     the output is read, so older outputs have it too
 * @param origin where the figure comes from, in plain words, such as "Counted by your phone or
 *     watch"; added when the output is read
 * @param quality what kind of data mostly stands behind it, from {@code provenanceMix}; null when
 *     there's no mix
 */
public record StatRef(
        String id,
        String tool,
        String label,
        JsonNode input,
        @Schema(nullable = true) BigDecimal value,
        @Schema(nullable = true) String unit,
        @Schema(nullable = true) LocalDate from,
        @Schema(nullable = true) LocalDate to,
        @Schema(nullable = true) Double coverage,
        @Schema(nullable = true) java.util.Map<String, Double> provenanceMix,
        JsonNode result,
        @Schema(nullable = true) String name,
        @Schema(nullable = true) String origin,
        @Schema(nullable = true) StatQuality quality) {

    /** This reference with its plain words. */
    public StatRef withWords(String name, String origin, StatQuality quality) {
        return new StatRef(
                id, tool, label, input, value, unit, from, to, coverage, provenanceMix, result, name, origin, quality);
    }
}
