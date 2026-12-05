package app.relentless.appversion;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Reading relentless-version.json (SPEC FR-UPD-02). */
class PublishedBuildsTest {

    private static final String PUBLISHED = """
            {
              "android": {"versionCode": 29412345, "versionName": "0.1.0", "commit": "abc1234",
                          "builtAt": "2026-12-05T11:00:00Z"},
              "wear": {"versionCode": 29412345, "versionName": "0.1.0"},
              "somethingNew": {"versionCode": 1}
            }
            """;

    @Test
    void readsEachAppAndPassesOverWhatItDoesntKnow() {
        var read = PublishedBuilds.parse(PUBLISHED);

        assertThat(read).containsOnlyKeys(AppPlatform.ANDROID, AppPlatform.WEAR);
        assertThat(read.get(AppPlatform.ANDROID))
                .isEqualTo(new PublishedBuilds.Published(
                        29412345, "0.1.0", "abc1234", Instant.parse("2026-12-05T11:00:00Z")));
        assertThat(read.get(AppPlatform.WEAR).commit()).isNull();
    }

    @Test
    void somethingThatIsntItReadsAsNothing() {
        assertThat(PublishedBuilds.parse("<html>not found</html>")).isEmpty();
        assertThat(PublishedBuilds.parse("[]")).isEmpty();
        assertThat(PublishedBuilds.parse("{\"android\": {\"versionCode\": -3}}"))
                .isEmpty();
    }

    @Test
    void readsAtMostOncePerRefreshAndKeepsTheLastCopyWhenItCantRead() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T11:00:00Z"));
        List<String> answers = new ArrayList<>(List.of(PUBLISHED));
        answers.add(null);
        List<URI> asked = new ArrayList<>();
        PublishedBuilds builds = new PublishedBuilds(properties(), clock, url -> {
            asked.add(url);
            return answers.removeFirst();
        });

        assertThat(builds.latest(AppPlatform.ANDROID))
                .map(PublishedBuilds.Published::build)
                .contains(29412345L);
        clock.add(Duration.ofMinutes(5));
        assertThat(builds.latest(AppPlatform.WEAR)).isPresent();
        assertThat(asked).hasSize(1);

        // The next read fails: the last copy stands.
        clock.add(Duration.ofMinutes(6));
        assertThat(builds.latest(AppPlatform.ANDROID))
                .map(PublishedBuilds.Published::build)
                .contains(29412345L);
        assertThat(asked).hasSize(2);
        assertThat(builds.latest(AppPlatform.IOS)).isEmpty();
    }

    @Test
    void withNoAddressNothingIsReadOrKnown() {
        AppVersionProperties none = new AppVersionProperties(URI.create(""), null, null, null, null);
        PublishedBuilds builds = new PublishedBuilds(none, Clock.systemUTC(), url -> {
            throw new AssertionError("Nothing should be read");
        });

        assertThat(builds.latest(AppPlatform.ANDROID)).isEmpty();
    }

    private static AppVersionProperties properties() {
        return new AppVersionProperties(
                URI.create("https://example.test/relentless-version.json"),
                Duration.ofMinutes(10),
                Duration.ofSeconds(5),
                Map.of(),
                Map.of());
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void add(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
