package app.relentless.stats;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Puts {@link FakeEntries} in place of the entries tables for the stats API tests. */
@TestConfiguration(proxyBeanMethods = false)
public class FakeEntriesConfig {

    @Bean
    @Primary
    FakeEntries fakeEntries() {
        return new FakeEntries();
    }
}
