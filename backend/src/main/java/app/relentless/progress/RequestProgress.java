package app.relentless.progress;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * How far a long request has got (NFR-UX-11). A request runs as a few steps; each step may count
 * its work.
 *
 * @param stage what it's doing now
 * @param step this step, from 1
 * @param steps how many steps the request has
 * @param done how much of this step is done, out of {@code total}
 * @param total how much this step has to do; 0 when it can't be counted
 * @param detail what's being worked on, such as a sheet's name
 * @param finished the request has finished, one way or the other
 */
public record RequestProgress(
        ProgressStage stage,
        int step,
        int steps,
        int done,
        int total,
        @Schema(nullable = true) String detail,
        boolean finished) {}
