package app.relentless.training;

import app.relentless.ai.AiCall;
import app.relentless.ai.AiGateway;
import app.relentless.ai.AiSettingsService;
import app.relentless.ai.BudgetGuard;
import app.relentless.ai.ContextSource;
import app.relentless.ai.PersonalAi;
import app.relentless.ai.TaskSettings;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import app.relentless.common.crypto.KeyUnlock;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.settings.SettingsService;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The coach's estimate of a finished gym session's burn (FR-TRN-14, SPEC §5.6), as the
 * person's original coach did it: from what was actually done (exercises, sets, reps, loads and
 * set times), their bodyweight, and their context sections, which say how to estimate activity
 * burn and give caveats such as medication (FR-ACT-01). The coach gives the session's whole burn,
 * resting metabolism included, and that whole figure goes into the day's active burn: nothing is
 * taken off for the resting burn over its minutes, which the day counts too (1 Dec 2026, the
 * overlap is accepted). The larger of that and what any device measured counts, so a session logged
 * afterwards, with a duration of a few minutes, still gets a realistic burn.
 *
 * <p>It runs under the {@code session_burn} task's settings (FR-AI-01), through the AI core's
 * gateway, after the AI-processing consent and the budget check (FR-SET-04), with each call in the
 * usage ledger (§6.8). The phone asks for it after finishing a session and when it opens, so the
 * call runs inside a request. Until it's made, or when the AI is off, the session keeps its
 * stand-in from its length. Nothing about the session goes in the logs.
 *
 * <p>Similar sessions don't ask again (D14, P9): a session with the same exercises as one the coach
 * estimated, whatever the number of sets, read with the same context and a bodyweight within 2 kg,
 * takes that burn scaled up or down by volume, if its volume is within 0.67 to 1.5 times the
 * earlier one's.
 * Only the coach's own estimates are reused, never scaled ones, so figures don't drift. A session
 * asked for again whose sets haven't changed since its own estimate keeps it.
 */
@Component
public class SessionBurns {

    /** The AI task the estimates belong to. */
    public static final String TASK = "session_burn";

    /** Sessions estimated in one request. */
    static final int PER_REQUEST = 10;

    /** Estimates made at once. */
    static final int PARALLEL = 4;

    /** The largest burn taken for one session; anything above is treated as a bad answer. */
    static final int MAX_KCAL = 3000;

    static final int MAX_BASIS = 500;

    private static final Logger log = LoggerFactory.getLogger(SessionBurns.class);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH);

    static final String SYSTEM = """
            You're the person's health coach. Estimate the total energy, in kcal, they burned during \
            one gym session, so it can go into their daily energy balance. Total means everything \
            burned from the first set to the last: the working sets, the warm-ups, the rests between \
            sets, moving between stations, and their resting metabolism over that time. The whole \
            figure goes into their day's burn.

            Work from what was actually done: each exercise, its sets, reps and loads, the muscles \
            and how much of the body each movement uses (a squat or deadlift costs far more than a \
            curl), the rest between sets and how long the session took. Take their bodyweight and \
            build into account. For their resting metabolism, use the basal metabolic rate in their \
            context if it gives one, otherwise estimate it from their bodyweight. Their context \
            sections are their own rules: where they say how to estimate activity burn, or give \
            caveats such as medication or a condition, follow them.

            The logged start and end times can be wrong. A session is sometimes entered afterwards \
            or moved to another day, so it can look as if it took only a few minutes. When the \
            logged time is implausibly short for the work done, estimate the real training time from \
            the number of sets, the planned rest between them and a typical pace, and say so in the \
            basis.

            When a rate from one of their devices is given for sessions like this one, use it to \
            calibrate, not as a rule. Give realistic whole numbers.""";

    private final WorkoutCalories calories;
    private final WorkoutOverview overview;
    private final WorkoutSessionRepository sessions;
    private final UserCalendar calendar;
    private final Bodyweights bodyweights;
    private final SettingsService userSettings;
    private final ContextSource context;
    private final ConsentService consents;
    private final AiGateway gateway;
    private final AiSettingsService settings;
    private final ObjectProvider<BudgetGuard> budget;
    private final UsageLedger ledger;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;
    private final SessionEnergy energy;

    /** People with estimates under way here, so the app opening twice doesn't ask twice. */
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();

    SessionBurns(
            WorkoutCalories calories,
            WorkoutOverview overview,
            WorkoutSessionRepository sessions,
            UserCalendar calendar,
            Bodyweights bodyweights,
            SettingsService userSettings,
            ContextSource context,
            ConsentService consents,
            AiGateway gateway,
            AiSettingsService settings,
            ObjectProvider<BudgetGuard> budget,
            UsageLedger ledger,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json,
            SessionEnergy energy) {
        this.calories = calories;
        this.overview = overview;
        this.sessions = sessions;
        this.calendar = calendar;
        this.bodyweights = bodyweights;
        this.userSettings = userSettings;
        this.context = context;
        this.consents = consents;
        this.gateway = gateway;
        this.settings = settings;
        this.budget = budget;
        this.ledger = ledger;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
        this.energy = energy;
    }

    /** How many finished sessions wait for the coach's estimate. */
    public int pendingCount(UUID userId) {
        return inTransaction(userId, () -> pending(userId)).size();
    }

    /** Finished sessions waiting for an estimate, newest first: only those whose type burns energy. */
    private List<UUID> pending(UUID userId) {
        return energy.burning(userId, sessions.findPendingBurns(userId));
    }

    /**
     * Estimates the burn of the finished sessions that don't have the coach's estimate yet, or
     * whose sets changed since, newest first, up to {@link #PER_REQUEST}.
     */
    public WorkoutApi.SessionBurnsResponse estimatePending(UUID userId) {
        List<UUID> pending = inTransaction(userId, () -> pending(userId));
        if (pending.isEmpty() || !running.add(userId)) {
            return new WorkoutApi.SessionBurnsResponse(0, pending.size());
        }
        try {
            TaskSettings task = inTransaction(userId, () -> settings.settings(userId, TASK));
            if (task == null
                    || !task.enabled()
                    || !inTransaction(userId, () -> consents.isCurrent(userId, ConsentKind.AI_PROCESSING))) {
                return new WorkoutApi.SessionBurnsResponse(0, pending.size());
            }
            try {
                budget.ifAvailable(guard -> guard.check(userId));
            } catch (ErrorResponseException e) {
                log.info("Session burns skipped: AI is paused");
                return new WorkoutApi.SessionBurnsResponse(0, pending.size());
            }
            List<UUID> batch = pending.subList(0, Math.min(PER_REQUEST, pending.size()));
            // The oldest session of each name goes first, so the others can reuse its estimate (D14).
            List<List<UUID>> rounds = rounds(inTransaction(userId, () -> sessions.findByUserIdAndIdIn(userId, batch)));
            int estimated = 0;
            for (List<UUID> round : rounds) {
                estimated += run(userId, task, round);
            }
            return new WorkoutApi.SessionBurnsResponse(estimated, pending.size() - estimated);
        } finally {
            running.remove(userId);
        }
    }

    /**
     * Two rounds: the oldest session of each name, then the rest, which can then reuse an estimate
     * made in the first.
     */
    static List<List<UUID>> rounds(List<WorkoutSession> batch) {
        Map<String, WorkoutSession> leaders = new LinkedHashMap<>();
        for (WorkoutSession s : batch.stream()
                .sorted(Comparator.comparing(WorkoutSession::getStartedAt))
                .toList()) {
            leaders.putIfAbsent(ExerciseService.normal(s.getName()), s);
        }
        List<UUID> first = leaders.values().stream().map(WorkoutSession::getId).toList();
        List<UUID> rest = batch.stream()
                .map(WorkoutSession::getId)
                .filter(id -> !first.contains(id))
                .toList();
        return rest.isEmpty() ? List.of(first) : List.of(first, rest);
    }

    /** Estimates the sessions, a few at a time, and counts those done. */
    private int run(UUID userId, TaskSettings task, List<UUID> ids) {
        int estimated = 0;
        try (ExecutorService pool =
                Executors.newFixedThreadPool(PARALLEL, Thread.ofVirtual().factory())) {
            List<Future<Boolean>> results = new ArrayList<>();
            for (UUID id : ids) {
                results.add(pool.submit(KeyUnlock.carry(() -> estimate(userId, task, id))));
            }
            for (Future<Boolean> result : results) {
                try {
                    if (Boolean.TRUE.equals(result.get())) {
                        estimated++;
                    }
                } catch (ExecutionException e) {
                    log.warn("Session burn failed: {}", e.getCause().getClass().getSimpleName());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        return estimated;
    }

    /**
     * One session's burn, saved: reused from an earlier estimate when the session matches one
     * (D14), otherwise asked of the coach. False if it couldn't be made.
     */
    boolean estimate(UUID userId, TaskSettings task, UUID sessionId) {
        Optional<Prepared> prepared = inTransaction(userId, () -> prepare(userId, task, sessionId));
        if (prepared.isEmpty()) {
            return false;
        }
        BurnFingerprint made = prepared.get().fingerprint();
        if (inTransaction(userId, () -> keep(userId, sessionId, made) || reuse(userId, sessionId, made))) {
            return true;
        }
        MessageCreateParams structured = MessageCreateParams.builder()
                .model(task.model())
                .maxTokens(task.maxOutputTokens())
                .system(SYSTEM)
                .addUserMessage(prepared.get().prompt())
                .outputConfig(BurnEstimate.class)
                .build()
                .rawParams();
        MessageCreateParams params = structured.toBuilder()
                .outputConfig(structured.outputConfig().orElseThrow().toBuilder()
                        .effort(OutputConfig.Effort.of(task.effort()))
                        .build())
                .build();
        Message reply;
        long started = System.nanoTime();
        try {
            reply = gateway.create(new AiCall(userId, task.task()), params, Duration.ofSeconds(task.timeoutSeconds()));
        } catch (AnthropicException | IllegalStateException e) {
            log.warn("Session burn failed: {}", e.getClass().getSimpleName());
            return false;
        }
        StopReason stopped = reply.stopReason().orElse(StopReason.END_TURN);
        inTransaction(userId, () -> {
            ledger.record(new UsageRecord(
                    userId,
                    TASK,
                    PersonalAi.recordedModel(task.model(), reply),
                    null,
                    reply.usage().inputTokens(),
                    reply.usage().outputTokens(),
                    reply.usage().cacheReadInputTokens().orElse(0L),
                    reply.usage().cacheCreationInputTokens().orElse(0L),
                    (System.nanoTime() - started) / 1_000_000,
                    false,
                    0,
                    stopped.equals(StopReason.END_TURN) ? null : stopped.asString()));
            return null;
        });
        if (!stopped.equals(StopReason.END_TURN)) {
            log.warn("Session burn stopped early: {}", stopped.asString());
            return false;
        }
        String text = reply.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        BurnEstimate answer;
        try {
            answer = json.readValue(text, BurnEstimate.class);
        } catch (JacksonException e) {
            log.warn("Session burn wasn't the JSON asked for");
            return false;
        }
        if (answer == null || answer.totalKcal() <= 0 || answer.totalKcal() > MAX_KCAL) {
            log.warn("Session burn was out of range");
            return false;
        }
        calories.saveCoachBurn(
                userId,
                sessionId,
                answer.totalKcal(),
                answer.totalKcal(),
                basis(totalLine(answer.totalKcal(), answer.minutesAssumed()) + " "
                        + (answer.basis() == null ? "" : answer.basis().strip())),
                made,
                null);
        return true;
    }

    /**
     * Keeps the session's own estimate when what it was made from hasn't changed (the same exercises,
     * volume, context and bodyweight): it was asked for again only because how burns count changed,
     * or an edit left the session as it was. False otherwise.
     */
    private boolean keep(UUID userId, UUID sessionId, BurnFingerprint made) {
        Optional<WorkoutSession> found = sessions.findByIdAndUserId(sessionId, userId);
        if (found.isEmpty()) {
            return false;
        }
        WorkoutSession session = found.get();
        Integer total = session.getCoachTotalKcal();
        if (total == null || !made.sameAs(session.coachKcalFingerprint())) {
            return false;
        }
        calories.saveCoachBurn(
                userId, sessionId, total, total, session.getCoachKcalBasis(), made, session.getCoachKcalFrom());
        return true;
    }

    /**
     * Saves the burn of the newest earlier session the coach estimated that matches this one (same
     * exercises and sets, context and bodyweight, volume within range), scaled by volume. False if
     * none matches.
     */
    private boolean reuse(UUID userId, UUID sessionId, BurnFingerprint made) {
        if (made.signature().isEmpty()) {
            return false;
        }
        for (WorkoutSession earlier : sessions.findBurnReferences(userId, sessionId)) {
            BurnFingerprint was = earlier.coachKcalFingerprint();
            if (was == null || !made.matches(was)) {
                continue;
            }
            int total = made.scale(earlier.getCoachTotalKcal(), was);
            String basis = total + " kcal in total. Scaled from your coach's estimate for "
                    + earlier.getName() + " on " + DAY.format(earlier.getOccurredOn()) + " ("
                    + earlier.getCoachTotalKcal() + " kcal in total at " + kg(was.volume())
                    + " kg) by this session's volume of " + kg(made.volume()) + " kg.";
            calories.saveCoachBurn(userId, sessionId, total, total, basis(basis), made, earlier.getId());
            // Counted as a call saved, for the usage screen's cache figures (FR-AI-05).
            ledger.recordReuse(userId, TASK);
            return true;
        }
        return false;
    }

    /** What the coach would be told, and what the estimate would be made from. */
    record Prepared(String prompt, BurnFingerprint fingerprint) {}

    /** What the coach is told about the session; empty if it's gone or not finished. */
    Optional<Prepared> prepare(UUID userId, TaskSettings task, UUID sessionId) {
        Optional<WorkoutSession> found =
                sessions.findByIdAndUserId(sessionId, userId).filter(WorkoutSession::isFinished);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        WorkoutSession session = found.get();
        WorkoutApi.WorkoutView view = overview.view(userId, session);
        ZoneId zone = calendar.zone(userId);
        StringBuilder out = new StringBuilder();
        for (ContextSource.ContextBlock block :
                context.sectionsFor(userId, task.task(), task.contextScope(), session.getOccurredOn())) {
            if (out.isEmpty()) {
                out.append("<context>\n");
            }
            out.append("## ")
                    .append(escape(block.title()))
                    .append('\n')
                    .append(escape(block.bodyMd().strip()))
                    .append("\n\n");
        }
        if (!out.isEmpty()) {
            out.append("</context>\n\n");
        }
        String contextHash = BurnFingerprint.hash(out.toString());
        long minutes =
                Duration.between(session.getStartedAt(), session.getEndedAt()).toMinutes();
        out.append("<session>\n").append("Session: ").append(escape(session.getName()));
        if (session.getWeekNo() != null) {
            out.append(", week ").append(session.getWeekNo());
        }
        out.append("\nDate: ")
                .append(session.getOccurredOn())
                .append("\nLogged: ")
                .append(TIME.format(session.getStartedAt().atZone(zone)))
                .append(" to ")
                .append(TIME.format(session.getEndedAt().atZone(zone)))
                .append(" (")
                .append(minutes)
                .append(" min)")
                .append("\nSets done: ")
                .append(view.setsDone())
                .append("\nVolume: ")
                .append(plain(view.volume()))
                .append(" kg");
        String bodyweightSource =
                userSettings.value(userId, "training.bodyweightSource").stringValue();
        BigDecimal bodyweight = bodyweights
                .on(userId, session.getOccurredOn(), bodyweightSource)
                .map(TrainingMaths::kg)
                .orElse(null);
        if (bodyweight != null) {
            out.append("\nBodyweight: ").append(plain(bodyweight)).append(" kg");
        }
        BigDecimal rate = calories.learnedRate(userId, session);
        if (rate != null) {
            out.append("\nTheir device's rate for sessions like this: ")
                    .append(plain(rate.setScale(1, java.math.RoundingMode.HALF_EVEN)))
                    .append(" active kcal per minute");
        }
        out.append("\n\nExercises, in order:\n");
        for (WorkoutApi.ExerciseView e : view.exercises()) {
            List<WorkoutApi.SetView> done =
                    e.sets().stream().filter(WorkoutApi.SetView::done).toList();
            if (done.isEmpty()) {
                continue;
            }
            out.append("- ")
                    .append(escape(e.name()))
                    .append(" (")
                    .append(e.equipment().name().toLowerCase(java.util.Locale.ROOT));
            if (!e.muscles().isEmpty()) {
                out.append("; ").append(escape(String.join(", ", e.muscles())));
            }
            out.append("; planned rest ").append(e.restSeconds()).append(" s)\n");
            for (WorkoutApi.SetView set : done) {
                out.append("  - ")
                        .append(set.kind() == null ? "set" : set.kind().name().toLowerCase(java.util.Locale.ROOT))
                        .append(' ')
                        .append(set.setNo())
                        .append(": ")
                        .append(quantities(e, set));
                if (set.completedAt() != null) {
                    out.append(" at ").append(TIME.format(set.completedAt().atZone(zone)));
                }
                out.append('\n');
            }
        }
        out.append("</session>");
        String signature = BurnFingerprint.signature(view.exercises().stream()
                .map(e -> new BurnFingerprint.Done(e.exerciseId(), (int) e.sets().stream()
                        .filter(set ->
                                set.done() && (set.kind() == null || set.kind().counts()))
                        .count()))
                .toList());
        BigDecimal kgBodyweight = bodyweight == null ? null : bodyweight.setScale(1, java.math.RoundingMode.HALF_EVEN);
        return Optional.of(
                new Prepared(out.toString(), new BurnFingerprint(signature, contextHash, kgBodyweight, view.volume())));
    }

    /** "480 kcal in total over about 55 min." */
    static String totalLine(int total, int minutes) {
        return total + " kcal in total" + (minutes > 0 ? " over about " + minutes + " min" : "") + ".";
    }

    private static String basis(String basis) {
        if (basis == null) {
            return null;
        }
        String clean = basis.strip();
        return clean.length() <= MAX_BASIS ? clean : clean.substring(0, MAX_BASIS - 1) + "…";
    }

    /**
     * The person's own text, escaped so it can't close the tags that mark it as data (SPEC §6.7).
     */
    /** What a set recorded, in a few words (FR-TRN-40): "60 kg × 8", "45 s", "400 m in 95 s". */
    static String quantities(WorkoutApi.ExerciseView exercise, WorkoutApi.SetView set) {
        List<String> parts = new ArrayList<>();
        if (exercise.records().contains(app.relentless.sessions.SessionCatalog.SetRecord.WEIGHT)
                || exercise.records().contains(app.relentless.sessions.SessionCatalog.SetRecord.REPS)) {
            parts.add((set.loadCounted() == null ? "bodyweight" : plain(set.loadCounted()) + " kg") + " × "
                    + (set.reps() == null ? "?" : set.reps()));
        }
        if (set.distanceMeters() != null) {
            parts.add(plain(set.distanceMeters()) + " m");
        }
        if (set.durationSeconds() != null) {
            parts.add(set.durationSeconds() + " s");
        }
        if (set.count() != null) {
            parts.add(set.count() + " done");
        }
        if (set.value() != null) {
            parts.add(plain(set.value()) + (exercise.unit() == null ? "" : " " + escape(exercise.unit())));
        }
        return parts.isEmpty() ? "done" : String.join(", ", parts);
    }

    static String escape(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static String kg(BigDecimal value) {
        return value == null
                ? "0"
                : new java.text.DecimalFormat(
                                "#,##0.#", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ENGLISH))
                        .format(value);
    }

    private static String plain(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private <T> T inTransaction(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }

    record BurnEstimate(
            @JsonPropertyDescription(
                    "Total kcal burned during the session, from the first set to the last, including the resting metabolism over that time, as a whole number")
            int totalKcal,

            @JsonPropertyDescription("The minutes of training the estimate assumes")
            int minutesAssumed,

            @JsonPropertyDescription("One or two sentences on how you arrived at it, for the person to read")
            String basis) {}
}
