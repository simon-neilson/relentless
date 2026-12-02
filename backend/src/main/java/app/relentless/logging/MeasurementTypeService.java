package app.relentless.logging;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.logging.MeasurementTypesApi.Definition;
import app.relentless.logging.MeasurementTypesApi.MeasurementTypeView;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A user's measurement types and their definitions (FR-MEAS-01, FR-MEAS-04, FR-MEAS-05). Each user
 * gets their own copy of the seeded types on first use, to confirm and edit.
 */
@Service
public class MeasurementTypeService {

    private static final int MAX_TYPES = 100;

    private final MeasurementTypeRepository types;
    private final MeasurementTypeVersionRepository versions;
    private final MeasurementTypeCatalog catalog;
    private final RowLevelSecurity rowLevelSecurity;
    private final Clock clock;

    MeasurementTypeService(
            MeasurementTypeRepository types,
            MeasurementTypeVersionRepository versions,
            MeasurementTypeCatalog catalog,
            RowLevelSecurity rowLevelSecurity,
            Clock clock) {
        this.types = types;
        this.versions = versions;
        this.catalog = catalog;
        this.rowLevelSecurity = rowLevelSecurity;
        this.clock = clock;
    }

    @Transactional
    public MeasurementTypesApi.MeasurementTypesResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new MeasurementTypesApi.MeasurementTypesResponse(
                all(userId).stream().map(this::view).toList());
    }

    @Transactional
    public MeasurementTypeView create(UUID userId, MeasurementTypesApi.CreateTypeRequest request) {
        rowLevelSecurity.bindUser(userId);
        seed(userId);
        if (types.findByUserIdAndKey(userId, request.key()).isPresent()) {
            throw Problems.conflict("You already have a measurement type with that key.");
        }
        if (types.countByUserId(userId) >= MAX_TYPES) {
            throw Problems.conflict("You can have at most " + MAX_TYPES + " measurement types.");
        }
        MeasurementType type = new MeasurementType(
                UUID.randomUUID(),
                userId,
                request.key(),
                request.label().strip(),
                request.unit().strip(),
                request.valueKind(),
                cleanAliases(request.aliases()),
                definition(request.definition()));
        type.confirm(clock.instant());
        types.saveAndFlush(type);
        versions.save(new MeasurementTypeVersion(
                UUID.randomUUID(), userId, type.getId(), 1, type.getDefinition(), false, clock.instant()));
        return view(type);
    }

    @Transactional
    public MeasurementTypeView update(UUID userId, UUID typeId, MeasurementTypesApi.UpdateTypeRequest request) {
        rowLevelSecurity.bindUser(userId);
        MeasurementType type = load(userId, typeId);
        if (request.label() != null) {
            type.setLabel(request.label().strip());
        }
        if (request.aliases() != null) {
            type.setAliases(cleanAliases(request.aliases()));
        }
        if (request.definition() != null) {
            MeasurementType.Definition wanted = definition(request.definition());
            if (wanted.what().isBlank()) {
                throw Problems.badRequest("A definition must say what is measured.");
            }
            if (!wanted.equals(type.getDefinition())) {
                // Keep the version being replaced, so its values still say what they meant.
                if (versions.findByUserIdAndTypeIdOrderByVersionDesc(userId, typeId)
                        .isEmpty()) {
                    versions.save(new MeasurementTypeVersion(
                            UUID.randomUUID(),
                            userId,
                            typeId,
                            type.getDefinitionVersion(),
                            type.getDefinition(),
                            false,
                            type.getUpdatedAt()));
                }
                type.newDefinition(wanted, clock.instant());
                versions.save(new MeasurementTypeVersion(
                        UUID.randomUUID(),
                        userId,
                        typeId,
                        type.getDefinitionVersion(),
                        wanted,
                        Boolean.TRUE.equals(request.equivalentToPrevious()),
                        clock.instant()));
            } else {
                type.confirm(clock.instant());
            }
        }
        if (Boolean.TRUE.equals(request.confirm())) {
            type.confirm(clock.instant());
        }
        if (request.archived() != null) {
            type.setArchivedAt(request.archived() ? clock.instant() : null);
        }
        types.flush();
        return view(type);
    }

    /** Every version of a type's definition, newest first (FR-MEAS-05). */
    @Transactional
    public MeasurementTypesApi.DefinitionVersionsResponse versions(UUID userId, UUID typeId) {
        rowLevelSecurity.bindUser(userId);
        MeasurementType type = load(userId, typeId);
        List<MeasurementTypeVersion> found = versions.findByUserIdAndTypeIdOrderByVersionDesc(userId, typeId);
        if (found.isEmpty()) {
            return new MeasurementTypesApi.DefinitionVersionsResponse(List.of(new MeasurementTypesApi.DefinitionVersion(
                    type.getDefinitionVersion(), api(type.getDefinition()), false, type.getCreatedAt())));
        }
        return new MeasurementTypesApi.DefinitionVersionsResponse(found.stream()
                .map(v -> new MeasurementTypesApi.DefinitionVersion(
                        v.getVersion(), api(v.getDefinition()), v.isEquivalentToPrevious(), v.getChangedAt()))
                .toList());
    }

    // --- For other services, inside a transaction bound to the user ---

    /** The user's types, after adding any seeded ones they lack. */
    @Transactional(propagation = Propagation.MANDATORY)
    List<MeasurementType> all(UUID userId) {
        seed(userId);
        return types.findByUserIdOrderByCreatedAtAsc(userId);
    }

    /** A type by key, after seeding. */
    @Transactional(propagation = Propagation.MANDATORY)
    Optional<MeasurementType> findByKey(UUID userId, String key) {
        if (key == null) {
            return Optional.empty();
        }
        Optional<MeasurementType> found =
                types.findByUserIdAndKey(userId, key.strip().toLowerCase(Locale.ROOT));
        if (found.isPresent()) {
            return found;
        }
        seed(userId);
        return types.findByUserIdAndKey(userId, key.strip().toLowerCase(Locale.ROOT));
    }

    /** The units a type can be entered in besides its own. */
    List<String> accepts(MeasurementType type) {
        if (!type.isSeeded()) {
            return List.of();
        }
        return catalog.find(type.getKey())
                .map(MeasurementTypeCatalog.Seed::accepts)
                .orElse(List.of());
    }

    /** What a seeded type is for, from the catalog (FR-MEAS-01); null for your own types. */
    String purpose(MeasurementType type) {
        if (!type.isSeeded()) {
            return null;
        }
        return catalog.find(type.getKey())
                .map(MeasurementTypeCatalog.Seed::purpose)
                .orElse(null);
    }

    MeasurementTypeView view(MeasurementType type) {
        return new MeasurementTypeView(
                type.getId(),
                type.getKey(),
                type.getLabel(),
                type.getUnit(),
                type.getValueKind(),
                List.copyOf(type.getAliases()),
                accepts(type),
                type.isSensitive(),
                type.isSeeded(),
                purpose(type),
                api(type.getDefinition()),
                type.getDefinitionVersion(),
                type.getDefinitionConfirmedAt() != null,
                type.getArchivedAt());
    }

    private void seed(UUID userId) {
        // Seeded types only: a person with types of their own still gets seeded types added later.
        long existing = types.countByUserIdAndSeededTrue(userId);
        if (existing >= catalog.all().size()) {
            return;
        }
        for (MeasurementTypeCatalog.Seed seed : catalog.all()) {
            MeasurementTypeCatalog.SeedDefinition d = seed.definition();
            types.insertIfMissing(
                    UUID.randomUUID(),
                    userId,
                    seed.key(),
                    seed.label(),
                    seed.unit(),
                    seed.kind().name(),
                    String.join("|", seed.aliases()),
                    seed.sensitive(),
                    nonNull(d.what()),
                    nonNull(d.how()),
                    nonNull(d.timing()),
                    nonNull(d.equipment()));
        }
    }

    private MeasurementType load(UUID userId, UUID typeId) {
        return types.findByIdAndUserId(typeId, userId).orElseThrow(() -> Problems.notFound("No such measurement type"));
    }

    private static MeasurementType.Definition definition(Definition d) {
        return new MeasurementType.Definition(d.what(), d.how(), d.timing(), d.equipment());
    }

    private static Definition api(MeasurementType.Definition d) {
        return new Definition(d.what(), d.how(), d.timing(), d.equipment());
    }

    private static List<String> cleanAliases(List<String> aliases) {
        if (aliases == null) {
            return List.of();
        }
        return aliases.stream()
                .map(a -> a.strip().toLowerCase(Locale.ROOT))
                .filter(a -> !a.isEmpty())
                .distinct()
                .toList();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }
}
