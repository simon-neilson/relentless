package app.relentless.money;

import app.relentless.common.web.CurrentUser;
import app.relentless.money.BankFeedApi.BankFeedCompleteRequest;
import app.relentless.money.BankFeedApi.BankFeedConnectView;
import app.relentless.money.BankFeedApi.BankFeedsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Bank feeds (FR-MON-17): connect through a provider's consent, fetch, and disconnect. */
@RestController
@RequestMapping("/api/v1/money/feeds")
@Tag(name = "Money", description = "Money accounts, records, categories and the month's figures (SPEC §4.25)")
class BankFeedController {

    private final BankFeedService feeds;

    BankFeedController(BankFeedService feeds) {
        this.feeds = feeds;
    }

    @GetMapping
    @Operation(
            operationId = "listBankFeeds",
            summary = "Your bank feeds, and whether connecting a bank is offered to you")
    BankFeedsResponse list(CurrentUser user) {
        return feeds.feeds(user.id());
    }

    @PostMapping("/connect")
    @Operation(
            operationId = "connectBankFeed",
            summary = "Start connecting a bank",
            description = "Returns the provider's consent page. The provider sends the person back to the app"
                    + " with a state and a code, which go to complete. Relentless never sees the bank password.")
    BankFeedConnectView connect(CurrentUser user) {
        return feeds.connect(user.id());
    }

    @PostMapping("/complete")
    @Operation(
            operationId = "completeBankFeed",
            summary = "Finish connecting a bank",
            description = "Each shared account becomes a money account, or joins yours with the same last four"
                    + " digits, and the first fetch runs.")
    BankFeedsResponse complete(CurrentUser user, @Valid @RequestBody BankFeedCompleteRequest request) {
        return feeds.complete(user.id(), request.state(), request.code());
    }

    @PostMapping("/sync")
    @Operation(
            operationId = "syncBankFeeds",
            summary = "Fetch your bank feeds now",
            description = "With ifDue, only feeds not fetched in the last few minutes, for opening Money; pulling"
                    + " to refresh fetches regardless.")
    BankFeedsResponse sync(
            CurrentUser user,
            @Parameter(description = "Only feeds not fetched in the last few minutes")
                    @RequestParam(name = "ifDue", defaultValue = "false")
                    boolean ifDue) {
        return feeds.sync(user.id(), ifDue);
    }

    @DeleteMapping("/{id}")
    @Operation(
            operationId = "disconnectBankFeed",
            summary = "Disconnect a bank feed",
            description =
                    "Withdraws the consent with the provider. What arrived is kept unless keepRecords is" + " false.")
    BankFeedsResponse disconnect(
            CurrentUser user,
            @PathVariable UUID id,
            @Parameter(description = "Keep the records that arrived")
                    @RequestParam(name = "keepRecords", defaultValue = "true")
                    boolean keepRecords) {
        return feeds.disconnect(user.id(), id, keepRecords);
    }
}
