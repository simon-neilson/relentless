package app.relentless.health;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Response shapes for {@code GET /api/v1/health}, the detailed connection health check (FR-SET-05).
 *
 * <p>It says what works, never how: a state, a reason code and a few figures. No error messages,
 * hostnames, keys or versions, so nothing in it helps an attacker. The app writes the words.
 */
public final class HealthApi {

    private HealthApi() {}

    /**
     * Each service the server depends on, checked now or in the last 30 seconds.
     *
     * @param checkedAt when the server put this together
     * @param services in a stable order: database, encryption, AI service, the AI helpers, the AI
     *     budget, device sync, then your own AI when one is connected
     */
    public record ConnectionHealth(Instant checkedAt, List<ServiceHealth> services) {}

    /**
     * One service.
     *
     * @param reason why it isn't {@code OK}, or why it's {@code OFF}; null when OK or SLOW
     * @param latencyMs how long the check took, for services that were reached
     * @param model the model's name, such as "Claude Opus 5.5", for the AI helpers; for your own AI,
     *     its provider, such as "OpenAI"
     * @param lastSyncedAt for device sync, when the server last received a sync from the phone
     * @param percentUsed for the AI budget, this month's spend as a whole percentage; can pass 100
     * @param resetsOn for the AI budget, the first day of next month, when a paused budget resumes
     * @param lastOkAt for your own AI, its last call that worked (FR-OWN-05)
     * @param lastFailureAt for your own AI, its last call that failed, with the reason when it's the
     *     latest
     */
    public record ServiceHealth(
            ServiceKey key,
            ServiceState state,
            @Schema(nullable = true) HealthReason reason,
            @Schema(nullable = true) Integer latencyMs,
            @Schema(nullable = true) String model,
            @Schema(nullable = true) Instant lastSyncedAt,
            @Schema(nullable = true) Integer percentUsed,
            @Schema(nullable = true) LocalDate resetsOn,
            @Schema(nullable = true) Instant lastOkAt,
            @Schema(nullable = true) Instant lastFailureAt) {

        static ServiceHealth of(ServiceKey key, ServiceState state, HealthReason reason) {
            return new ServiceHealth(key, state, reason, null, null, null, null, null, null, null);
        }

        ServiceHealth withLatency(Integer ms) {
            return new ServiceHealth(
                    key, state, reason, ms, model, lastSyncedAt, percentUsed, resetsOn, lastOkAt, lastFailureAt);
        }

        ServiceHealth withModel(String name) {
            return new ServiceHealth(
                    key, state, reason, latencyMs, name, lastSyncedAt, percentUsed, resetsOn, lastOkAt, lastFailureAt);
        }
    }

    /** What is checked. */
    public enum ServiceKey {
        /** Where everything you log is kept. */
        DATABASE,
        /** Field encryption of sensitive health data, through Cloud KMS. */
        ENCRYPTION,
        /** Anthropic, which runs the AI models. */
        AI_SERVICE,
        /** The daily briefing, reviews, burns and questions about your data. */
        COACH,
        /** Calories and macros for what you eat and drink. */
        NUTRITIONIST,
        /** Reading what you type, say or photograph in Log. */
        LOG_ASSISTANT,
        /** The monthly AI budget (FR-SET-04). */
        AI_BUDGET,
        /** Health Connect data arriving from the phone (FR-DEV-07). */
        DEVICE_SYNC,
        /**
         * Your own AI (SPEC §4.24), from its last calls. Never called just to check, since calls cost
         * on your own account.
         */
        OWN_AI
    }

    /** Where a service stands. */
    public enum ServiceState {
        /** Working. */
        OK,
        /** Working, but slower than it should be. */
        SLOW,
        /** Working, with something you should know or do. */
        ATTENTION,
        /** Not working. */
        DOWN,
        /** Turned off or not set up, by choice. Not a fault. */
        OFF
    }

    /** Why a service isn't plainly working. */
    public enum HealthReason {
        /** The server has no key or setting for it. */
        NOT_CONFIGURED,
        /** It didn't answer in time. */
        UNREACHABLE,
        /** Anthropic refused the server's API key; for your own AI, your provider refused your key. */
        KEY_REJECTED,
        /** Anthropic, or your own AI's provider, doesn't offer the model this is set to. */
        MODEL_UNAVAILABLE,
        /** Anthropic, or your own AI's provider, is busy or rate-limiting for now. */
        BUSY,
        /** It answered with an error. */
        FAILED,
        /** It couldn't be checked because the database isn't working. */
        DATABASE_DOWN,
        /** You turned this helper off in AI settings. */
        TASK_OFF,
        /** You withdrew consent to AI processing (FR-DATA-04). */
        CONSENT_WITHDRAWN,
        /** 80% or more of this month's AI budget is used. */
        BUDGET_WARNING,
        /** This month's AI budget is used up, so AI features are paused. */
        BUDGET_PAUSED,
        /** Nothing has ever synced from the phone. */
        NEVER_SYNCED,
        /** A data type's last read on the phone failed. */
        SYNC_ERROR,
        /** No sync has arrived for longer than background sync should take. */
        SYNC_LATE,
        /** Syncs arrive, but a data type that usually comes hasn't lately. */
        DATA_STALE
    }
}
