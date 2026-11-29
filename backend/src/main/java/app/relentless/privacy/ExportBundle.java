package app.relentless.privacy;

import java.time.Instant;
import java.util.Map;

/**
 * A user's data export.
 *
 * @param formatVersion bumped whenever the shape of a section changes
 * @param sections one entry per {@link ExportContributor}, in contributor order
 */
public record ExportBundle(int formatVersion, Instant exportedAt, Map<String, Object> sections) {}
