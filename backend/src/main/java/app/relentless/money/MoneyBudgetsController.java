package app.relentless.money;

import app.relentless.common.web.CurrentUser;
import app.relentless.money.MoneyApi.MoneyBudgetLimitsRequest;
import app.relentless.money.MoneyApi.MoneyBudgetRequest;
import app.relentless.money.MoneyApi.MoneyBudgetView;
import app.relentless.money.MoneyApi.MoneyBudgetsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Budgets: one goal with many category limits (FR-MON-11). */
@RestController
@RequestMapping("/api/v1/money/budgets")
@Tag(name = "Money", description = "Money accounts, records, categories and the month's figures (SPEC §4.25)")
class MoneyBudgetsController {

    private final MoneyBudgetService service;

    MoneyBudgetsController(MoneyBudgetService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "getMoneyBudgets", summary = "Your budgets and their limits")
    MoneyBudgetsResponse list(CurrentUser user) {
        return service.list(user.id());
    }

    @PostMapping
    @Operation(
            operationId = "createMoneyBudget",
            summary = "Add a budget",
            description = "One goal, at most the sum of its limits each money month or week, judged on pace like any"
                    + " goal. Goals shows a line for each limit. It counts once toward how many goals you keep.")
    MoneyBudgetView create(CurrentUser user, @Valid @RequestBody MoneyBudgetRequest request) {
        return service.create(user.id(), request);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getMoneyBudget", summary = "A budget and its limits")
    MoneyBudgetView get(CurrentUser user, @PathVariable UUID id) {
        return service.get(user.id(), id);
    }

    @PutMapping("/{id}/limits")
    @Operation(
            operationId = "putMoneyBudgetLimits",
            summary = "Change a budget's limits",
            description = "All of them, in order. The goal's target moves to their sum, as a new version of the goal.")
    MoneyBudgetView limits(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody MoneyBudgetLimitsRequest request) {
        return service.updateLimits(user.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteMoneyBudget", summary = "Remove a budget and its goal")
    void delete(CurrentUser user, @PathVariable UUID id) {
        service.delete(user.id(), id);
    }
}
