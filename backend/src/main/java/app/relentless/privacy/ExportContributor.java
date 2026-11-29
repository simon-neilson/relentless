package app.relentless.privacy;

import java.util.UUID;

/**
 * Adds one section to a user's data export (FR-DATA-01).
 *
 * <p>Each feature that stores personal data provides one, so the export grows with the app without
 * changes here. Implementations are called in order ({@link org.springframework.core.annotation.Order}).
 */
public interface ExportContributor {

    /** The section's name in the export, such as {@code profile}. */
    String section();

    /**
     * This user's data for the section, as JSON-serialisable values. Called inside a transaction
     * already bound to the user for row-level security.
     */
    Object export(UUID userId);
}
