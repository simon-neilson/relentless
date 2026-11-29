package app.relentless.ai.usage;

import java.math.BigDecimal;

/** One task's use of Claude over a period (FR-AI-05). */
public record TaskUsage(
        String task, long calls, long avgLatencyMs, BigDecimal costAud, long escalations, long estimatesReused) {}
