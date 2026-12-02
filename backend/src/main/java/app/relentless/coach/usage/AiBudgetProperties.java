package app.relentless.coach.usage;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The operator's limits on AI spend ({@code relentless.ai-budget}, SPEC §6.8).
 *
 * <p>Each user sets their own monthly budget (FR-SET-04), but whoever runs the server pays for the
 * AI. The ceiling caps every user's budget, whatever they set, so one account can't run up the
 * bill. It's in A$, like the budget.
 *
 * @param ceilingAud the most any user's monthly budget can be; unset leaves budgets as each user
 *     sets them
 */
@ConfigurationProperties("relentless.ai-budget")
public record AiBudgetProperties(BigDecimal ceilingAud) {

    public AiBudgetProperties {
        if (ceilingAud != null && ceilingAud.signum() < 0) {
            throw new IllegalArgumentException("relentless.ai-budget.ceiling-aud can't be negative");
        }
    }

    /** The budget that applies: the user's own, capped at the ceiling. */
    BigDecimal cap(BigDecimal usersBudget) {
        return ceilingAud == null || usersBudget.compareTo(ceilingAud) <= 0 ? usersBudget : ceilingAud;
    }
}
