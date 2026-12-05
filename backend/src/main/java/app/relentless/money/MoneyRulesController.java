package app.relentless.money;

import app.relentless.common.web.CurrentUser;
import app.relentless.money.MoneyApi.MoneyBatchRequest;
import app.relentless.money.MoneyApi.MoneyBatchResponse;
import app.relentless.money.MoneyApi.MoneyRuleOrderRequest;
import app.relentless.money.MoneyApi.MoneyRuleRequest;
import app.relentless.money.MoneyApi.MoneyRuleResult;
import app.relentless.money.MoneyApi.MoneyRulesResponse;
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

/** Your rules for categorising money records, and reviewing many at once (FR-MON-05). */
@RestController
@RequestMapping("/api/v1/money")
@Tag(name = "Money", description = "Money accounts, records, categories and the month's figures (SPEC §4.25)")
class MoneyRulesController {

    private final MoneyCategorisingService categorising;

    MoneyRulesController(MoneyCategorisingService categorising) {
        this.categorising = categorising;
    }

    @GetMapping("/rules")
    @Operation(operationId = "getMoneyRules", summary = "Your categorising rules, in the order they're tried")
    MoneyRulesResponse rules(CurrentUser user) {
        return categorising.rules(user.id());
    }

    @PostMapping("/rules")
    @Operation(
            operationId = "createMoneyRule",
            summary = "Add a rule, tried before the others",
            description = "Records whose cleaned description holds the text, within the amount range and in the"
                    + " account when given, go to the category, confirmed. With applyToPast, the matching records"
                    + " already here that you haven't placed yourself move too, as one change you can undo.")
    MoneyRuleResult create(CurrentUser user, @Valid @RequestBody MoneyRuleRequest request) {
        return categorising.createRule(user.id(), request);
    }

    @PutMapping("/rules/order")
    @Operation(operationId = "putMoneyRuleOrder", summary = "Put your rules in the order to try them")
    MoneyRulesResponse reorder(CurrentUser user, @Valid @RequestBody MoneyRuleOrderRequest request) {
        return categorising.reorder(user.id(), request);
    }

    @PutMapping("/rules/{id}")
    @Operation(operationId = "putMoneyRule", summary = "Change a rule")
    MoneyRuleResult update(CurrentUser user, @PathVariable UUID id, @Valid @RequestBody MoneyRuleRequest request) {
        return categorising.updateRule(user.id(), id, request);
    }

    @DeleteMapping("/rules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "deleteMoneyRule",
            summary = "Remove a rule",
            description = "Records it placed stay where they are.")
    void delete(CurrentUser user, @PathVariable UUID id) {
        categorising.deleteRule(user.id(), id);
    }

    @PostMapping("/transactions/batch")
    @Operation(
            operationId = "batchMoneyTransactions",
            summary = "Place many records in one category, confirm their categories, or delete them",
            description = "One change, so Undo takes it back whole. Placing a record confirms its category;"
                    + " confirming keeps each record's own category and leaves out one with none.")
    MoneyBatchResponse batch(CurrentUser user, @Valid @RequestBody MoneyBatchRequest request) {
        return categorising.batch(user.id(), request);
    }
}
