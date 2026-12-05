package app.relentless.auth;

import app.relentless.coach.web.BriefingAhead;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.demo.DemoProperties;
import app.relentless.demo.DemoService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Signs in to a demo account (SPEC FR-ACC-12): one tap on the sign-in screen, no password and no
 * Google account. Anyone may, so sign-ins are limited per address, like failed sign-ins are.
 */
@Service
class DemoSignInService {

    private static final Duration WINDOW = Duration.ofHours(1);

    private final DemoService demos;
    private final SessionService sessions;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final DemoProperties properties;
    private final BriefingAhead briefingAhead;
    private final Cache<String, Integer> byAddress =
            Caffeine.newBuilder().expireAfterWrite(WINDOW).maximumSize(100_000).build();

    DemoSignInService(
            DemoService demos,
            SessionService sessions,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            DemoProperties properties,
            BriefingAhead briefingAhead) {
        this.briefingAhead = briefingAhead;
        this.demos = demos;
        this.sessions = sessions;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.properties = properties;
    }

    boolean enabled() {
        return demos.enabled();
    }

    List<DemoService.DemoProfile> profiles() {
        return demos.profiles();
    }

    @Transactional
    public TokenResponse signIn(UUID profileId, String timezone, SessionKind kind, String device, String address) {
        if (byAddress.asMap().merge(address, 1, Integer::sum) > properties.signInsPerHour()) {
            throw new TooManyAttemptsException(WINDOW);
        }
        UUID userId = demos.liveAccount(profileId, timezone);
        rowLevelSecurity.bindUser(userId);
        audit.record(userId, AuditActor.USER, AuditAction.AUTH_LOGGED_IN, "app_user", userId);
        if (properties.briefingAhead()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    briefingAhead.write(userId);
                }
            });
        }
        return sessions.start(userId, kind, device);
    }
}
