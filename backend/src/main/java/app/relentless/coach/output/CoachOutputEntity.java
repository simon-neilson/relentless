package app.relentless.coach.output;

import app.relentless.coach.CoachTask;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Converter;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One coaching output (SPEC §8.4). The question, text and transcript are stored encrypted. */
@Entity
@Table(name = "coach_output")
class CoachOutputEntity extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Convert(converter = TaskConverter.class)
    @Column(nullable = false)
    private CoachTask task;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CoachOutputStatus status;

    @Column(nullable = false)
    private LocalDate periodStart;

    @Column(nullable = false)
    private LocalDate periodEnd;

    private UUID subjectId;

    @Column(nullable = false)
    private String question = "";

    @Column(nullable = false)
    private String bodyMd = "";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String statsRefs = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String alerts = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String proposals = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String uncitedFigures = "[]";

    private String transcript;

    private String model;

    @Column(nullable = false)
    private int promptVersion;

    private String failure;

    @Column(nullable = false)
    private Instant startedAt;

    private Instant finishedAt;

    protected CoachOutputEntity() {}

    CoachOutputEntity(
            UUID id,
            UUID userId,
            CoachTask task,
            LocalDate periodStart,
            LocalDate periodEnd,
            UUID subjectId,
            String question,
            int promptVersion,
            Instant startedAt) {
        super(id);
        this.userId = userId;
        this.task = task;
        this.status = CoachOutputStatus.GENERATING;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.subjectId = subjectId;
        this.question = question;
        this.promptVersion = promptVersion;
        this.startedAt = startedAt;
    }

    void complete(
            String bodyMd,
            String statsRefs,
            String alerts,
            String proposals,
            String uncitedFigures,
            String transcript,
            String model,
            Instant finishedAt) {
        this.status = CoachOutputStatus.READY;
        this.bodyMd = bodyMd;
        this.statsRefs = statsRefs;
        this.alerts = alerts;
        this.proposals = proposals;
        this.uncitedFigures = uncitedFigures;
        this.transcript = transcript;
        this.model = model;
        this.failure = null;
        this.finishedAt = finishedAt;
    }

    void fail(String failure, Instant finishedAt) {
        this.status = CoachOutputStatus.FAILED;
        this.failure = failure;
        this.finishedAt = finishedAt;
    }

    UUID getUserId() {
        return userId;
    }

    CoachTask getTask() {
        return task;
    }

    CoachOutputStatus getStatus() {
        return status;
    }

    LocalDate getPeriodStart() {
        return periodStart;
    }

    LocalDate getPeriodEnd() {
        return periodEnd;
    }

    UUID getSubjectId() {
        return subjectId;
    }

    String getQuestion() {
        return question;
    }

    String getBodyMd() {
        return bodyMd;
    }

    String getStatsRefs() {
        return statsRefs;
    }

    String getAlerts() {
        return alerts;
    }

    String getProposals() {
        return proposals;
    }

    String getUncitedFigures() {
        return uncitedFigures;
    }

    String getTranscript() {
        return transcript;
    }

    String getModel() {
        return model;
    }

    int getPromptVersion() {
        return promptVersion;
    }

    String getFailure() {
        return failure;
    }

    Instant getStartedAt() {
        return startedAt;
    }

    Instant getFinishedAt() {
        return finishedAt;
    }

    @Converter
    static class TaskConverter implements jakarta.persistence.AttributeConverter<CoachTask, String> {
        @Override
        public String convertToDatabaseColumn(CoachTask task) {
            return task == null ? null : task.key();
        }

        @Override
        public CoachTask convertToEntityAttribute(String key) {
            return key == null ? null : CoachTask.fromKey(key);
        }
    }
}
