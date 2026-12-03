package app.relentless.ai.usage;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The most a test or development run may spend on the real Claude API (TEST-STRATEGY §4.4): evals,
 * the recorder and any live run outside prod stop once the usage ledger has recorded this much
 * since the app started, and print what was spent.
 *
 * <p>Set with {@code relentless.test.max-spend} (A$). Every non-prod profile sets it; prod never
 * does, and refuses to start if it's set, because a cap there would stop every user's AI.
 */
@Component
public final class RunSpendCap {

    private final BigDecimal max;
    private final AtomicReference<BigDecimal> spent = new AtomicReference<>(BigDecimal.ZERO);

    RunSpendCap(@Value("${relentless.test.max-spend:}") String max, Environment environment) {
        this.max = max == null || max.isBlank() ? null : new BigDecimal(max.strip());
        if (this.max != null && Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            throw new IllegalStateException(
                    "relentless.test.max-spend is set, but prod has no run cap. Remove the setting.");
        }
    }

    /** No cap, as in prod; for unit tests that build their own. */
    public static RunSpendCap none() {
        return new RunSpendCap("", new org.springframework.core.env.StandardEnvironment());
    }

    /** Adds a call's estimated cost, as the ledger records it. */
    void add(BigDecimal costAud) {
        if (costAud != null) {
            spent.accumulateAndGet(costAud, BigDecimal::add);
        }
    }

    /** What this run has spent on Claude so far, in A$. */
    public BigDecimal spent() {
        return spent.get();
    }

    /** True once the run has spent its cap; always false without one. */
    public boolean reached() {
        return max != null && spent.get().compareTo(max) >= 0;
    }

    /** Throws before a paid call once the cap is reached, so a run can't spend more. */
    public void check() {
        if (reached()) {
            throw new Reached(max, spent.get());
        }
    }

    /** The run has spent its cap. */
    public static final class Reached extends IllegalStateException {
        Reached(BigDecimal max, BigDecimal spent) {
            super("This run has spent A$" + spent.setScale(4, java.math.RoundingMode.HALF_UP)
                    + " on Claude, its cap of A$" + max
                    + " (relentless.test.max-spend). Stopped before calling Claude again.");
        }
    }
}
