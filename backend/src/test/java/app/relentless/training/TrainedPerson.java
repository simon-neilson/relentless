package app.relentless.training;

import static app.relentless.training.LiveSessionIntegrationTest.PUSH_WEEK_1;
import static app.relentless.training.SessionLog.s;

import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** A consented person with a block and one finished Push session, for tests outside training. */
public final class TrainedPerson {

    public final TestUser user;
    public final String sessionId;

    private TrainedPerson(TestUser user, String sessionId) {
        this.user = user;
        this.sessionId = sessionId;
    }

    /** Logs week 1's Push session at the given time. */
    public static TrainedPerson withPushAt(TestApi api, Instant at) {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 1").get("sessions").get(0).get("id").stringValue();
        JsonNode done = new SessionLog(f).session(push, 1, at, PUSH_WEEK_1);
        return new TrainedPerson(f.user, done.get("id").stringValue());
    }

    /**
     * Logs week 1's Pull session at the given time: one set of its first exercise, and one of
     * assisted pull-ups, which count bodyweight (FR-TRN-22), at a made-up 100 kg.
     */
    public static TrainedPerson withAssistedPullUpsAt(TestApi api, Instant at) {
        TrainingFixture f = TrainingFixture.library(api);
        String pull = f.createBlock("Block 1").get("sessions").get(1).get("id").stringValue();
        SessionLog log = new SessionLog(f);
        JsonNode live = log.start(pull, 1, at);
        live = log.set(live, 0, 1, s("50", 10));
        live = log.set(live, 2, 1, s("30", 8), Map.of("bodyweightKg", 100));
        JsonNode done = log.finish(live, at.plus(Duration.ofMinutes(40)));
        return new TrainedPerson(f.user, done.get("id").stringValue());
    }
}
