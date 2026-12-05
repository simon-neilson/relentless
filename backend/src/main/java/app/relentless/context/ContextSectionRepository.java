package app.relentless.context;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ContextSectionRepository extends JpaRepository<ContextSection, UUID> {

    List<ContextSection> findByUserId(UUID userId);

    Optional<ContextSection> findByIdAndUserId(UUID id, UUID userId);

    long countByUserId(UUID userId);

    /**
     * Adds an empty draft section unless the user already has one of this type. Plain SQL so that
     * two first reads at the same moment can't both insert: the second one does nothing.
     *
     * @param title the title as {@link app.relentless.common.crypto.SealedValues#seal} stores it
     * @param taskScope task keys joined with commas
     */
    @Modifying
    @Query(nativeQuery = true, value = """
                    insert into {h-schema}context_section (id, user_id, type, title, task_scope)
                    values (:id, :userId, :type, :title, string_to_array(:taskScope, ','))
                    on conflict (user_id, type) do nothing
                    """)
    void insertIfMissing(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("type") String type,
            @Param("title") byte[] title,
            @Param("taskScope") String taskScope);
}
