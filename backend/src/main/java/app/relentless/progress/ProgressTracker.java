package app.relentless.progress;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Keeps how far each followed request has got, so the app can poll it while it waits
 * (NFR-UX-11). The app names a request with a token of its own making, passed as {@code
 * ?progress=}, and polls {@code GET /api/v1/progress/{token}}.
 *
 * <p>It's held in memory: it's only ever a few numbers, it matters only while the request runs, and
 * writing it to the database from inside the request's transaction would need a second one. A
 * poll that reaches another instance finds nothing, and the app shows the step as under way.
 */
@Component
public class ProgressTracker {

    /** How long a request's progress is kept after it was last reported. */
    static final Duration KEEP = Duration.ofMinutes(15);

    private record Entry(UUID userId, RequestProgress progress, Instant updatedAt) {}

    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    public ProgressTracker(Clock clock) {
        this.clock = clock;
    }

    /**
     * Starts following a request of these {@code steps}. Returns {@link ProgressReporter#NONE} when
     * there's no token, or another user already has it.
     */
    public Followed follow(UUID userId, UUID token, List<ProgressStage> steps) {
        if (token == null || steps.isEmpty()) {
            return new Followed(this, null, null, steps);
        }
        sweep();
        Entry existing = entries.get(token);
        if (existing != null && !existing.userId().equals(userId)) {
            return new Followed(this, null, null, steps);
        }
        Followed followed = new Followed(this, userId, token, steps);
        followed.put(new RequestProgress(steps.getFirst(), 1, steps.size(), 0, 0, null, false));
        return followed;
    }

    /** The request's progress, if it's this user's and still kept here. */
    public Optional<RequestProgress> get(UUID userId, UUID token) {
        Entry entry = entries.get(token);
        if (entry == null || !entry.userId().equals(userId)) {
            return Optional.empty();
        }
        return Optional.of(entry.progress());
    }

    private void sweep() {
        Instant cutoff = clock.instant().minus(KEEP);
        entries.values().removeIf(e -> e.updatedAt().isBefore(cutoff));
    }

    /**
     * A followed request. Close it when the request ends, so a poll after that says it finished.
     * Steps may be skipped: starting a later one moves straight to it.
     */
    public static final class Followed implements ProgressReporter, AutoCloseable {

        private final ProgressTracker tracker;
        private final UUID userId;
        private final UUID token;
        private final List<ProgressStage> steps;
        private volatile RequestProgress current;

        private Followed(ProgressTracker tracker, UUID userId, UUID token, List<ProgressStage> steps) {
            this.tracker = tracker;
            this.userId = userId;
            this.token = token;
            this.steps = List.copyOf(steps);
        }

        @Override
        public void stage(ProgressStage stage, int total) {
            int index = steps.indexOf(stage);
            if (index < 0) {
                return;
            }
            put(new RequestProgress(stage, index + 1, steps.size(), 0, Math.max(0, total), null, false));
        }

        @Override
        public void advance(int done, String detail) {
            RequestProgress now = current;
            if (now == null) {
                return;
            }
            int clamped = now.total() == 0 ? 0 : Math.clamp(done, 0, now.total());
            put(new RequestProgress(now.stage(), now.step(), now.steps(), clamped, now.total(), detail, false));
        }

        @Override
        public void close() {
            RequestProgress now = current;
            if (now != null) {
                put(new RequestProgress(now.stage(), now.step(), now.steps(), now.total(), now.total(), null, true));
            }
        }

        private void put(RequestProgress progress) {
            if (token == null) {
                return;
            }
            current = progress;
            tracker.entries.put(token, new Entry(userId, progress, tracker.clock.instant()));
        }
    }
}
