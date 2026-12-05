package app.relentless.calendar;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports your calendar feeds and what they brought in, without their links (FR-SRC-08, FR-DATA-01). */
@Component
@Order(83)
class CalendarFeedsExportContributor implements ExportContributor {

    private final CalendarFeedService service;

    CalendarFeedsExportContributor(CalendarFeedService service) {
        this.service = service;
    }

    @Override
    public String section() {
        return "calendarFeeds";
    }

    @Override
    public List<Map<String, Object>> export(UUID userId) {
        return service.export(userId);
    }
}
