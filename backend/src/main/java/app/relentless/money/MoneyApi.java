package app.relentless.money;

import app.relentless.context.targets.TargetCadence;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Money's API types (SPEC §4.25). Amounts are whole cents of the home currency, negative for money
 * out, so nothing is rounded on the way (G4).
 */
public final class MoneyApi {

    private MoneyApi() {}

    /**
     * @param enabled whether you've turned Money on (FR-MON-01)
     * @param monthStartDay the day your money month starts (FR-MON-10)
     * @param coachCanSee whether the coach may see your money (FR-MON-15)
     * @param homeCurrency an ISO 4217 code, such as AUD
     * @param accountKinds the kinds of account you can choose from
     */
    public record MoneySettingsView(
            boolean enabled,
            int monthStartDay,
            boolean coachCanSee,
            String homeCurrency,
            List<MoneyAccountKindView> accountKinds) {}

    public record MoneyAccountKindView(String key, String name, boolean savings, boolean owed, boolean byHand) {}

    /** Any field left out stays as it is. Turning Money on the first time copies the starter categories. */
    public record MoneySettingsRequest(
            @Schema(nullable = true) @Nullable Boolean enabled,

            @Schema(nullable = true) @Nullable @Min(1) @Max(28)
            Integer monthStartDay,

            @Schema(nullable = true) @Nullable Boolean coachCanSee,

            @Schema(nullable = true) @Nullable @Pattern(regexp = "^[A-Z]{3}$")
            String homeCurrency) {}

    /**
     * @param balanceCents its balance today, from a real reading or its opening balance; null when it
     *     has neither (FR-MON-08)
     * @param coveredTo the last day its records are complete to; null when it's never been loaded
     *     (FR-MON-09). An account kept by hand is complete to today.
     */
    public record MoneyAccountView(
            UUID id,
            String name,
            String kind,
            boolean countsAsSavings,
            boolean keptByHand,
            @Schema(nullable = true) @Nullable String last4,
            @Schema(nullable = true) @Nullable Long openingBalanceCents,
            @Schema(nullable = true) @Nullable LocalDate openingOn,
            @Schema(nullable = true) @Nullable LocalDate coveredTo,
            @Schema(nullable = true) @Nullable Long balanceCents,
            boolean archived) {}

    /**
     * A new account, or a change to one; on a change, any field left out stays as it is.
     *
     * @param last4 the last four digits of its number, never more (FR-MON-02)
     * @param countsAsSavings left out, it follows the kind
     * @param keptByHand left out, it follows the kind
     */
    public record MoneyAccountRequest(
            @Schema(nullable = true) @Nullable @Size(min = 1, max = 60)
            String name,

            @Schema(nullable = true) @Nullable String kind,
            @Schema(nullable = true) @Nullable Boolean countsAsSavings,
            @Schema(nullable = true) @Nullable Boolean keptByHand,

            @Schema(nullable = true) @Nullable @Pattern(regexp = "^\\d{4}$")
            String last4,

            @Schema(nullable = true) @Nullable Long openingBalanceCents,
            @Schema(nullable = true) @Nullable LocalDate openingOn,
            @Schema(nullable = true) @Nullable Boolean archived) {}

    public record MoneyAccountsResponse(List<MoneyAccountView> accounts) {}

    /** @param kind SPENDING, INCOME, TRANSFER or SAVINGS; only SPENDING counts as spending */
    public record MoneyCategoryView(
            UUID id,
            @Schema(nullable = true) @Nullable UUID parentId,
            String name,
            String kind,
            String icon,
            int position,
            boolean archived) {}

    /** A new category, or a change to one; on a change, any field left out stays as it is. */
    public record MoneyCategoryRequest(
            @Schema(nullable = true) @Nullable @Size(min = 1, max = 60)
            String name,

            @Schema(nullable = true) @Nullable String kind,
            @Schema(nullable = true) @Nullable UUID parentId,

            @Schema(nullable = true) @Nullable @Pattern(regexp = "^[a-z][a-z0-9_-]{0,39}$")
            String icon,

            @Schema(nullable = true) @Nullable Integer position,
            @Schema(nullable = true) @Nullable Boolean archived) {}

    public record MoneyCategoriesResponse(List<MoneyCategoryView> categories) {}

    /**
     * @param description the cleaned description, with any long number masked to its last four
     *     digits (FR-MON-07)
     * @param source TYPED, SAID, FILE or FEED
     * @param changesetId the change just made to it, for Undo (D15); null in a list
     */
    public record MoneyTransactionView(
            UUID id,
            UUID accountId,
            LocalDate occurredOn,
            long amountCents,
            @Schema(nullable = true) @Nullable String description,
            @Schema(nullable = true) @Nullable UUID categoryId,
            boolean categoryConfirmed,
            @Schema(nullable = true) @Nullable String note,
            boolean pending,
            boolean transfer,
            String source,
            @Schema(nullable = true) @Nullable UUID changesetId) {}

    /**
     * A record typed or said in, or a change to one; on a change, any field left out stays as it is.
     *
     * @param amountCents negative for money out
     * @param said whether it came from speech, so the history says so
     */
    public record MoneyTransactionRequest(
            @Schema(nullable = true) @Nullable UUID accountId,
            @Schema(nullable = true) @Nullable LocalDate occurredOn,
            @Schema(nullable = true) @Nullable Long amountCents,

            @Schema(nullable = true) @Nullable @Size(max = 300)
            String description,

            @Schema(nullable = true) @Nullable UUID categoryId,

            @Schema(nullable = true) @Nullable @Size(max = 500)
            String note,

            @Schema(nullable = true) @Nullable Boolean pending,
            @Schema(nullable = true) @Nullable Boolean said) {}

    public record MoneyTransactionsResponse(List<MoneyTransactionView> transactions) {}

    /** A balance you read off the account (FR-MON-08). */
    public record MoneyBalanceRequest(
            @NotNull LocalDate onDate, @NotNull Long balanceCents) {}

    /**
     * The Money screen's figures for one money month (FR-MON-12).
     *
     * @param judgedTo the last day every account is covered for, so the month is judged to it and no
     *     further; null when an account has never been loaded, so nothing can be judged (FR-MON-09)
     * @param missing the accounts holding the figure back, by name, so the screen can say which
     * @param savedCents money in less spending
     */
    public record MoneySummaryResponse(
            LocalDate from,
            LocalDate to,
            @Schema(nullable = true) @Nullable LocalDate judgedTo,
            List<String> missing,
            long spentCents,
            long inCents,
            long savedCents,
            long uncategorisedCents,
            List<MoneyCategoryFigure> byCategory,
            List<MoneyAccountView> accounts,
            int toReview) {}

    /**
     * @param spentCents this category's spending in the month, its children's included
     * @param usualCents its usual month: the median of the last 6 covered months (FR-MON-12); null
     *     until a month before this one is covered
     */
    public record MoneyCategoryFigure(
            UUID categoryId,
            String name,
            long spentCents,
            @Schema(nullable = true) @Nullable Long usualCents) {}

    // --- Bank files (FR-MON-06) ---

    /**
     * How a CSV's columns are read, each counted from 0: an amount column, or a money-out and a
     * money-in column. Matched by code from the file and saved for files of the same shape.
     *
     * @param header whether the first row is a header
     * @param dateFormat one of the import's {@code dateFormats}
     * @param descriptionColumns joined with spaces, in this order
     * @param negate turns signs round, for a file that shows spending as positive
     */
    public record MoneyCsvMapping(
            boolean header,
            @Min(0) int dateColumn,
            @NotNull String dateFormat,
            @Schema(nullable = true) @Nullable @Min(0) Integer amountColumn,
            @Schema(nullable = true) @Nullable @Min(0) Integer moneyOutColumn,
            @Schema(nullable = true) @Nullable @Min(0) Integer moneyInColumn,
            @NotNull @Size(max = 10) List<@Min(0) Integer> descriptionColumns,
            @Schema(nullable = true) @Nullable @Min(0) Integer balanceColumn,
            boolean negate) {}

    /** A record in a file, cleaned as it would be saved. */
    /**
     * @param categoryId where it would go: by your rules (confirmed) or the starter words (a
     *     suggestion); null when nothing places it, so it waits in To review (FR-MON-05)
     */
    public record MoneyImportRowView(
            LocalDate occurredOn,
            long amountCents,
            @Schema(nullable = true) @Nullable String description,
            boolean duplicate,
            @Schema(nullable = true) @Nullable UUID categoryId,
            boolean categoryConfirmed) {}

    /**
     * A bank file brought in (FR-MON-06): a draft to review, then saved.
     *
     * @param status DRAFT or SAVED
     * @param format CSV, OFX or QIF (QFX reads as OFX)
     * @param accountId the account its records go into; null until one is chosen or matched
     * @param accountMatchedBy CHOSEN, FILE (the file's own account number) or MAPPING (where files of
     *     this shape went last time); null with no account
     * @param headers a CSV's header row; empty with no header or for other formats
     * @param sample a CSV's first rows, with long numbers masked, to check the mapping against
     * @param mapping a CSV's mapping; null for other formats, or when it couldn't be matched
     * @param mappingSaved whether the mapping came from a file of the same shape before
     * @param records the records read; new records plus duplicates
     * @param placedByRules new records your rules place
     * @param suggested new records the starter words suggest a category for, to confirm
     * @param unreadable rows left out because their date or amount couldn't be read
     * @param from the first day in the file
     * @param to the last day in the file
     * @param outCents money out among the new records, as a positive number
     * @param inCents money in among the new records
     * @param statementBalanceCents the balance the file states, saved as a reading (FR-MON-08)
     * @param notes things to know before saving
     * @param rows the records, newest first, at most 2,000; empty once saved and in lists
     * @param changesetId once saved, the changeset that undoes it
     */
    public record MoneyImportView(
            UUID id,
            String status,
            String format,
            @Schema(nullable = true) @Nullable String fileName,
            @Schema(nullable = true) @Nullable UUID accountId,
            @Schema(nullable = true) @Nullable String accountMatchedBy,
            List<String> headers,
            List<List<String>> sample,
            @Schema(nullable = true) @Nullable MoneyCsvMapping mapping,
            List<String> dateFormats,
            boolean mappingSaved,
            int records,
            int newRecords,
            int duplicates,
            int placedByRules,
            int suggested,
            int unreadable,
            @Schema(nullable = true) @Nullable LocalDate from,
            @Schema(nullable = true) @Nullable LocalDate to,
            long outCents,
            long inCents,
            @Schema(nullable = true) @Nullable Long statementBalanceCents,
            @Schema(nullable = true) @Nullable LocalDate statementBalanceOn,
            List<String> notes,
            List<MoneyImportRowView> rows,
            @Schema(nullable = true) @Nullable UUID changesetId) {}

    /** Choose the account, or correct a CSV's mapping. Fields left out stay as they are. */
    public record MoneyImportRequest(
            @Schema(nullable = true) @Nullable UUID accountId,
            @Schema(nullable = true) @Nullable @Valid MoneyCsvMapping mapping) {}

    public record MoneyImportsResponse(List<MoneyImportView> imports) {}

    // --- Rules and review (FR-MON-05) ---

    /**
     * A rule: records whose cleaned description holds the text, within the amount range and in the
     * account when given, go to the category. Tried in order; the first that matches wins.
     *
     * @param minCents the least amount, signed, so money out is negative
     */
    public record MoneyRuleView(
            UUID id,
            int position,
            String matchText,
            @Schema(nullable = true) @Nullable Long minCents,
            @Schema(nullable = true) @Nullable Long maxCents,
            @Schema(nullable = true) @Nullable UUID accountId,
            UUID categoryId) {}

    /**
     * A new rule goes first, so it wins over older ones; reorder to change that.
     *
     * @param applyToPast also place the records already here that match and that you haven't placed
     *     yourself, as one change you can undo (the Always of FR-MON-05)
     */
    public record MoneyRuleRequest(
            @NotBlank @Size(max = 100) String matchText,
            @Schema(nullable = true) @Nullable Long minCents,
            @Schema(nullable = true) @Nullable Long maxCents,
            @Schema(nullable = true) @Nullable UUID accountId,
            @NotNull UUID categoryId,
            @Schema(nullable = true) @Nullable Boolean applyToPast) {}

    /**
     * @param applied records already here that the rule placed
     * @param changesetId undoes those; null when there were none
     */
    public record MoneyRuleResult(
            MoneyRuleView rule,
            int applied,
            @Schema(nullable = true) @Nullable UUID changesetId) {}

    public record MoneyRulesResponse(List<MoneyRuleView> rules) {}

    /** Every one of your rules, in the order to try them. */
    public record MoneyRuleOrderRequest(
            @NotNull @Size(max = 1000) List<UUID> ids) {}

    /**
     * Place many records in one category, confirm the categories they have, or delete them, as one
     * change you can undo. Exactly one of categoryId, confirm and delete.
     *
     * @param confirm confirms each record's own category, as it is; a record with none is left out
     */
    public record MoneyBatchRequest(
            @NotNull @Size(min = 1, max = 2000) List<UUID> ids,
            @Schema(nullable = true) @Nullable UUID categoryId,
            @Schema(nullable = true) @Nullable Boolean confirm,
            @Schema(nullable = true) @Nullable Boolean delete) {}

    public record MoneyBatchResponse(
            int changed, @Schema(nullable = true) @Nullable UUID changesetId) {}

    // --- Budgets (FR-MON-11) ---

    /**
     * One limit in a budget.
     *
     * @param categoryId a spending category, counted with its children; null for everything else,
     *     the spending no other limit counts
     */
    public record MoneyBudgetLimitView(
            @Schema(nullable = true) @Nullable UUID categoryId,
            @Min(1) @Max(100_000_000_000L) long limitCents) {}

    /**
     * A budget: one goal, at most the sum of its limits, each week or money month. It goes in the
     * section with your other goals and counts once toward how many goals you keep.
     *
     * @param cadence MONTHLY (the default) or WEEKLY
     */
    public record MoneyBudgetRequest(
            @NotNull UUID sectionId,
            @NotBlank @Size(max = 100) String name,
            @Schema(nullable = true) @Nullable TargetCadence cadence,
            @NotNull @Size(min = 1, max = 50) List<@Valid MoneyBudgetLimitView> limits) {}

    /** A budget's limits, all of them, in the order to show them. */
    public record MoneyBudgetLimitsRequest(
            @NotNull @Size(min = 1, max = 50) List<@Valid MoneyBudgetLimitView> limits) {}

    /**
     * @param targetId the budget's goal, which Goals judges and shows with a line for each limit
     * @param metric what the goal reads; {@code <metric>.<n>} reads the n-th limit, from 0
     * @param totalCents the sum of the limits: the goal's target
     */
    public record MoneyBudgetView(
            UUID id, UUID targetId, String metric, List<MoneyBudgetLimitView> limits, long totalCents) {}

    public record MoneyBudgetsResponse(List<MoneyBudgetView> budgets) {}

    /** @param placed how many records the coach suggested a category for (FR-MON-05) */
    public record MoneySuggestionsResponse(int placed) {}
}
