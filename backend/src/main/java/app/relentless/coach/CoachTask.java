package app.relentless.coach;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;

/** The kinds of coaching output (FR-COACH-01 to FR-COACH-05) and the AI task behind each. */
public enum CoachTask {
    /** The daily briefing (FR-COACH-01). */
    BRIEFING("briefing"),
    /** The weekly review (FR-COACH-04). */
    WEEKLY_REVIEW("weekly_review"),
    /** The review after a gym session (FR-COACH-03). */
    SESSION_REVIEW("session_review"),
    /** An answer to a question (FR-COACH-05). */
    ASK("ask"),
    /** A short reaction after a log (FR-COACH-02). */
    POST_LOG_FEEDBACK("post_log_feedback"),
    /** An answer about one Show the working figure (FR-TRD-11). */
    WORKING_ASK("working_ask");

    private final String key;

    CoachTask(String key) {
        this.key = key;
    }

    /** The task's key in SPEC §6.2 and the usage ledger, such as {@code weekly_review}. */
    @JsonValue
    public String key() {
        return key;
    }

    public static CoachTask fromKey(String key) {
        return Arrays.stream(values())
                .filter(task -> task.key.equals(key))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown coach task " + key));
    }
}
