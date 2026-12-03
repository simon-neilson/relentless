package app.relentless.money;

import app.relentless.common.web.CurrentUser;
import app.relentless.money.MoneyApi.MoneyAccountRequest;
import app.relentless.money.MoneyApi.MoneyAccountView;
import app.relentless.money.MoneyApi.MoneyAccountsResponse;
import app.relentless.money.MoneyApi.MoneyBalanceRequest;
import app.relentless.money.MoneyApi.MoneyCategoriesResponse;
import app.relentless.money.MoneyApi.MoneyCategoryRequest;
import app.relentless.money.MoneyApi.MoneyCategoryView;
import app.relentless.money.MoneyApi.MoneySettingsRequest;
import app.relentless.money.MoneyApi.MoneySettingsView;
import app.relentless.money.MoneyApi.MoneySummaryResponse;
import app.relentless.money.MoneyApi.MoneyTransactionRequest;
import app.relentless.money.MoneyApi.MoneyTransactionView;
import app.relentless.money.MoneyApi.MoneyTransactionsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/money")
@Tag(name = "Money", description = "Money accounts, records, categories and the month's figures (SPEC §4.25)")
class MoneyController {

    private final MoneyService money;

    MoneyController(MoneyService money) {
        this.money = money;
    }

    @GetMapping("/settings")
    @Operation(
            operationId = "getMoneySettings",
            summary = "Your money settings",
            description = "Whether you've turned Money on, when your money month starts, whether the coach can see"
                    + " your money, and the kinds of account you can add. 404 while Money isn't available.")
    MoneySettingsView settings(CurrentUser user) {
        return money.settings(user.id());
    }

    @PutMapping("/settings")
    @Operation(
            operationId = "putMoneySettings",
            summary = "Change your money settings",
            description = "Fields left out stay as they are. Turning Money on adds the starter categories you"
                    + " don't have yet.")
    MoneySettingsView updateSettings(CurrentUser user, @Valid @RequestBody MoneySettingsRequest body) {
        return money.updateSettings(user.id(), body);
    }

    @GetMapping("/summary")
    @Operation(
            operationId = "getMoneySummary",
            summary = "A money month's figures",
            description = "Spending, money in and saved for the money month holding the day (today by default),"
                    + " judged only to the last day every account is covered for.")
    MoneySummaryResponse summary(CurrentUser user, @RequestParam(required = false) @Nullable LocalDate day) {
        return money.summary(user.id(), day);
    }

    @GetMapping("/accounts")
    @Operation(operationId = "getMoneyAccounts", summary = "Your money accounts, with balances")
    MoneyAccountsResponse accounts(CurrentUser user) {
        return money.accounts(user.id());
    }

    @PostMapping("/accounts")
    @Operation(operationId = "createMoneyAccount", summary = "Add a money account")
    MoneyAccountView createAccount(CurrentUser user, @Valid @RequestBody MoneyAccountRequest body) {
        return money.createAccount(user.id(), body);
    }

    @PatchMapping("/accounts/{id}")
    @Operation(
            operationId = "updateMoneyAccount",
            summary = "Change or archive a money account",
            description = "An archived account keeps its records.")
    MoneyAccountView updateAccount(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody MoneyAccountRequest body) {
        return money.updateAccount(user.id(), id, body);
    }

    @PostMapping("/accounts/{id}/balances")
    @Operation(
            operationId = "addMoneyBalance",
            summary = "Add a balance read off an account",
            description = "A real reading: the balance is carried forward from it by the records since.")
    MoneyAccountView addBalance(CurrentUser user, @PathVariable UUID id, @Valid @RequestBody MoneyBalanceRequest body) {
        return money.addBalance(user.id(), id, body);
    }

    @GetMapping("/categories")
    @Operation(operationId = "getMoneyCategories", summary = "Your spending categories")
    MoneyCategoriesResponse categories(CurrentUser user) {
        return money.categories(user.id());
    }

    @PostMapping("/categories")
    @Operation(operationId = "createMoneyCategory", summary = "Add a category")
    MoneyCategoryView createCategory(CurrentUser user, @Valid @RequestBody MoneyCategoryRequest body) {
        return money.createCategory(user.id(), body);
    }

    @PatchMapping("/categories/{id}")
    @Operation(operationId = "updateMoneyCategory", summary = "Change or archive a category")
    MoneyCategoryView updateCategory(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody MoneyCategoryRequest body) {
        return money.updateCategory(user.id(), id, body);
    }

    @GetMapping("/transactions")
    @Operation(
            operationId = "getMoneyTransactions",
            summary = "Your money records",
            description = "From one day to another, at most 400 days, newest first, optionally for one account or"
                    + " category. Descriptions are cleaned: long numbers show only their last four digits.")
    MoneyTransactionsResponse transactions(
            CurrentUser user,
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(required = false) @Nullable UUID accountId,
            @RequestParam(required = false) @Nullable UUID categoryId) {
        return money.transactions(user.id(), from, to, accountId, categoryId);
    }

    @PostMapping("/transactions")
    @Operation(
            operationId = "createMoneyTransaction",
            summary = "Add a money record by hand",
            description = "Something that happened, never in the future. Negative for money out. Undo is in the"
                    + " history.")
    MoneyTransactionView createTransaction(CurrentUser user, @Valid @RequestBody MoneyTransactionRequest body) {
        return money.createTransaction(user.id(), body);
    }

    @PatchMapping("/transactions/{id}")
    @Operation(
            operationId = "updateMoneyTransaction",
            summary = "Change a money record",
            description = "Fields left out stay as they are. Choosing a category confirms it.")
    MoneyTransactionView updateTransaction(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody MoneyTransactionRequest body) {
        return money.updateTransaction(user.id(), id, body);
    }

    @DeleteMapping("/transactions/{id}")
    @Operation(operationId = "deleteMoneyTransaction", summary = "Delete a money record, with Undo")
    MoneyTransactionView deleteTransaction(CurrentUser user, @PathVariable UUID id) {
        return money.deleteTransaction(user.id(), id);
    }
}
