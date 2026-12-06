package app.relentless.logging;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface MeasurementTypeRepository extends JpaRepository<MeasurementType, UUID> {
    List<MeasurementType> findByUserIdOrderByCreatedAtAscKeyAsc(UUID userId);

    Optional<MeasurementType> findByUserIdAndKey(UUID userId, String key);

    Optional<MeasurementType> findByIdAndUserId(UUID id, UUID userId);

    long countByUserId(UUID userId);

    long countByUserIdAndSeededTrue(UUID userId);

    /**
     * Adds a seeded type unless the user already has one with this key. Plain SQL so that two
     * first reads at the same moment can't both insert. Its words come sealed (SPEC FR-KEY-01).
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into {h-schema}measurement_type
                (id, user_id, key, label, unit, value_kind, aliases, sensitive, seeded,
                 def_what, def_how, def_timing, def_equipment)
            values (:id, :userId, :key, :label, :unit, :valueKind, :aliases,
                    :sensitive, true, :what, :how, :timing, :equipment)
            on conflict (user_id, key) do nothing
            """)
    int insertIfMissing(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("key") String key,
            @Param("label") byte[] label,
            @Param("unit") byte[] unit,
            @Param("valueKind") String valueKind,
            @Param("aliases") byte[] aliases,
            @Param("sensitive") boolean sensitive,
            @Param("what") byte[] what,
            @Param("how") byte[] how,
            @Param("timing") byte[] timing,
            @Param("equipment") byte[] equipment);
}
