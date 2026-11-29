package app.relentless.common.crypto;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserDataKeyRepository extends JpaRepository<UserDataKey, UUID> {

    Optional<UserDataKey> findByUserId(UUID userId);

    /**
     * Stores the user's wrapped data key unless they already have one. Plain SQL so that two first
     * uses at the same moment can't both insert: the second does nothing, and both then read the
     * same key.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
                    insert into {h-schema}user_data_key (id, user_id, wrapped_key, wrapped_by)
                    values (:id, :userId, :wrappedKey, :wrappedBy)
                    on conflict (user_id) do nothing
                    """)
    void insertIfMissing(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("wrappedKey") byte[] wrappedKey,
            @Param("wrappedBy") String wrappedBy);
}
