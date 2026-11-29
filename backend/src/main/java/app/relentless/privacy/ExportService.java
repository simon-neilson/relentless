package app.relentless.privacy;

import app.relentless.common.db.RowLevelSecurity;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds a user's data export (FR-DATA-01).
 *
 * <p>Scaffold: the export is returned directly as JSON. The full version (a downloadable archive
 * with JSON and CSV per entity plus context as Markdown, held in Cloud Storage for 24 hours) builds
 * on these contributors when there is more data to export.
 */
@Service
public class ExportService {

    static final int FORMAT_VERSION = 1;

    private final List<ExportContributor> contributors;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final Clock clock;

    public ExportService(
            List<ExportContributor> contributors, RowLevelSecurity rowLevelSecurity, AuditService audit, Clock clock) {
        this.contributors = List.copyOf(contributors);
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public ExportBundle export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Map<String, Object> sections = new LinkedHashMap<>();
        for (ExportContributor contributor : contributors) {
            sections.put(contributor.section(), contributor.export(userId));
        }
        audit.record(userId, AuditActor.USER, AuditAction.EXPORT_CREATED, "export", null);
        return new ExportBundle(FORMAT_VERSION, clock.instant(), sections);
    }
}
