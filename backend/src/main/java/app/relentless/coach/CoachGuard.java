package app.relentless.coach;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.settings.SettingsService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Whether coaching may run. It sends health data to Anthropic, so it needs the user's consent to AI
 * processing (FR-DATA-04).
 */
@Service
public class CoachGuard {

    static final String POST_LOG_FEEDBACK_SETTING = "feedback.postLog";

    private final ConsentService consents;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;

    CoachGuard(ConsentService consents, SettingsService settings, RowLevelSecurity rowLevelSecurity) {
        this.consents = consents;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    /** Whether the user wants a reaction after each log: the {@code feedback.postLog} setting (FR-COACH-02). */
    @Transactional(readOnly = true)
    public boolean postLogFeedbackOn(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return settings.value(userId, POST_LOG_FEEDBACK_SETTING).booleanValue();
    }

    @Transactional(readOnly = true)
    public boolean aiAllowed(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return consents.isCurrent(userId, ConsentKind.AI_PROCESSING);
    }

    /** @throws AiConsentNeededException with status 403 if the user hasn't agreed to AI processing */
    @Transactional(readOnly = true)
    public void requireAiConsent(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        if (!consents.isCurrent(userId, ConsentKind.AI_PROCESSING)) {
            throw new AiConsentNeededException();
        }
    }

    public static class AiConsentNeededException extends ErrorResponseException {
        public AiConsentNeededException() {
            super(
                    HttpStatus.FORBIDDEN,
                    ProblemDetail.forStatusAndDetail(
                            HttpStatus.FORBIDDEN,
                            "The coach needs your agreement to AI processing. You can give it in Data & privacy."),
                    null);
            getBody().setProperty("code", "AI_CONSENT_NEEDED");
        }
    }
}
