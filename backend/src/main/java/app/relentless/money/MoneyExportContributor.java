package app.relentless.money;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports your money: settings, accounts, categories, records and balances (FR-MON-15, FR-DATA-01). */
@Component
@Order(90)
class MoneyExportContributor implements ExportContributor {

    private final MoneyService money;

    MoneyExportContributor(MoneyService money) {
        this.money = money;
    }

    @Override
    public String section() {
        return "money";
    }

    @Override
    public List<Map<String, Object>> export(UUID userId) {
        return money.export(userId);
    }
}
