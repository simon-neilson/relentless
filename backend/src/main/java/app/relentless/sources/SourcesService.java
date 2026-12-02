package app.relentless.sources;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.sources.SourceRegistry.Source;
import app.relentless.sources.SourcesApi.ConnectSourceRequest;
import app.relentless.sources.SourcesApi.DisconnectSourceResponse;
import app.relentless.sources.SourcesApi.SourceConnectionView;
import app.relentless.sources.SourcesApi.SourceMappingItem;
import app.relentless.sources.SourcesApi.SourceRecordInput;
import app.relentless.sources.SourcesApi.SourceRecordsRequest;
import app.relentless.sources.SourcesApi.SourceRecordsResponse;
import app.relentless.sources.SourcesApi.SourceView;
import app.relentless.sources.SourcesApi.SourcesResponse;
import app.relentless.sync.SourceSessions;
import app.relentless.sync.SourceSessions.SourceSession;
import app.relentless.sync.SyncDisconnectService;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Connecting, remapping and disconnecting sources (FR-SRC-02). A connection says which of the
 * person's own session types each of a source's labels becomes; it holds type ids, so a type the
 * person renames still gets its records (FR-SRC-01). Only the labels in it are ever read.
 */
@Service
public class SourcesService {

    private static final TypeReference<List<SourceMappingItem>> MAPPING = new TypeReference<>() {};

    private final SourceRegistry registry;
    private final SourceConnectionRepository connections;
    private final SyncDisconnectService records;
    private final SourceSessions sessions;
    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final JsonMapper json;
    private final Clock clock;

    SourcesService(
            SourceRegistry registry,
            SourceConnectionRepository connections,
            SyncDisconnectService records,
            SourceSessions sessions,
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            JsonMapper json,
            Clock clock) {
        this.registry = registry;
        this.connections = connections;
        this.records = records;
        this.sessions = sessions;
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /** Every source in the registry, with your connection to each. */
    @Transactional(readOnly = true)
    public SourcesResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Map<String, SourceConnection> mine = connections.findByUserId(userId).stream()
                .collect(Collectors.toMap(SourceConnection::getSource, Function.identity()));
        return new SourcesResponse(registry.all().stream()
                .map(source -> view(source, mine.get(source.key())))
                .toList());
    }

    /** Connects a source, or changes which of your types its labels become. */
    @Transactional
    public SourcesResponse connect(UUID userId, String key, ConnectSourceRequest request) {
        rowLevelSecurity.bindUser(userId);
        Source source = source(key);
        if (!source.route().mapped()) {
            throw Problems.badRequest(source.name() + " isn't connected here: "
                    + switch (source.route()) {
                        case HUB -> "it has its own screen.";
                        case TIMER -> "it's built in.";
                        default -> "it has nothing to connect.";
                    });
        }
        if (source.route() == SourceRegistry.Route.API) {
            // INTEGRATION(sources): an API source connects through the service's own sign-in
            // (FR-SRC-07), which no source has yet.
            throw Problems.badRequest(source.name() + " connects through its own sign-in.");
        }
        List<SourceMappingItem> mapping = request.mapping();
        checkMapping(userId, mapping);
        String stored = json.writeValueAsString(mapping);
        connections
                .findByUserIdAndSource(userId, key)
                .ifPresentOrElse(
                        c -> c.setMapping(stored),
                        () -> connections.save(
                                new SourceConnection(UUID.randomUUID(), userId, key, stored, clock.instant())));
        audit.record(userId, AuditActor.USER, AuditAction.SOURCE_CONNECTED, "source", key);
        connections.flush();
        return list(userId);
    }

    /**
     * Stops reading a source and forgets its token. With {@code deleteData}, what it brought in goes
     * too; otherwise it stays as it is (FR-SRC-02).
     */
    @Transactional
    public DisconnectSourceResponse disconnect(UUID userId, String key, boolean deleteData) {
        rowLevelSecurity.bindUser(userId);
        source(key);
        connections.findByUserIdAndSource(userId, key).ifPresent(connections::delete);
        if (deleteData) {
            records.deleteSourceRecords(userId, key);
        }
        audit.record(
                userId,
                AuditActor.USER,
                deleteData ? AuditAction.SOURCE_DATA_DELETED : AuditAction.SOURCE_DISCONNECTED,
                "source",
                key);
        return new DisconnectSourceResponse(deleteData);
    }

    /**
     * Saves sessions a source on the phone recorded (FR-SRC-03). Only labels in the mapping are kept;
     * the rest are skipped, never guessed at.
     */
    @Transactional
    public SourceRecordsResponse record(UUID userId, String key, SourceRecordsRequest request) {
        rowLevelSecurity.bindUser(userId);
        Source source = source(key);
        if (source.route() != SourceRegistry.Route.PHONE_RECORD) {
            throw Problems.badRequest(source.name() + " isn't read from the phone.");
        }
        SourceConnection connection = connections
                .findByUserIdAndSource(userId, key)
                .orElseThrow(() -> Problems.conflict(source.name() + " isn't connected."));
        Map<String, SourceMappingItem> mapping = json.readValue(connection.getMapping(), MAPPING).stream()
                .collect(Collectors.toMap(SourceMappingItem::label, Function.identity(), (a, b) -> a));
        Instant latest = clock.instant().plus(Duration.ofMinutes(5));
        List<SourceSession> sessions = new ArrayList<>();
        int unmapped = 0;
        for (SourceRecordInput record : request.records()) {
            if (!record.endAt().isAfter(record.startAt()) || record.endAt().isAfter(latest)) {
                throw Problems.badRequest("A record ends after it starts, and never in the future.");
            }
            SourceMappingItem item = mapping.get(record.label());
            if (item == null) {
                unmapped++;
                continue;
            }
            sessions.add(new SourceSession(
                    record.externalId(), item.sessionTypeId(), item.name(), record.startAt(), record.endAt()));
        }
        SourceSessions.Result result = sessions.isEmpty()
                ? new SourceSessions.Result(0, 0, 0, 0, 0)
                : this.sessions.save(userId, key, source.name(), sessions);
        connection.synced(clock.instant());
        return new SourceRecordsResponse(
                result.created(), result.updated(), result.unchanged(), result.joined(), result.skipped() + unmapped);
    }

    /** Your connections, for export. The token never leaves. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return connections.findByUserId(userId).stream()
                .map(c -> Map.<String, Object>of("source", c.getSource(), "connection", connectionView(c)))
                .toList();
    }

    private Source source(String key) {
        return registry.find(key).orElseThrow(() -> Problems.notFound("There's no source " + key + "."));
    }

    private void checkMapping(UUID userId, List<SourceMappingItem> mapping) {
        Set<String> labels = new HashSet<>();
        for (SourceMappingItem item : mapping) {
            if (!labels.add(item.label())) {
                throw Problems.badRequest(item.name() + " is there twice.");
            }
        }
        Set<UUID> wanted =
                mapping.stream().map(SourceMappingItem::sessionTypeId).collect(Collectors.toSet());
        if (wanted.isEmpty()) {
            return;
        }
        @SuppressWarnings("unchecked")
        List<UUID> found = entityManager
                .createNativeQuery("""
                        select id from {h-schema}session_type
                        where user_id = :user and id in (:ids) and archived_at is null
                        """)
                .setParameter("user", userId)
                .setParameter("ids", wanted)
                .getResultList();
        if (found.size() != wanted.size()) {
            throw Problems.badRequest("Each label needs one of your session types.");
        }
    }

    private SourceView view(Source source, @Nullable SourceConnection connection) {
        return new SourceView(
                source.key(),
                source.name(),
                source.route().name(),
                source.records().stream().map(Enum::name).toList(),
                source.coachSees(),
                source.platforms(),
                source.reads(),
                source.why(),
                source.route().mapped(),
                source.termsReadOn(),
                source.termsAllow(),
                connection == null ? null : connectionView(connection));
    }

    private SourceConnectionView connectionView(SourceConnection c) {
        return new SourceConnectionView(
                c.getStatus().name(),
                json.readValue(c.getMapping(), MAPPING),
                c.getConnectedAt(),
                c.getLastSyncedAt(),
                c.getLastError());
    }
}
