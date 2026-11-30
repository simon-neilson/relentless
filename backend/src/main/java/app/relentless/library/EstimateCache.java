package app.relentless.library;

import app.relentless.logging.EntriesApi.EntryInput;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Estimates the person confirmed, kept against the phrase they used (FR-FOOD-09, D14). Claude looks
 * phrases up through its tools and reuses the numbers instead of estimating again, which keeps
 * calls short and repeat entries consistent. Every call happens inside a transaction bound to the
 * user.
 */
@Service
public class EstimateCache {

    private final EstimateCacheRepository cache;
    private final JsonMapper json;
    private final Clock clock;

    EstimateCache(EstimateCacheRepository cache, JsonMapper json, Clock clock) {
        this.cache = cache;
        this.json = json;
        this.clock = clock;
    }

    /** The confirmed estimate for exactly this phrase, if there is one. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<LibraryApi.CacheMatch> exact(UUID userId, String phrase) {
        return cache.findByUserIdAndPhraseNormalisedAndModelIsNotNull(userId, Library.normalise(phrase))
                .map(this::match);
    }

    /** Confirmed estimates whose phrase contains the query. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<LibraryApi.CacheMatch> search(UUID userId, String query) {
        String fragment = Library.normalise(query == null ? "" : query);
        if (fragment.length() < 2) {
            return List.of();
        }
        return cache
                .findTop20ByUserIdAndPhraseNormalisedContainingAndModelIsNotNullOrderByHitsDesc(userId, fragment)
                .stream()
                .limit(5)
                .map(this::match)
                .toList();
    }

    /**
     * Keeps what was logged for a phrase, replacing an earlier estimate for it. Dates aren't kept.
     * {@code model} says where the numbers came from (the nutritionist's model, or label or
     * person); only estimates with one are reused, so those made before the nutritionist aren't.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirm(UUID userId, String phrase, List<EntryInput> items, String model) {
        String key = Library.normalise(phrase);
        if (key.isEmpty() || items.isEmpty()) {
            return;
        }
        List<EntryInput> undated = items.stream()
                .map(i -> new EntryInput(
                        i.kind(),
                        null,
                        null,
                        i.description(),
                        i.provenance(),
                        i.confidence(),
                        i.assumptions(),
                        i.food(),
                        i.activity(),
                        i.measurement()))
                .toList();
        String result = json.writeValueAsString(undated);
        cache.findByUserIdAndPhraseNormalised(userId, key)
                .ifPresentOrElse(
                        e -> e.confirm(result, model, clock.instant()),
                        () -> cache.save(new EstimateCacheEntry(
                                UUID.randomUUID(), userId, key, result, model, clock.instant())));
        cache.flush();
    }

    /** Counts a reuse. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void hit(UUID userId, UUID id) {
        cache.findByIdAndUserId(id, userId).ifPresent(e -> e.hit(clock.instant()));
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<LibraryApi.CacheMatch> export(UUID userId) {
        return cache.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(this::match)
                .toList();
    }

    private LibraryApi.CacheMatch match(EstimateCacheEntry e) {
        return new LibraryApi.CacheMatch(
                e.getId(),
                e.getPhraseNormalised(),
                json.readValue(e.getResult(), new TypeReference<List<EntryInput>>() {}),
                e.getHits());
    }
}
