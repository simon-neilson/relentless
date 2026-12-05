package app.relentless.sync;

import app.relentless.sync.OverlapRules.Session;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Which of several apps' sessions counts (FR-DEV-06, D74): of workouts, or nights of sleep, from
 * different apps that overlap, the longer ({@link OverlapRules#longerSessionsWin}). Settled here on
 * the server, across every sync and hub, so a session is weighed against ones that came in before,
 * and every platform gets the same answer.
 *
 * <p>The session that counts has what it became, an activity entry or a sleep session, linked {@link
 * RefLink#OWN}. One that lost keeps its dedupe key, with its record sealed on it, linked {@link
 * RefLink#OUTRANKED} to what the winner became, and has nothing of its own, so it counts nowhere.
 * When a session arrives, changes or goes, the sessions around it are settled again, so an earlier
 * winner that is now beaten loses what it became, and one that lost to a session that has gone comes
 * back.
 *
 * <p>Workouts attached to one logged in the app ({@link RefLink#ATTACHED}) take no part: the logged
 * workout is the session. Nor does one whose entry the user deleted in the app: their choice stands.
 */
@Component
class SessionContest {

    /** The kinds of session, each settled on its own. */
    enum Kind {
        EXERCISE("exercise", SyncIngestService.ACTIVITY_ENTRY),
        SLEEP("sleep", SleepRevisionStore.ENTITY_TYPE);

        final String recordType;
        final String entityType;

        Kind(String recordType, String entityType) {
            this.recordType = recordType;
            this.entityType = entityType;
        }
    }

    /** What a session becomes and stops being, done by the sync (later, for entries). */
    interface Sessions {
        /**
         * Makes the session count: creates or updates what it becomes, points its key at it, linked
         * {@link RefLink#OWN}, with the record held, then hands on the id.
         *
         * @param before how the key was linked before, null if new
         * @param record the record as held ({@link ExternalRef#getHeldRecord})
         */
        void write(Kind kind, ExternalRef ref, @Nullable RefLink before, String record, Consumer<UUID> then);

        /** Removes what a session that counted became. */
        void remove(Kind kind, ExternalRef ref);

        /**
         * Whether a session linked {@link RefLink#OWN} still has what it became, so it takes part.
         *
         * @param arriving it came in again, new or changed
         */
        boolean takesPart(Kind kind, ExternalRef ref, boolean arriving);

        /** The record of a session stored before records were held, if it can be rebuilt. */
        Optional<String> rebuild(Kind kind, ExternalRef ref);
    }

    /** What became of the sessions that came in: counts for the sync's answer. */
    static final class Outcome {
        int created;
        int updated;
        int outranked;
    }

    /** The sessions one sync brought, and the spans its deletions left, to settle together. */
    static final class Round {
        private final Map<Kind, List<Entrant>> entrants = new EnumMap<>(Kind.class);
        private final Map<Kind, List<Span>> vacated = new EnumMap<>(Kind.class);

        /**
         * A session that came in, new or changed.
         *
         * @param ref its dedupe key, stored before or new
         * @param before how it was linked before, null if new
         * @param record the record, to hold on its key
         */
        void enter(
                Kind kind,
                ExternalRef ref,
                @Nullable RefLink before,
                Span span,
                @Nullable String origin,
                @Nullable String device,
                String version,
                String record) {
            Span spanBefore = before == null ? null : new Span(ref.getRecordStartAt(), ref.getRecordEndAt());
            entrants.computeIfAbsent(kind, k -> new ArrayList<>())
                    .add(new Entrant(ref, before, span, origin, device, version, record, spanBefore));
        }

        /** A session over this span went, so the ones around it are weighed again. */
        void vacate(Kind kind, Span span) {
            vacated.computeIfAbsent(kind, k -> new ArrayList<>()).add(span);
        }

        boolean isEmpty() {
            return entrants.isEmpty() && vacated.isEmpty();
        }
    }

    /** When a session ran. */
    record Span(Instant start, Instant end) {}

    private record Entrant(
            ExternalRef ref,
            @Nullable RefLink before,
            Span span,
            @Nullable String origin,
            @Nullable String device,
            String version,
            String record,
            @Nullable Span spanBefore) {}

    /** One session in a contest: one that came in, or one stored before. */
    private record Contestant(
            ExternalRef ref,
            Span span,
            @Nullable String record,
            @Nullable Entrant entrant) {

        Session<UUID> session() {
            String origin = entrant == null ? ref.getDataOrigin() : entrant.origin();
            // Stored before records were held, it can't come back if it lost, so it keeps counting.
            return new Session<>(ref.getId(), span.start(), span.end(), origin, record == null);
        }
    }

    private static final List<RefLink> CONTESTED = List.of(RefLink.OWN, RefLink.OUTRANKED);

    private final ExternalRefRepository refs;

    SessionContest(ExternalRefRepository refs) {
        this.refs = refs;
    }

    /** Settles a round. Called inside the sync's transaction, bound to the user. */
    Outcome settle(UUID userId, Round round, Sessions sessions) {
        Outcome outcome = new Outcome();
        for (Kind kind : Kind.values()) {
            List<Entrant> entrants = round.entrants.getOrDefault(kind, List.of());
            List<Span> vacated = round.vacated.getOrDefault(kind, List.of());
            if (!entrants.isEmpty() || !vacated.isEmpty()) {
                new Settling(userId, kind, entrants, sessions, outcome).run(vacated);
            }
        }
        return outcome;
    }

    /** One kind's contest. */
    private final class Settling {
        private final UUID userId;
        private final Kind kind;
        private final List<Entrant> entrants;
        private final Sessions sessions;
        private final Outcome outcome;
        private final Map<UUID, UUID> entityOf = new HashMap<>();
        private final Map<UUID, List<Consumer<UUID>>> waiting = new HashMap<>();

        Settling(UUID userId, Kind kind, List<Entrant> entrants, Sessions sessions, Outcome outcome) {
            this.userId = userId;
            this.kind = kind;
            this.entrants = entrants;
            this.sessions = sessions;
            this.outcome = outcome;
        }

        void run(List<Span> vacated) {
            List<Span> spans = new ArrayList<>(vacated);
            for (Entrant entrant : entrants) {
                spans.add(entrant.span());
                if (entrant.spanBefore() != null) {
                    spans.add(entrant.spanBefore());
                }
            }
            List<Contestant> contestants = new ArrayList<>();
            for (Entrant entrant : entrants) {
                contestant(entrant).ifPresent(contestants::add);
            }
            for (ExternalRef ref : around(spans)) {
                stored(ref).ifPresent(contestants::add);
            }
            if (contestants.isEmpty()) {
                return;
            }
            Map<UUID, UUID> counts = OverlapRules.longerSessionsWin(
                    contestants.stream().map(Contestant::session).toList());
            contestants.sort(Comparator.comparing((Contestant c) -> c.span().start())
                    .thenComparing(c -> c.ref().getId()));
            for (Contestant contestant : contestants) {
                if (counts.get(contestant.ref().getId()).equals(contestant.ref().getId())) {
                    wins(contestant);
                }
            }
            for (Contestant contestant : contestants) {
                UUID winner = counts.get(contestant.ref().getId());
                if (!winner.equals(contestant.ref().getId())) {
                    loses(contestant, winner);
                }
            }
        }

        /**
         * The stored sessions of the kind overlapping these spans, out to every session that could
         * change how they're settled: a session counts for every one it beats, and they for theirs.
         */
        private List<ExternalRef> around(List<Span> spans) {
            Set<UUID> coming = new HashSet<>();
            entrants.forEach(entrant -> coming.add(entrant.ref().getId()));
            Map<UUID, ExternalRef> found = new LinkedHashMap<>();
            Instant from = spans.stream()
                    .map(Span::start)
                    .min(Comparator.naturalOrder())
                    .orElseThrow();
            Instant to =
                    spans.stream().map(Span::end).max(Comparator.naturalOrder()).orElseThrow();
            while (true) {
                for (ExternalRef ref :
                        refs.findByUserIdAndRecordTypeAndEntityTypeAndLinkInAndRecordStartAtBeforeAndRecordEndAtAfter(
                                userId, kind.recordType, kind.entityType, CONTESTED, to, from)) {
                    if (!coming.contains(ref.getId())) {
                        found.putIfAbsent(ref.getId(), ref);
                    }
                }
                Instant first = from;
                Instant last = to;
                for (ExternalRef ref : found.values()) {
                    first = ref.getRecordStartAt().isBefore(first) ? ref.getRecordStartAt() : first;
                    last = ref.getRecordEndAt().isAfter(last) ? ref.getRecordEndAt() : last;
                }
                if (first.equals(from) && last.equals(to)) {
                    return List.copyOf(found.values());
                }
                from = first;
                to = last;
            }
        }

        private Optional<Contestant> contestant(Entrant entrant) {
            if (entrant.before() == RefLink.OWN && !sessions.takesPart(kind, entrant.ref(), true)) {
                // The user deleted it in the app: it stays deleted, and takes no part.
                point(entrant, RefLink.OWN, entrant.ref().getEntityId());
                outcome.updated++;
                return Optional.empty();
            }
            return Optional.of(new Contestant(entrant.ref(), entrant.span(), entrant.record(), entrant));
        }

        private Optional<Contestant> stored(ExternalRef ref) {
            Span span = new Span(ref.getRecordStartAt(), ref.getRecordEndAt());
            if (ref.getLink() == RefLink.OWN) {
                if (!sessions.takesPart(kind, ref, false)) {
                    return Optional.empty();
                }
                String record = ref.getHeldRecord();
                if (record == null) {
                    // Stored before records were held: rebuilt if it can be, and held from now on.
                    record = sessions.rebuild(kind, ref).orElse(null);
                    if (record != null) {
                        ref.setHeldRecord(record);
                        refs.save(ref);
                    }
                }
                return Optional.of(new Contestant(ref, span, record, null));
            }
            String record = ref.getHeldRecord();
            return record == null ? Optional.empty() : Optional.of(new Contestant(ref, span, record, null));
        }

        private void wins(Contestant contestant) {
            ExternalRef ref = contestant.ref();
            Entrant entrant = contestant.entrant();
            if (entrant == null) {
                if (ref.getLink() == RefLink.OWN) {
                    known(ref.getId(), ref.getEntityId());
                    return;
                }
                // It lost to a session that has changed or gone: it counts again.
                sessions.write(kind, ref, RefLink.OUTRANKED, contestant.record(), id -> known(ref.getId(), id));
                return;
            }
            sessions.write(kind, ref, entrant.before(), entrant.record(), id -> known(ref.getId(), id));
            if (entrant.before() == null) {
                outcome.created++;
            } else {
                outcome.updated++;
            }
        }

        private void loses(Contestant contestant, UUID winner) {
            ExternalRef ref = contestant.ref();
            Entrant entrant = contestant.entrant();
            boolean counted = entrant == null ? ref.getLink() == RefLink.OWN : entrant.before() == RefLink.OWN;
            if (counted) {
                sessions.remove(kind, ref);
            }
            if (entrant != null) {
                outcome.outranked++;
            }
            whenKnown(winner, entityId -> {
                if (entrant != null) {
                    point(entrant, RefLink.OUTRANKED, entityId);
                } else if (ref.getLink() != RefLink.OUTRANKED
                        || !ref.getEntityId().equals(entityId)) {
                    ref.relink(RefLink.OUTRANKED, entityId);
                    refs.save(ref);
                }
            });
        }

        private void known(UUID refId, UUID entityId) {
            entityOf.put(refId, entityId);
            List<Consumer<UUID>> then = waiting.remove(refId);
            if (then != null) {
                then.forEach(next -> next.accept(entityId));
            }
        }

        private void whenKnown(UUID refId, Consumer<UUID> then) {
            UUID entityId = entityOf.get(refId);
            if (entityId != null) {
                then.accept(entityId);
            } else {
                waiting.computeIfAbsent(refId, id -> new ArrayList<>()).add(then);
            }
        }

        private void point(Entrant entrant, RefLink link, UUID entityId) {
            ExternalRef ref = entrant.ref();
            ref.point(
                    kind.entityType,
                    entityId,
                    link,
                    entrant.version(),
                    entrant.span().start(),
                    entrant.span().end(),
                    entrant.origin(),
                    entrant.device());
            ref.setHeldRecord(entrant.record());
            refs.save(ref);
        }
    }
}
