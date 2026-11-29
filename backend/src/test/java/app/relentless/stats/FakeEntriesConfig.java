package app.relentless.stats;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Puts {@link FakeEntries} in place of the entries model for the stats API tests. */
@TestConfiguration(proxyBeanMethods = false)
public class FakeEntriesConfig {

    @Bean
    FakeEntries fakeEntries() {
        return new FakeEntries();
    }
}
