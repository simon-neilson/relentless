package app.relentless.coach.prompt;

import app.relentless.coach.CoachTask;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The app's base instructions for each coaching task (SPEC §6.3), from the versioned Markdown in
 * {@code coach/prompts/}. Generic: they hold nothing about any user.
 */
@Component
public final class CoachInstructions {

    static final String BASE = "coach/prompts/base.md";

    private final int version;
    private final Map<CoachTask, String> byTask = new EnumMap<>(CoachTask.class);

    public CoachInstructions() {
        VersionedText base = VersionedText.read(BASE, "prompt-version");
        this.version = base.version();
        for (CoachTask task : CoachTask.values()) {
            byTask.put(task, base.text() + "\n\n" + VersionedText.plain("coach/prompts/" + task.key() + ".md"));
        }
    }

    /** The prompts' version, recorded with every output. Raise it in base.md whenever a prompt changes. */
    public int version() {
        return version;
    }

    public String forTask(CoachTask task) {
        return byTask.get(task);
    }
}
