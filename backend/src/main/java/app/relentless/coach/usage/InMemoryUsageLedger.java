package app.relentless.coach.usage;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;

/**
 * A stand-in for M4's usage ledger, holding calls in memory.
 *
 * <p>It forgets everything on restart, and each Cloud Run instance has its own, so until M4's ledger
 * lands the budget only counts calls since the instance started. It's here so the budget and usage
 * screen work end to end in the meantime; it goes when {@code app.relentless.ai.usage.UsageLedger}
 * is on {@code main}.
 */
// INTEGRATION(M4): delete this class once app.relentless.ai.usage.UsageLedger (M4 PR #46) is on main;
// BudgetService then reads M4's ledger, and M4's AgentLoop records every call.
@Component
class InMemoryUsageLedger implements UsageLedger, UsageRecorder {

    private record Call(UsageRecord record, BigDecimal costAud) {}

    private final Map<UUID, List<Call>> calls = new ConcurrentHashMap<>();
    private final ModelPrices prices;
    private final Clock clock;

    InMemoryUsageLedger(ModelPrices prices, Clock clock) {
        this.prices = prices;
        this.clock = clock;
    }

    @Override
    public BigDecimal record(UUID userId, UsageRecord record) {
        BigDecimal cost = prices.costAud(record.model(), record.tokens());
        calls.computeIfAbsent(userId, id -> new CopyOnWriteArrayList<>()).add(new Call(record, cost));
        return cost;
    }

    @Override
    public BigDecimal monthToDateAud(UUID userId, ZoneId zone) {
        YearMonth month = YearMonth.now(clock.withZone(zone));
        return between(
                        userId,
                        month.atDay(1).atStartOfDay(zone).toInstant(),
                        month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant())
                .stream()
                .map(Call::costAud)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Override
    public List<TaskUsage> byTask(UUID userId, Instant from, Instant to) {
        Map<String, List<Call>> grouped = new LinkedHashMap<>();
        for (Call call : between(userId, from, to)) {
            grouped.computeIfAbsent(call.record().task(), task -> new ArrayList<>())
                    .add(call);
        }
        List<TaskUsage> result = new ArrayList<>();
        grouped.forEach((task, taskCalls) -> result.add(new TaskUsage(
                task,
                taskCalls.size(),
                taskCalls.stream()
                                .mapToLong(c -> c.record().latency().toMillis())
                                .sum()
                        / taskCalls.size(),
                taskCalls.stream()
                        .map(Call::costAud)
                        .reduce(BigDecimal.ZERO, BigDecimal::add)
                        .setScale(6, RoundingMode.HALF_UP),
                taskCalls.stream().filter(c -> c.record().escalated()).count(),
                taskCalls.stream().filter(c -> c.record().estimateReused()).count())));
        return result;
    }

    private List<Call> between(UUID userId, Instant from, Instant to) {
        return calls.getOrDefault(userId, List.of()).stream()
                .filter(call ->
                        !call.record().at().isBefore(from) && call.record().at().isBefore(to))
                .toList();
    }
}
