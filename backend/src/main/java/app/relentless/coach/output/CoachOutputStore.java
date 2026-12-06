package app.relentless.coach.output;

import app.relentless.ai.MedicalAlert;
import app.relentless.coach.CoachTask;
import app.relentless.coach.tools.StatRef;
import app.relentless.coach.tools.StatRefWords;
import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores coaching outputs (SPEC §8.4). Each method is its own short transaction: a run writes its
 * row as "generating" first, calls Claude outside any transaction, then completes or fails it.
 *
 * <p>The question, text and transcript are encrypted with the user's data key, since coaching can
 * quote health and medical context (§9.2).
 */
@Service
public class CoachOutputStore {

    static final String QUESTION_FIELD = "coach_output.question";
    static final String BODY_FIELD = "coach_output.body_md";
    static final String TRANSCRIPT_FIELD = "coach_output.transcript";
    static final String STALE_AFTER_SETTING = "coach.staleAfterHours";

    /** The outputs that go out of date as the day goes on; a session review or a reaction doesn't. */
    private static final Set<CoachTask> AGEING = Set.of(CoachTask.BRIEFING, CoachTask.WEEKLY_REVIEW, CoachTask.ASK);

    private final CoachOutputRepository outputs;
    private final RowLevelSecurity rowLevelSecurity;
    private final FieldCipher cipher;
    private final JsonMapper json;
    private final Clock clock;
    private final StatRefWords statWords;
    private final SettingsService settings;

    CoachOutputStore(
            CoachOutputRepository outputs,
            RowLevelSecurity rowLevelSecurity,
            FieldCipher cipher,
            JsonMapper json,
            Clock clock,
            StatRefWords statWords,
            SettingsService settings) {
        this.outputs = outputs;
        this.rowLevelSecurity = rowLevelSecurity;
        this.cipher = cipher;
        this.json = json;
        this.clock = clock;
        this.statWords = statWords;
        this.settings = settings;
    }

    /** A new output, being written. What a finished run stores with it. */
    public record Finished(
            String bodyMd,
            List<StatRef> stats,
            List<MedicalAlert> alerts,
            List<UUID> proposals,
            List<String> uncitedFigures,
            String transcriptJson,
            String model) {}

    /**
     * Starts an output as "generating".
     *
     * @param staleAfter a "generating" row older than this is a run that died, and is marked failed
     * @throws AlreadyGeneratingException if one of the same kind is being written now
     */
    @Transactional
    public UUID start(
            UUID userId,
            CoachTask task,
            LocalDate periodStart,
            LocalDate periodEnd,
            UUID subjectId,
            String question,
            int promptVersion,
            Duration staleAfter) {
        rowLevelSecurity.bindUser(userId);
        outputs.failStale(userId, clock.instant().minus(staleAfter), clock.instant());
        UUID id = UUID.randomUUID();
        byte[] storedQuestion = seal(userId, QUESTION_FIELD, question == null ? "" : question);
        try {
            outputs.saveAndFlush(new CoachOutputEntity(
                    id,
                    userId,
                    task,
                    periodStart,
                    periodEnd,
                    subjectId,
                    storedQuestion,
                    promptVersion,
                    clock.instant()));
        } catch (DataIntegrityViolationException e) {
            throw new AlreadyGeneratingException();
        }
        return id;
    }

    @Transactional
    public CoachApi.CoachOutput complete(UUID userId, UUID id, Finished finished) {
        rowLevelSecurity.bindUser(userId);
        CoachOutputEntity output = load(userId, id);
        output.complete(
                seal(userId, BODY_FIELD, finished.bodyMd()),
                json.writeValueAsString(finished.stats()),
                json.writeValueAsString(finished.alerts()),
                json.writeValueAsString(finished.proposals()),
                json.writeValueAsString(finished.uncitedFigures()),
                finished.transcriptJson() == null
                        ? null
                        : cipher.encryptText(userId, TRANSCRIPT_FIELD, finished.transcriptJson()),
                finished.model(),
                clock.instant());
        return toApi(outputs.saveAndFlush(output));
    }

    @Transactional
    public void fail(UUID userId, UUID id, String failure) {
        rowLevelSecurity.bindUser(userId);
        outputs.findByIdAndUserId(id, userId).ifPresent(output -> {
            if (output.getStatus() == CoachOutputStatus.GENERATING) {
                output.fail(failure, clock.instant());
            }
        });
    }

    @Transactional(readOnly = true)
    public CoachApi.CoachOutput get(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        return toApi(load(userId, id));
    }

    /** The newest output of a task starting on a day, in any state. */
    @Transactional(readOnly = true)
    public Optional<CoachApi.CoachOutput> latest(UUID userId, CoachTask task, LocalDate periodStart) {
        rowLevelSecurity.bindUser(userId);
        return outputs.findFirstByUserIdAndTaskAndPeriodStartOrderByStartedAtDesc(userId, task, periodStart)
                .map(this::toApi);
    }

    /** The newest finished output of a task starting on a day. */
    @Transactional(readOnly = true)
    public Optional<CoachApi.CoachOutput> latestReady(UUID userId, CoachTask task, LocalDate periodStart) {
        rowLevelSecurity.bindUser(userId);
        return outputs.findFirstByUserIdAndTaskAndPeriodStartAndStatusOrderByStartedAtDesc(
                        userId, task, periodStart, CoachOutputStatus.READY)
                .map(this::toApi);
    }

    /** The newest finished output of a task about one subject, such as a gym session. */
    @Transactional(readOnly = true)
    public Optional<CoachApi.CoachOutput> latestReadyFor(UUID userId, CoachTask task, UUID subjectId) {
        rowLevelSecurity.bindUser(userId);
        return outputs.findFirstByUserIdAndTaskAndSubjectIdAndStatusOrderByStartedAtDesc(
                        userId, task, subjectId, CoachOutputStatus.READY)
                .map(this::toApi);
    }

    /** Finished outputs of some tasks, newest first. */
    @Transactional(readOnly = true)
    public CoachApi.CoachOutputsResponse list(UUID userId, List<CoachTask> tasks, int limit) {
        rowLevelSecurity.bindUser(userId);
        return new CoachApi.CoachOutputsResponse(outputs
                .findByUserIdAndTaskInAndStatusOrderByPeriodStartDescStartedAtDesc(
                        userId, tasks, CoachOutputStatus.READY, Limit.of(limit))
                .stream()
                .map(this::summary)
                .toList());
    }

    /** Finished outputs of some tasks about one subject, such as a gym session, newest first. */
    @Transactional(readOnly = true)
    public CoachApi.CoachOutputsResponse list(UUID userId, List<CoachTask> tasks, UUID subjectId, int limit) {
        rowLevelSecurity.bindUser(userId);
        return new CoachApi.CoachOutputsResponse(outputs
                .findByUserIdAndTaskInAndSubjectIdAndStatusOrderByPeriodStartDescStartedAtDesc(
                        userId, tasks, subjectId, CoachOutputStatus.READY, Limit.of(limit))
                .stream()
                .map(this::summary)
                .toList());
    }

    /** The conversation behind a finished output, exactly as it was, for a follow-up (§6.5). */
    @Transactional(readOnly = true)
    public Optional<String> transcript(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        return outputs.findByIdAndUserId(id, userId)
                .filter(output -> output.getStatus() == CoachOutputStatus.READY && output.getTranscript() != null)
                .map(output -> cipher.decryptText(userId, TRANSCRIPT_FIELD, output.getTranscript()));
    }

    /** Every finished output, for the data export. For a transaction already bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    List<CoachApi.CoachOutput> export(UUID userId) {
        return outputs.findByUserIdOrderByStartedAtAsc(userId).stream()
                .filter(output -> output.getStatus() == CoachOutputStatus.READY)
                .map(this::toApi)
                .toList();
    }

    private CoachOutputEntity load(UUID userId, UUID id) {
        return outputs.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ErrorResponseException(
                        HttpStatus.NOT_FOUND,
                        ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "No such output"),
                        null));
    }

    /** Encrypted with the user's key, compressed first when long (D68); empty stays empty. */
    private byte[] seal(UUID userId, String field, String text) {
        return text == null || text.isEmpty() ? new byte[0] : cipher.encryptText(userId, field, text);
    }

    private String open(UUID userId, String field, byte[] stored) {
        return stored == null || stored.length == 0 ? "" : cipher.decryptText(userId, field, stored);
    }

    private CoachApi.CoachOutput toApi(CoachOutputEntity output) {
        UUID userId = output.getUserId();
        String body = open(userId, BODY_FIELD, output.getBodyMd());
        return new CoachApi.CoachOutput(
                output.getId(),
                output.getTask(),
                output.getStatus(),
                output.getPeriodStart(),
                output.getPeriodEnd(),
                output.getSubjectId(),
                output.getQuestion().length == 0 ? null : open(userId, QUESTION_FIELD, output.getQuestion()),
                body,
                statWords.describe(json.readValue(output.getStatsRefs(), new TypeReference<List<StatRef>>() {})),
                json.readValue(output.getAlerts(), new TypeReference<List<MedicalAlert>>() {}),
                ReportMarkup.charts(body),
                json.readValue(output.getProposals(), new TypeReference<List<UUID>>() {}),
                json.readValue(output.getUncitedFigures(), new TypeReference<List<String>>() {}),
                output.getFailure(),
                output.getStartedAt(),
                output.getFinishedAt(),
                staleAt(output));
    }

    /** When the apps start showing it as old; null when it doesn't go out of date. */
    private Instant staleAt(CoachOutputEntity output) {
        Instant finished = output.getFinishedAt();
        if (finished == null || output.getStatus() != CoachOutputStatus.READY || !AGEING.contains(output.getTask())) {
            return null;
        }
        return finished.plus(Duration.ofHours(
                settings.value(output.getUserId(), STALE_AFTER_SETTING).longValue()));
    }

    private CoachApi.CoachOutputSummary summary(CoachOutputEntity output) {
        UUID userId = output.getUserId();
        String body = open(userId, BODY_FIELD, output.getBodyMd());
        String question = open(userId, QUESTION_FIELD, output.getQuestion());
        return new CoachApi.CoachOutputSummary(
                output.getId(),
                output.getTask(),
                output.getPeriodStart(),
                output.getPeriodEnd(),
                output.getSubjectId(),
                title(question.isEmpty() ? body : question),
                !"[]".equals(output.getAlerts().replace(" ", "")),
                output.getStartedAt());
    }

    /** The first heading, or the start of the first line, without markers or Markdown. */
    static String title(String body) {
        String first = body.lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .findFirst()
                .orElse("");
        String clean = first.replaceAll("\\{\\{[^{}]*}}", "")
                .replaceAll("^#+\\s*", "")
                .replaceAll("[*_`]", "")
                .replaceAll("\\s+", " ")
                .strip();
        return clean.length() <= 80 ? clean : clean.substring(0, 79).strip() + "…";
    }

    /** One of these is being written now: 409. */
    public static class AlreadyGeneratingException extends ErrorResponseException {
        public AlreadyGeneratingException() {
            super(
                    HttpStatus.CONFLICT,
                    ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "The coach is already writing this."),
                    null);
            getBody().setProperty("code", "ALREADY_GENERATING");
        }
    }
}
