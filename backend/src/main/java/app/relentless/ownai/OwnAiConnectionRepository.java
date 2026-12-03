package app.relentless.ownai;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface OwnAiConnectionRepository extends JpaRepository<OwnAiConnection, UUID> {

    Optional<OwnAiConnection> findByUserId(UUID userId);

    /**
     * Records how an attempt to connect ended, unless it has already ended: 1 when this call ended it,
     * 0 when a save or a cancel got there first. The row's key makes the two exclusive across servers.
     */
    @Modifying
    @Query(
            nativeQuery = true,
            value = "insert into own_ai_attempt (user_id, attempt, outcome) values (:userId, :attempt, :outcome)"
                    + " on conflict (user_id, attempt) do nothing")
    int endAttempt(
            @Param("userId") UUID userId, @Param("attempt") String attempt, @Param("outcome") String outcome);

    @Query(
            nativeQuery = true,
            value = "select outcome from own_ai_attempt where user_id = :userId and attempt = :attempt")
    Optional<String> attemptOutcome(@Param("userId") UUID userId, @Param("attempt") String attempt);

    /** Forgets attempts that ended long ago: only a running one can still be cancelled. */
    @Modifying
    @Query(nativeQuery = true, value = "delete from own_ai_attempt where user_id = :userId and at < :before")
    int forgetAttempts(@Param("userId") UUID userId, @Param("before") Instant before);
}
