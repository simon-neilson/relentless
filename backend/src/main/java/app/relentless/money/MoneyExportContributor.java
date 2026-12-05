package app.relentless.money;

import app.relentless.privacy.ExportContributor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports your money: settings, accounts, categories, records, balances, rules, budgets and bank files (FR-MON-15, FR-DATA-01). */
@Component
@Order(90)
class MoneyExportContributor implements ExportContributor {

    private final MoneyService money;
    private final MoneyImportService imports;
    private final MoneyCategorisingService categorising;
    private final MoneyBudgetService budgets;

    MoneyExportContributor(
            MoneyService money,
            MoneyImportService imports,
            MoneyCategorisingService categorising,
            MoneyBudgetService budgets) {
        this.money = money;
        this.imports = imports;
        this.categorising = categorising;
        this.budgets = budgets;
    }

    @Override
    public String section() {
        return "money";
    }

    @Override
    public List<Map<String, Object>> export(UUID userId) {
        List<Map<String, Object>> out = new ArrayList<>(money.export(userId));
        out.addAll(categorising.export(userId));
        out.addAll(budgets.export(userId));
        out.addAll(imports.export(userId));
        return out;
    }
}
