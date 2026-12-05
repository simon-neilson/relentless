package app.relentless.ai;

import app.relentless.common.crypto.KeyLockedException;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingsService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Conversations past {@code conversations.retentionMonths} (SPEC §9.5, D26) are kept as the person
 * read them, and their messages, with the working behind them, go (D68). Reading a conversation
 * needs the person's key, so it's done on a request of theirs that can unlock it (FR-KEY-07), at
 * most a few conversations at a time and once a day per person; the nightly sweep then deletes the
 * archived conversations' messages, so the app itself never deletes one. Never fails the request,
 * and never logs what a conversation holds.
 */
@Configuration
class ConversationArchive implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(ConversationArchive.class);
    static final String RETENTION_MONTHS = "conversations.retentionMonths";
    private static final int BATCH = 5;
    private static final int REMEMBERED = 50_000;

    @PersistenceContext
    private EntityManager entityManager;

    private final ConversationRepository conversations;
    private final ConversationStore store;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final Clock clock;

    /** When each person is next looked at, so most requests cost nothing. */
    private final Map<UUID, Instant> next = new ConcurrentHashMap<>();

    ConversationArchive(
            ConversationRepository conversations,
            ConversationStore store,
            SettingsService settings,
            RowLevelSecurity rowLevelSecurity,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.conversations = conversations;
        this.store = store;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Override
    public void addInterceptors(InterceptorRegistry interceptors) {
        interceptors
                .addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        UUID userId = signedIn();
                        if (userId != null) {
                            archiveIfDue(userId);
                        }
                        return true;
                    }
                })
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns("/api/v1/auth/**");
    }

    /** Archives what's due for the person, unless they were looked at recently. */
    void archiveIfDue(UUID userId) {
        Instant now = clock.instant();
        Instant due = next.get(userId);
        if (due != null && now.isBefore(due)) {
            return;
        }
        if (next.size() > REMEMBERED) {
            next.clear();
        }
        Instant tomorrow = LocalDate.ofInstant(now, ZoneOffset.UTC)
                .plusDays(1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();
        try {
            next.put(userId, archive(userId) < BATCH ? tomorrow : now);
        } catch (KeyLockedException e) {
            // A Private account without its key: tried again on a later request.
            next.put(userId, now.plus(Duration.ofHours(1)));
        } catch (RuntimeException e) {
            next.put(userId, tomorrow);
            log.warn(
                    "Couldn't archive the old conversations of user {}: {}",
                    userId,
                    e.getClass().getSimpleName());
        }
    }

    /** Archives up to a batch of the person's conversations past their retention period. */
    int archive(UUID userId) {
        Integer done = transactions.execute(tx -> {
            rowLevelSecurity.bindUser(userId);
            int months = settings.value(userId, RETENTION_MONTHS).asInt();
            Instant now = clock.instant();
            Instant before = now.atZone(ZoneOffset.UTC).minusMonths(months).toInstant();
            @SuppressWarnings("unchecked")
            List<UUID> due = entityManager
                    .createNativeQuery("select c.id from {h-schema}conversation c where c.user_id = :user"
                            + " and c.archived_at is null and c.updated_at < :before and not exists (select from"
                            + " {h-schema}conversation_message m where m.conversation_id = c.id and m.created_at"
                            + " >= :before) order by c.created_at limit " + BATCH)
                    .setParameter("user", userId)
                    .setParameter("before", before)
                    .getResultList();
            for (UUID id : due) {
                Conversation conversation =
                        conversations.findByIdAndUserId(id, userId).orElseThrow();
                conversation.archive(store.transcript(userId, id), now);
            }
            return due.size();
        });
        return done == null ? 0 : done;
    }

    private static UUID signedIn() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken auth)) {
            return null;
        }
        try {
            String subject = auth.getToken().getSubject();
            return subject == null ? null : UUID.fromString(subject);
        } catch (IllegalArgumentException notAUserId) {
            return null;
        }
    }
}
