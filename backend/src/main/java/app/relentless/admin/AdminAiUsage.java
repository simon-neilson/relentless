package app.relentless.admin;

import app.relentless.admin.AdminApi.AdminAiFigures;
import app.relentless.admin.AdminApi.AdminAiGroup;
import app.relentless.admin.AdminApi.AdminAiUsageResponse;
import app.relentless.admin.AdminApi.AdminOwnAiProvider;
import app.relentless.ai.PersonalAi;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.engagement.FunctionRegistry;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.user.ProfileService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI use across every account (FR-ADM-09), read through {@code admin_ai_calls}, which only an admin
 * can call and which returns no ids and no text.
 */
@Service
class AdminAiUsage {

    /** The longest period one request covers: the ledger keeps 24 months (SPEC §9.5). */
    static final long MAX_DAYS = 731;

    static final int DEFAULT_DAYS = 28;

    /** The key for calls whose agent no function claims. */
    static final String UNASSIGNED = "unassigned";

    private static final BigDecimal DAYS_PER_MONTH = new BigDecimal("30.4375");

    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final ProfileService profiles;
    private final AuditService audit;
    private final FunctionRegistry functions;
    private final Clock clock;
    private final ObjectProvider<PersonalAi> personal;

    AdminAiUsage(
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            ProfileService profiles,
            AuditService audit,
            FunctionRegistry functions,
            Clock clock,
            ObjectProvider<PersonalAi> personal) {
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.profiles = profiles;
        this.audit = audit;
        this.functions = functions;
        this.clock = clock;
        this.personal = personal;
    }

    /** A provider's name for people, such as "OpenAI", from its id. */
    String providerLabel(String provider) {
        PersonalAi own = personal.getIfAvailable();
        return own == null ? provider : own.providerLabel(provider);
    }

    /** What AI calls can be grouped by. */
    enum Dimension {
        FUNCTION(Call::functionKey),
        AGENT(Call::task),
        MODEL(Call::model),
        PERSON(Call::personKey),
        DAY(c -> c.day().toString());

        private final Function<Call, String> key;

        Dimension(Function<Call, String> key) {
            this.key = key;
        }

        static Dimension parse(String value) {
            try {
                return valueOf(value.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                throw Problems.badRequest("Group by function, agent, model, person or day");
            }
        }

        String lower() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** One AI call as the database function returns it. */
    record Call(
            long memberNo,
            boolean isCaller,
            LocalDate day,
            @Nullable String function,
            String task,
            String model,
            long inputTokens,
            long outputTokens,
            long cacheReadTokens,
            long cacheWriteTokens,
            BigDecimal costAud,
            long latencyMs,
            boolean escalated,
            boolean refused,
            long estimatesReused) {

        String functionKey() {
            return function == null ? UNASSIGNED : function;
        }

        String personKey() {
            return isCaller ? "you" : "member-" + memberNo;
        }

        /** It ran on the person's own AI, recorded as {@code own:<provider>/<model>}. */
        boolean ownAi() {
            return model.startsWith(PersonalAi.LEDGER_PREFIX);
        }

        String ownAiProvider() {
            String rest = model.substring(PersonalAi.LEDGER_PREFIX.length());
            int slash = rest.indexOf('/');
            return slash < 0 ? rest : rest.substring(0, slash);
        }
    }

    @Transactional
    public AdminAiUsageResponse usage(
            UUID adminId, @Nullable LocalDate from, @Nullable LocalDate to, Dimension by, @Nullable Dimension then) {
        rowLevelSecurity.bindUser(adminId);
        ZoneId zone = ZoneId.of(profiles.get(adminId).timezone());
        LocalDate last = to != null ? to : LocalDate.now(clock.withZone(zone));
        LocalDate first = from != null ? from : last.minusDays(DEFAULT_DAYS - 1L);
        long days = ChronoUnit.DAYS.between(first, last) + 1;
        if (days < 1 || days > MAX_DAYS) {
            throw Problems.badRequest("The period runs forwards and covers at most " + MAX_DAYS + " days");
        }

        List<Call> all = calls(
                first.atStartOfDay(zone).toInstant(),
                last.plusDays(1).atStartOfDay(zone).toInstant());
        // Calls on people's own AI are shown apart, by provider (SPEC FR-OWN-09).
        List<Call> calls = all.stream().filter(c -> !c.ownAi()).toList();
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_VIEWED, "admin_view", "ai");

        long people = calls.stream().map(Call::personKey).distinct().count();
        BigDecimal total = calls.stream().map(Call::costAud).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal perPersonMonth = people == 0
                ? BigDecimal.ZERO
                : total.multiply(DAYS_PER_MONTH).divide(BigDecimal.valueOf(people * days), 2, RoundingMode.HALF_UP);
        return new AdminAiUsageResponse(
                first,
                last,
                by.lower(),
                then == null ? null : then.lower(),
                figures(calls),
                (int) people,
                perPersonMonth,
                groups(calls, by, then),
                ownAi(all),
                demoUse(
                        first.atStartOfDay(zone).toInstant(),
                        last.plusDays(1).atStartOfDay(zone).toInstant()));
    }

    /** Calls on people's own AI, by provider, busiest first. */
    List<AdminOwnAiProvider> ownAi(List<Call> calls) {
        Map<String, List<Call>> byProvider = new LinkedHashMap<>();
        for (Call call : calls) {
            if (call.ownAi()) {
                byProvider
                        .computeIfAbsent(call.ownAiProvider(), k -> new ArrayList<>())
                        .add(call);
            }
        }
        List<AdminOwnAiProvider> out = new ArrayList<>();
        byProvider.forEach((provider, members) -> out.add(new AdminOwnAiProvider(
                provider,
                providerLabel(provider),
                (int) members.stream().map(Call::personKey).distinct().count(),
                members.size(),
                members.stream().mapToLong(Call::inputTokens).sum(),
                members.stream().mapToLong(Call::outputTokens).sum())));
        out.sort(Comparator.comparingLong(AdminOwnAiProvider::calls).reversed().thenComparing(AdminOwnAiProvider::key));
        return out;
    }

    /** What the demo accounts' AI cost in [from, to), as one figure (FR-ADM-14). */
    AdminApi.AdminAiDemoUse demoUse(Instant from, Instant to) {
        Object[] row = (Object[]) entityManager
                .createNativeQuery("select * from admin_demo_ai(:from, :to)")
                .setParameter("from", Timestamp.from(from))
                .setParameter("to", Timestamp.from(to))
                .getSingleResult();
        return new AdminApi.AdminAiDemoUse(
                ((Number) row[0]).longValue(), ((BigDecimal) row[1]).setScale(2, RoundingMode.HALF_UP));
    }

    List<Call> calls(Instant from, Instant to) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery("select * from admin_ai_calls(:from, :to)")
                .setParameter("from", Timestamp.from(from))
                .setParameter("to", Timestamp.from(to))
                .getResultList();
        List<Call> calls = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            calls.add(new Call(
                    ((Number) r[0]).longValue(),
                    (Boolean) r[1],
                    toDate(r[2]),
                    (String) r[3],
                    (String) r[4],
                    (String) r[5],
                    ((Number) r[6]).longValue(),
                    ((Number) r[7]).longValue(),
                    ((Number) r[8]).longValue(),
                    ((Number) r[9]).longValue(),
                    (BigDecimal) r[10],
                    ((Number) r[11]).longValue(),
                    (Boolean) r[12],
                    (Boolean) r[13],
                    ((Number) r[14]).longValue()));
        }
        return calls;
    }

    private static LocalDate toDate(Object value) {
        return value instanceof Date date ? date.toLocalDate() : (LocalDate) value;
    }

    private List<AdminAiGroup> groups(List<Call> calls, Dimension by, @Nullable Dimension then) {
        Map<String, List<Call>> grouped = new LinkedHashMap<>();
        for (Call call : calls) {
            grouped.computeIfAbsent(by.key.apply(call), k -> new ArrayList<>()).add(call);
        }
        List<AdminAiGroup> groups = new ArrayList<>();
        grouped.forEach((key, members) -> groups.add(new AdminAiGroup(
                key,
                label(by, key),
                figures(members),
                then == null || then == by ? List.of() : groups(members, then, null))));
        Comparator<AdminAiGroup> order = by == Dimension.DAY
                ? Comparator.comparing(AdminAiGroup::key)
                : Comparator.comparing((AdminAiGroup g) -> g.figures().costAud())
                        .reversed()
                        .thenComparing(AdminAiGroup::key);
        groups.sort(order);
        return groups;
    }

    static AdminAiFigures figures(List<Call> calls) {
        long n = calls.size();
        BigDecimal cost = calls.stream().map(Call::costAud).reduce(BigDecimal.ZERO, BigDecimal::add);
        long[] latencies = calls.stream().mapToLong(Call::latencyMs).sorted().toArray();
        long mean = n == 0 ? 0 : Math.round((double) Arrays.stream(latencies).sum() / n);
        long p95 = n == 0 ? 0 : latencies[(int) Math.ceil(0.95 * n) - 1];
        return new AdminAiFigures(
                n,
                calls.stream().mapToLong(Call::inputTokens).sum(),
                calls.stream().mapToLong(Call::outputTokens).sum(),
                calls.stream().mapToLong(Call::cacheReadTokens).sum(),
                calls.stream().mapToLong(Call::cacheWriteTokens).sum(),
                cost.setScale(2, RoundingMode.HALF_UP),
                n == 0 ? BigDecimal.ZERO : cost.divide(BigDecimal.valueOf(n), 4, RoundingMode.HALF_UP),
                mean,
                p95,
                calls.stream().filter(Call::escalated).count(),
                calls.stream().filter(Call::refused).count(),
                calls.stream().mapToLong(Call::estimatesReused).sum());
    }

    private String label(Dimension by, String key) {
        return switch (by) {
            case PERSON -> key.equals("you") ? "You" : "Member " + key.substring("member-".length());
            case FUNCTION ->
                functions.find(key).map(FunctionRegistry.AppFunction::label).orElse("Unassigned");
            default -> key;
        };
    }
}
