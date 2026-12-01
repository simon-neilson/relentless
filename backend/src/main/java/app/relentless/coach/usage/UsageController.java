package app.relentless.coach.usage;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.YearMonth;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/usage")
@Tag(name = "Usage", description = "AI spend by task, and the monthly budget (FR-SET-04, FR-AI-05)")
class UsageController {

    private final BudgetService budget;

    UsageController(BudgetService budget) {
        this.budget = budget;
    }

    @GetMapping
    @Operation(
            operationId = "getUsage",
            summary = "A month of AI use, or all of it, by task",
            description = "Calls, average latency, estimated cost, escalations and reused estimates for each task,"
                    + " where this month's budget stands, and the month-by-month history.")
    UsageApi.UsageResponse get(
            CurrentUser user,
            @Parameter(description = "The month as yyyy-MM, in your timezone; this month if left out")
                    @RequestParam(required = false)
                    YearMonth month,
            @Parameter(description = "Every call kept, rather than one month") @RequestParam(defaultValue = "false")
                    boolean allTime) {
        return budget.usage(user.id(), month, allTime);
    }
}
