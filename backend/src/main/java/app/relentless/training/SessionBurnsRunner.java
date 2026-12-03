package app.relentless.training;

import app.relentless.common.crypto.KeyUnlock;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Works through the burns still to estimate on the server, a batch at a time, so they finish
 * without the app staying open (FR-TRN-14, FR-TRN-26). The app starts it after loading past
 * training and when it opens, and reads how many remain.
 */
@Component
class SessionBurnsRunner implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(SessionBurnsRunner.class);

    /** Batches in a row that estimate nothing before it stops, such as when AI is paused. */
    static final int IDLE_ROUNDS = 3;

    private final SessionBurns burns;
    private final ExecutorService background = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<UUID> active = ConcurrentHashMap.newKeySet();
    private final Duration pause;

    SessionBurnsRunner(SessionBurns burns, @Value("${relentless.training.burns-pause:PT5S}") Duration pause) {
        this.burns = burns;
        this.pause = pause;
    }

    /** Starts working through your burns here, unless it already is; returns where it stands. */
    WorkoutApi.SessionBurnsStatus start(UUID userId) {
        if (burns.pendingCount(userId) > 0 && active.add(userId)) {
            background.submit(KeyUnlock.carry(() -> run(userId)));
        }
        return status(userId);
    }

    WorkoutApi.SessionBurnsStatus status(UUID userId) {
        return new WorkoutApi.SessionBurnsStatus(active.contains(userId), burns.pendingCount(userId));
    }

    private void run(UUID userId) {
        try {
            int idle = 0;
            while (idle < IDLE_ROUNDS) {
                WorkoutApi.SessionBurnsResponse round = burns.estimatePending(userId);
                if (round.remaining() == 0) {
                    break;
                }
                if (round.estimated() > 0) {
                    idle = 0;
                } else {
                    idle++;
                    Thread.sleep(pause);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log.warn("Session burns stopped: {}", e.getClass().getSimpleName());
        } finally {
            active.remove(userId);
        }
    }

    @Override
    public void destroy() {
        background.shutdownNow();
    }
}
