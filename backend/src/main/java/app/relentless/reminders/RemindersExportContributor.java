package app.relentless.reminders;

import app.relentless.privacy.ExportContributor;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports reminders of your own and quiet hours (FR-DATA-01). */
@Component
@Order(52)
class RemindersExportContributor implements ExportContributor {

    private final RemindersService reminders;

    RemindersExportContributor(RemindersService reminders) {
        this.reminders = reminders;
    }

    @Override
    public String section() {
        return "reminders";
    }

    @Override
    public Object export(UUID userId) {
        return reminders.getBound(userId, null);
    }
}
