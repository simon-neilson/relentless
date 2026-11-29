package app.relentless.coach.tools;

import java.util.Map;

/**
 * A tool the coach can call (SPEC §6.4).
 *
 * <p>Tools compute; Claude interprets (P2). A citable tool's results are figures the coach may quote,
 * so each result gets a reference id that the coaching text cites and the app can open
 * (FR-COACH-06).
 *
 * <p>This is the coach's seam onto M4's tool registry: when that lands, the registry's tools are
 * adapted to this interface, or this interface gives way to the registry's.
 */
// INTEGRATION(M4): adapt to M4's AiTool registry (app.relentless.ai), or register each CoachTool as an
// AiTool with the coach task keys, keeping citable() so results get stat refs.
public interface CoachTool {

    /** The name Claude calls it by, such as {@code get_stats}. */
    String name();

    /** What it does, for Claude. */
    String description();

    /** A JSON Schema for the input: an object schema with {@code properties} and {@code required}. */
    Map<String, Object> inputSchema();

    /** Whether its results are figures the coach may quote, each with a reference (FR-COACH-06). */
    default boolean citable() {
        return false;
    }

    /** A stand-in for a tool another milestone will provide. A real tool of the same name replaces it. */
    default boolean placeholder() {
        return false;
    }

    ToolResult call(ToolCall call);
}
