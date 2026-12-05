package app.relentless.settings;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The server's "today" for a person runs until their day ends, not until midnight (SPEC §5.1), with
 * the clock pinned in the hours between, whenever the test runs.
 */
class UserDayIntegrationTest extends IntegrationTest {

    private static final ZoneId ZONE = ZoneId.of(TestApi.TIMEZONE);

    @Autowired
    private UserDay days;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Test
    void afterMidnightButBeforeTheDayEndsItIsStillYesterday() {
        Instant smallHours = nextSmallHours();
        clock.pin(smallHours);
        LocalDate calendarDate = smallHours.atZone(ZONE).toLocalDate();
        TestUser user = api.registerUser();

        assertThat(days.today(user.id())).isEqualTo(calendarDate.minusDays(1));
        assertThat(bound(user, () -> days.todayBound(user.id()))).isEqualTo(calendarDate.minusDays(1));
        assertThat(bound(user, () -> days.dayOfBound(user.id(), smallHours))).isEqualTo(calendarDate.minusDays(1));
    }

    @Test
    void theDayTurnsWhenThePersonSaysTheirDayEnds() {
        Instant smallHours = nextSmallHours();
        clock.pin(smallHours);
        LocalDate calendarDate = smallHours.atZone(ZONE).toLocalDate();
        TestUser user = api.registerUser();
        assertThat(api.patch("/api/v1/settings", user.accessToken(), Map.of("day.cutoffHour", 1)))
                .hasStatusOk();

        assertThat(days.today(user.id())).isEqualTo(calendarDate);
    }

    private <T> T bound(TestUser user, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(user.id());
            return work.get();
        });
    }
}
