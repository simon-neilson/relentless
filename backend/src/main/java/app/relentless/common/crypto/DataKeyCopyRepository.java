package app.relentless.common.crypto;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface DataKeyCopyRepository extends JpaRepository<DataKeyCopy, UUID> {

    List<DataKeyCopy> findByUserIdOrderByCreatedAt(UUID userId);

    Optional<DataKeyCopy> findByUserIdAndKind(UUID userId, KeyCopyKind kind);

    Optional<DataKeyCopy> findByIdAndUserId(UUID id, UUID userId);

    List<DataKeyCopy> findByUserIdAndSessionId(UUID userId, UUID sessionId);

    boolean existsByUserId(UUID userId);

    /**
     * Stores the account's first data key, as its KMS copy, unless it already has a key. Plain SQL so
     * that two first uses at the same moment can't both make one: the second does nothing, and both
     * then read the same key.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
                    insert into {h-schema}data_key_copy (id, user_id, kind, wrapped_key, wrapped_by)
                    select :id, :userId, 'KMS', :wrappedKey, :wrappedBy
                    where not exists (select 1 from {h-schema}data_key_copy where user_id = :userId)
                    on conflict do nothing
                    """)
    void insertFirstIfMissing(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("wrappedKey") byte[] wrappedKey,
            @Param("wrappedBy") String wrappedBy);

    /** The app role may change only this column (and updated_at) of a copy. */
    @Modifying
    @Query(nativeQuery = true, value = """
                    update {h-schema}data_key_copy set last_used_at = :at, updated_at = :at
                    where id = :id and (last_used_at is null or last_used_at < :before)
                    """)
    void markUsed(@Param("id") UUID id, @Param("at") Instant at, @Param("before") Instant before);

    @Modifying
    @Query("delete from DataKeyCopy c where c.userId = :userId")
    int deleteAllOfUser(@Param("userId") UUID userId);
}
