package app.relentless.logging;

import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.logging.EntriesApi.ChangeResult;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.EntryPatch;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Logs, changes, deletes and restores entries, each change one changeset that can be undone
 * (FR-HIST-01), and a retry with the same idempotency key gets the first result. For {@link
 * EntryService}, inside its transaction bound to the user.
 */
@Component
class EntryChanges {

    private final ConsentService consents;
    private final ChangesetService changesets;
    private final EntryContexts contexts;
    private final EntryCreation creation;
    private final EntryPatching patching;
    private final EntryStore store;
    private final EntryViews views;
    private final Clock clock;

    EntryChanges(
            ConsentService consents,
            ChangesetService changesets,
            EntryContexts contexts,
            EntryCreation creation,
            EntryPatching patching,
            EntryStore store,
            EntryViews views,
            Clock clock) {
        this.consents = consents;
        this.changesets = changesets;
        this.contexts = contexts;
        this.creation = creation;
        this.patching = patching;
        this.store = store;
        this.views = views;
        this.clock = clock;
    }

    /**
     * Saves entries as one changeset, telling {@code onSaved} how many entries are stored
     * so far, for a long save the app follows (NFR-UX-11).
     */
    ChangeResult log(UUID userId, List<EntryInput> inputs, ChangeMeta meta, IntConsumer onSaved) {
        requireHealthDataConsent(userId);
        Optional<ChangeResult> replay = views.replay(userId, meta);
        if (replay.isPresent()) {
            return replay.get();
        }
        if (inputs.isEmpty()) {
            throw Problems.badRequest("Nothing to log.");
        }
        EntryContext context = contexts.of(userId);
        Changeset changeset = changesets.open(
                userId, meta.origin(), meta.description(), meta.idempotencyKey(), meta.conversationId());
        List<EntryStore.Stored> saved = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            saved.add(creation.create(context, inputs.get(i), meta, i + 1));
            onSaved.accept(i + 1);
        }
        for (EntryStore.Stored stored : saved) {
            changesets.record(changeset, stored.type(), stored.id(), null, stored.state());
        }
        if (meta.description() == null) {
            changesets.describe(changeset, "Logged " + names(saved));
        }
        return views.result(context, changeset.getId(), saved);
    }

    /** Changes several entries as one changeset, for corrections in chat (FR-FOOD-06). */
    ChangeResult update(UUID userId, Map<UUID, EntryPatch> patches, ChangeMeta meta) {
        requireHealthDataConsent(userId);
        Optional<ChangeResult> replay = views.replay(userId, meta);
        if (replay.isPresent()) {
            return replay.get();
        }
        EntryContext context = contexts.of(userId);
        Changeset changeset = changesets.open(
                userId, meta.origin(), meta.description(), meta.idempotencyKey(), meta.conversationId());
        List<EntryStore.Stored> changed = new ArrayList<>();
        for (Map.Entry<UUID, EntryPatch> e : patches.entrySet()) {
            EntryStore.Loaded loaded = store.load(userId, e.getKey());
            if (loaded.deleted()) {
                throw Problems.conflict("That entry has been deleted. Restore it first.");
            }
            Problems.requireVersion(loaded.version(), e.getValue().expectedVersion());
            JsonNode before = loaded.state();
            EntryStore.Stored after = patching.apply(context, loaded, e.getValue());
            changesets.record(changeset, loaded.type(), loaded.id(), before, after.state());
            changed.add(after);
        }
        if (meta.description() == null) {
            changesets.describe(changeset, "Changed " + names(changed));
        }
        store.flush();
        return views.result(context, changeset.getId(), changed);
    }

    /** Refuses a change to entry {@code id} made from an older version than it's at (FR-SYNC-05). */
    void requireVersion(UUID userId, UUID id, @Nullable Long expected) {
        if (expected != null) {
            Problems.requireVersion(store.load(userId, id).version(), expected);
        }
    }

    ChangeResult setDeleted(UUID userId, List<UUID> entryIds, ChangeMeta meta, boolean delete) {
        requireHealthDataConsent(userId);
        Optional<ChangeResult> replay = views.replay(userId, meta);
        if (replay.isPresent()) {
            return replay.get();
        }
        if (entryIds.isEmpty()) {
            throw Problems.badRequest("Name the entries.");
        }
        EntryContext context = contexts.of(userId);
        List<EntryStore.Loaded> loaded =
                entryIds.stream().distinct().map(id -> store.load(userId, id)).toList();
        List<EntryStore.Loaded> toChange =
                loaded.stream().filter(l -> l.deleted() != delete).toList();
        if (toChange.isEmpty()) {
            return views.result(
                    context,
                    null,
                    loaded.stream().map(l -> store.current(userId, l.id())).toList());
        }
        Changeset changeset = changesets.open(
                userId, meta.origin(), meta.description(), meta.idempotencyKey(), meta.conversationId());
        List<EntryStore.Stored> changed = new ArrayList<>();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        for (EntryStore.Loaded l : toChange) {
            store.setDeleted(userId, l, delete, now);
            EntryStore.Stored after = store.current(userId, l.id());
            changesets.record(changeset, l.type(), l.id(), l.state(), after.state());
            changed.add(after);
        }
        if (meta.description() == null) {
            changesets.describe(changeset, (delete ? "Deleted " : "Restored ") + names(changed));
        }
        store.flush();
        return views.result(context, changeset.getId(), changed);
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw Problems.of(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }

    private static String names(List<EntryStore.Stored> stored) {
        List<String> names = stored.stream()
                .map(s -> s.state().path("description").asString(labelFor(s)))
                .toList();
        String joined = names.stream().limit(4).collect(Collectors.joining(", "));
        return names.size() > 4 ? joined + " and " + (names.size() - 4) + " more" : joined;
    }

    private static String labelFor(EntryStore.Stored s) {
        return s.entity() instanceof Measurement ? "a measurement" : "an entry";
    }
}
