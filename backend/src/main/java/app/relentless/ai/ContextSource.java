package app.relentless.ai;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The person's context sections a task receives (FR-CTX-05): those in its scope, active and valid
 * for the date, sorted by type. Called inside a transaction bound to the user.
 */
public interface ContextSource {

    /**
     * @param scope section types to include; null means each section's own task scope decides
     */
    List<ContextBlock> sectionsFor(UUID userId, String task, List<String> scope, LocalDate date);

    /** One section, with its text in the clear. */
    record ContextBlock(String type, String title, LocalDate validFrom, LocalDate validTo, String bodyMd) {}
}
