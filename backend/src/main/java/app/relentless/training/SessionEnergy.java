package app.relentless.training;

import app.relentless.common.web.Problems;
import app.relentless.sessions.SessionCategoriesApi;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Whether a Train session burns energy, by its session type (FR-TRN-41). One that doesn't gets no
 * stand-in and no coach's estimate, and its entry carries no calories. Calls run inside a
 * transaction already bound to the user.
 */
@Component
class SessionEnergy {

    private final SessionRegistryService registries;
    private final WorkoutSessionRepository sessions;

    SessionEnergy(SessionRegistryService registries, WorkoutSessionRepository sessions) {
        this.registries = registries;
        this.sessions = sessions;
    }

    /**
     * The type a new session or template gets (FR-TRN-39): the one picked, which must be one of the
     * person's live types, else {@code fallback}, else the type every Train session has been so far.
     */
    /**
     * The type a session with none is: what Train always was. Reads only, so it suits a read-only
     * transaction; null for someone whose starter set isn't there yet.
     */
    UUID trainDefault(UUID userId) {
        return registries
                .registry(userId)
                .resolve(null, null, false, true)
                .map(SessionRegistry.Type::id)
                .orElse(null);
    }

    /** The key of the person's session type {@code typeId}, as entries name it. */
    Optional<String> typeKey(UUID userId, UUID typeId) {
        if (typeId == null) {
            return Optional.empty();
        }
        return registries.registry(userId).types().stream()
                .filter(t -> typeId.equals(t.id()))
                .findFirst()
                .map(SessionRegistry.Type::key);
    }

    /**
     * The prompts a running session of {@code typeId} shows (FR-NOT-05): the type's own, or its
     * category's. None for a type that isn't the person's.
     */
    List<SessionCategoriesApi.SessionCategoryPrompt> prompts(UUID userId, UUID typeId) {
        if (typeId == null) {
            return List.of();
        }
        return registries.registry(userId).types().stream()
                .filter(t -> typeId.equals(t.id()))
                .findFirst()
                .map(t -> t.prompts() != null ? t.prompts() : t.category().prompts())
                .orElse(List.of())
                .stream()
                .map(p -> new SessionCategoriesApi.SessionCategoryPrompt(p.text(), p.everyMinutes()))
                .toList();
    }

    UUID typeFor(UUID userId, UUID picked, UUID fallback) {
        registries.seed(userId);
        SessionRegistry registry = registries.registry(userId);
        if (picked != null) {
            boolean live = registry.types().stream()
                    .anyMatch(t -> picked.equals(t.id())
                            && !t.archived()
                            && !t.category().archived());
            if (!live) {
                throw Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, "That session type isn't one of yours.");
            }
            return picked;
        }
        if (fallback != null) {
            return fallback;
        }
        return registry.resolve(null, null, false, true)
                .map(SessionRegistry.Type::id)
                .orElse(null);
    }

    /** Whether the session adds to the day's burn. */
    boolean burns(UUID userId, WorkoutSession session) {
        return burns(registries.registry(userId), session);
    }

    /** The session's type: its own, or the one every Train session has been so far. */
    Optional<SessionRegistry.Type> type(UUID userId, WorkoutSession session) {
        return type(registries.registry(userId), session);
    }

    /** Those of the sessions that burn energy, in the order given. */
    List<UUID> burning(UUID userId, List<UUID> sessionIds) {
        if (sessionIds.isEmpty()) {
            return sessionIds;
        }
        SessionRegistry registry = registries.registry(userId);
        Map<UUID, WorkoutSession> found = sessions.findByUserIdAndIdIn(userId, sessionIds).stream()
                .collect(Collectors.toMap(WorkoutSession::getId, Function.identity()));
        return sessionIds.stream()
                .filter(id -> {
                    WorkoutSession session = found.get(id);
                    return session != null && burns(registry, session);
                })
                .toList();
    }

    private static boolean burns(SessionRegistry registry, WorkoutSession session) {
        return type(registry, session).map(SessionRegistry.Type::burns).orElse(true);
    }

    private static Optional<SessionRegistry.Type> type(SessionRegistry registry, WorkoutSession session) {
        return registry.resolve(session.getSessionTypeId(), null, false, true);
    }
}
