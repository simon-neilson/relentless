package app.relentless.sync;

import app.relentless.sync.OverlapRules.Reading;
import app.relentless.sync.seams.DeviceMeasurement;
import app.relentless.sync.seams.DeviceProvenance;
import app.relentless.sync.seams.EntryReader;
import app.relentless.sync.seams.StoredReading;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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
 * Which of several apps' readings counts (FR-DEV-06, D74): of readings of one type from different
 * apps within half an hour, the latest ({@link OverlapRules#latestReadingsWin}). Settled here on the
 * server, across every sync and hub, so a reading is weighed against ones that came in before, and
 * every platform gets the same answer.
 *
 * <p>The reading that counts has an entry, linked {@link RefLink#OWN}. One that lost keeps its
 * dedupe key, with its value sealed on it, linked {@link RefLink#OUTRANKED} to the winner's entry,
 * and has no entry of its own, so it counts nowhere. When a reading arrives, changes or goes, the
 * readings around it are settled again, so an earlier winner that is now beaten loses its entry,
 * and a reading that lost to one that has gone gets its entry back.
 *
 * <p>A reading whose entry the user deleted in the app takes no part: their choice stands. Readings
 * merged with one logged by hand ({@link RefLink#MERGED}) take no part either; the user's own stays.
 */
@Component
class ReadingContest {

    /** The entry changes a settling makes, written later with the rest of the sync's. */
    interface Entries {
        void createReading(Hub hub, DeviceMeasurement reading, Consumer<UUID> then);

        void updateReading(UUID entryId, DeviceMeasurement reading);

        void deleteReading(UUID entryId);
    }

    /** What became of the readings that came in: counts for the sync's answer. */
    static final class Outcome {
        int created;
        int updated;
        int outranked;
    }

    /** The readings one sync brought, and the times its deletions left, to settle together. */
    static final class Round {
        private final Map<String, List<Entrant>> entrants = new LinkedHashMap<>();
        private final Map<String, List<Instant>> vacated = new LinkedHashMap<>();

        /**
         * A reading that came in, new or changed.
         *
         * @param ref its dedupe key, stored before or new
         * @param before how it was linked before, null if new
         */
        void enter(ExternalRef ref, @Nullable RefLink before, DeviceMeasurement reading, String version) {
            entrants.computeIfAbsent(ref.getRecordType(), t -> new ArrayList<>())
                    .add(new Entrant(ref, before, reading, version, before == null ? null : ref.getRecordStartAt()));
        }

        /** A reading taken at this time went, so the ones around it are weighed again. */
        void vacate(String recordType, Instant at) {
            vacated.computeIfAbsent(recordType, t -> new ArrayList<>()).add(at);
        }

        boolean isEmpty() {
            return entrants.isEmpty() && vacated.isEmpty();
        }
    }

    private record Entrant(
            ExternalRef ref,
            @Nullable RefLink before,
            DeviceMeasurement reading,
            String version,
            @Nullable Instant atBefore) {}

    /** One reading in a contest: one that came in, or one stored before. */
    private record Contestant(
            ExternalRef ref,
            Instant at,
            double value,
            @Nullable Double value2,
            @Nullable Entrant entrant) {

        Reading<UUID> reading() {
            return new Reading<>(
                    ref.getId(),
                    at,
                    value,
                    entrant == null
                            ? ref.getDataOrigin()
                            : entrant.reading().provenance().dataOrigin());
        }
    }

    private static final List<RefLink> CONTESTED = List.of(RefLink.OWN, RefLink.OUTRANKED);

    private final ExternalRefRepository refs;
    private final EntryReader entryReader;
    private final HealthConnectTypes types;

    ReadingContest(ExternalRefRepository refs, EntryReader entryReader, HealthConnectTypes types) {
        this.refs = refs;
        this.entryReader = entryReader;
        this.types = types;
    }

    /** Settles a round. Called inside the sync's transaction, bound to the user. */
    Outcome settle(UUID userId, Round round, Entries entries) {
        Outcome outcome = new Outcome();
        Set<String> recordTypes = new HashSet<>(round.entrants.keySet());
        recordTypes.addAll(round.vacated.keySet());
        recordTypes.stream()
                .sorted()
                .forEach(recordType -> new Settling(
                                userId,
                                recordType,
                                round.entrants.getOrDefault(recordType, List.of()),
                                entries,
                                outcome)
                        .run(round.vacated.getOrDefault(recordType, List.of())));
        return outcome;
    }

    /** One type's contest. */
    private final class Settling {
        private final UUID userId;
        private final String recordType;
        private final List<Entrant> entrants;
        private final Entries entries;
        private final Outcome outcome;
        private final Map<UUID, UUID> entityOf = new HashMap<>();
        private final Map<UUID, List<Consumer<UUID>>> waiting = new HashMap<>();

        Settling(UUID userId, String recordType, List<Entrant> entrants, Entries entries, Outcome outcome) {
            this.userId = userId;
            this.recordType = recordType;
            this.entrants = entrants;
            this.entries = entries;
            this.outcome = outcome;
        }

        void run(List<Instant> vacated) {
            List<Instant> times = new ArrayList<>(vacated);
            for (Entrant entrant : entrants) {
                times.add(entrant.reading().at());
                if (entrant.atBefore() != null) {
                    times.add(entrant.atBefore());
                }
            }
            List<Contestant> contestants = new ArrayList<>();
            for (Entrant entrant : entrants) {
                contestant(entrant).ifPresent(contestants::add);
            }
            for (ExternalRef ref : around(times)) {
                stored(ref).ifPresent(contestants::add);
            }
            if (contestants.isEmpty()) {
                return;
            }
            Map<UUID, UUID> counts = OverlapRules.latestReadingsWin(
                    contestants.stream().map(Contestant::reading).toList());
            contestants.sort(Comparator.comparing(Contestant::at));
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
         * The stored readings of the type near these times, out to every reading that could change
         * how they're settled: a reading counts for every one it beats, and they for theirs.
         */
        private List<ExternalRef> around(List<Instant> times) {
            Set<UUID> coming = new HashSet<>();
            entrants.forEach(entrant -> coming.add(entrant.ref().getId()));
            Map<UUID, ExternalRef> found = new LinkedHashMap<>();
            Instant from = times.stream().min(Comparator.naturalOrder()).orElseThrow();
            Instant to = times.stream().max(Comparator.naturalOrder()).orElseThrow();
            while (true) {
                Instant lo = from.minus(OverlapRules.SAME_READING);
                Instant hi = to.plus(OverlapRules.SAME_READING);
                for (ExternalRef ref : refs.findByUserIdAndRecordTypeAndEntityTypeAndLinkInAndRecordStartAtBetween(
                        userId, recordType, SyncIngestService.MEASUREMENT, CONTESTED, lo, hi)) {
                    if (!coming.contains(ref.getId())) {
                        found.putIfAbsent(ref.getId(), ref);
                    }
                }
                Instant first = from;
                Instant last = to;
                for (ExternalRef ref : found.values()) {
                    first = ref.getRecordStartAt().isBefore(first) ? ref.getRecordStartAt() : first;
                    last = ref.getRecordStartAt().isAfter(last) ? ref.getRecordStartAt() : last;
                }
                if (first.equals(from) && last.equals(to)) {
                    return List.copyOf(found.values());
                }
                from = first;
                to = last;
            }
        }

        private Optional<Contestant> contestant(Entrant entrant) {
            if (entrant.before() == RefLink.OWN) {
                Optional<StoredReading> entry =
                        entryReader.deviceReading(userId, entrant.ref().getEntityId());
                if (entry.isEmpty() || entry.get().deleted()) {
                    // The user deleted it in the app: it stays deleted, and takes no part.
                    point(entrant, RefLink.OWN, entrant.ref().getEntityId());
                    outcome.updated++;
                    return Optional.empty();
                }
            }
            DeviceMeasurement reading = entrant.reading();
            return Optional.of(new Contestant(entrant.ref(), reading.at(), reading.value(), reading.value2(), entrant));
        }

        private Optional<Contestant> stored(ExternalRef ref) {
            BigDecimal value = ref.getReadingValue();
            BigDecimal value2 = ref.getReadingValue2();
            if (ref.getLink() == RefLink.OWN) {
                Optional<StoredReading> entry = entryReader.deviceReading(userId, ref.getEntityId());
                if (entry.isEmpty() || entry.get().deleted()) {
                    return Optional.empty();
                }
                if (value == null) {
                    // Stored before readings kept their value: it's on the entry. Kept from now on.
                    ref.setReading(entry.get().value(), entry.get().value2());
                    refs.save(ref);
                    return Optional.of(new Contestant(
                            ref,
                            ref.getRecordStartAt(),
                            entry.get().value(),
                            entry.get().value2(),
                            null));
                }
            }
            if (value == null) {
                return Optional.empty();
            }
            return Optional.of(new Contestant(
                    ref,
                    ref.getRecordStartAt(),
                    value.doubleValue(),
                    value2 == null ? null : value2.doubleValue(),
                    null));
        }

        private void wins(Contestant contestant) {
            ExternalRef ref = contestant.ref();
            Entrant entrant = contestant.entrant();
            if (entrant == null) {
                if (ref.getLink() == RefLink.OWN) {
                    known(ref.getId(), ref.getEntityId());
                    return;
                }
                // It lost to a reading that has changed or gone: it counts again.
                entries.createReading(hubOf(ref), storedReading(contestant), id -> {
                    ref.relink(RefLink.OWN, id);
                    refs.save(ref);
                    known(ref.getId(), id);
                });
                return;
            }
            if (entrant.before() == RefLink.OWN) {
                entries.updateReading(ref.getEntityId(), entrant.reading());
                point(entrant, RefLink.OWN, ref.getEntityId());
                known(ref.getId(), ref.getEntityId());
                outcome.updated++;
                return;
            }
            entries.createReading(hubOf(ref), entrant.reading(), id -> {
                point(entrant, RefLink.OWN, id);
                known(ref.getId(), id);
            });
            if (entrant.before() == null) {
                outcome.created++;
            } else {
                outcome.updated++;
            }
        }

        private void loses(Contestant contestant, UUID winner) {
            ExternalRef ref = contestant.ref();
            Entrant entrant = contestant.entrant();
            boolean hadEntry = entrant == null ? ref.getLink() == RefLink.OWN : entrant.before() == RefLink.OWN;
            if (hadEntry) {
                entries.deleteReading(ref.getEntityId());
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
            DeviceMeasurement reading = entrant.reading();
            ExternalRef ref = entrant.ref();
            ref.point(
                    SyncIngestService.MEASUREMENT,
                    entityId,
                    link,
                    entrant.version(),
                    reading.at(),
                    reading.at(),
                    reading.provenance().dataOrigin(),
                    reading.provenance().device());
            ref.setReading(reading.value(), reading.value2());
            refs.save(ref);
        }

        private DeviceMeasurement storedReading(Contestant contestant) {
            ExternalRef ref = contestant.ref();
            String measurementType = types.find(recordType)
                    .map(DataType::measurementType)
                    .orElseThrow(() -> new IllegalStateException("Not a measurement type: " + recordType));
            return new DeviceMeasurement(
                    ref.getExternalId(),
                    measurementType,
                    contestant.at(),
                    contestant.value(),
                    contestant.value2(),
                    new DeviceProvenance(ref.getDataOrigin(), ref.getDevice()));
        }
    }

    private static Hub hubOf(ExternalRef ref) {
        return Hub.ofId(ref.getSource()).orElseThrow(() -> new IllegalStateException("Not a hub: " + ref.getSource()));
    }
}
