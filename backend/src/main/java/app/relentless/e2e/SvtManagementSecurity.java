package app.relentless.e2e;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Lets the load tests read the API's metrics (TEST-STRATEGY §5.5): only requests to the management
 * port, which only the {@code svt} profile opens and its compose file publishes only to the runner.
 * The API's own port is unchanged, so metrics stay hidden there. Refuses to start with prod.
 */
@Configuration(proxyBeanMethods = false)
@Profile("svt")
class SvtManagementSecurity {

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain svtManagement(
            HttpSecurity http, Environment environment, @Value("${management.server.port}") int port) throws Exception {
        E2eGuard.refuseProd(environment);
        return http.securityMatcher(request -> request.getLocalPort() == port)
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .build();
    }
}
