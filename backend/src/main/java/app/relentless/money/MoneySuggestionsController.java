package app.relentless.money;

import app.relentless.common.web.CurrentUser;
import app.relentless.money.MoneyApi.MoneySuggestionsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The coach's category suggestions for records no rule placed (FR-MON-05). */
@RestController
@RequestMapping("/api/v1/money/suggestions")
@Tag(name = "Money", description = "Money accounts, records, categories and the month's figures (SPEC §4.25)")
class MoneySuggestionsController {

    private final MoneySuggestions suggestions;

    MoneySuggestionsController(MoneySuggestions suggestions) {
        this.suggestions = suggestions;
    }

    @PostMapping
    @Operation(
            operationId = "suggestMoneyCategories",
            summary = "Ask the coach to suggest categories for records no rule placed",
            description = "One batch of the last three months' uncategorised records, sent with cleaned"
                    + " descriptions only and never from a bank feed. Suggestions are saved unconfirmed. Nothing"
                    + " is asked while Coach can see your money is off.")
    MoneySuggestionsResponse suggest(CurrentUser user) {
        return new MoneySuggestionsResponse(suggestions.suggest(user.id()));
    }
}
