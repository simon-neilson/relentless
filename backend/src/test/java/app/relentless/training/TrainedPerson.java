package app.relentless.training;

import static app.relentless.training.LiveSessionIntegrationTest.PUSH_WEEK_1;

import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.Instant;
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
}
