package app.relentless.auth;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The API is a stateless JWT resource server (SPEC §9.3). Everything needs a valid access token
 * except sign-in, the health check and, outside production, the API docs.
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class SecurityConfig {

    private static final long HSTS_MAX_AGE_SECONDS = 31_536_000;

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
        return http
                // Clients send bearer tokens, never cookies, so cross-site request forgery doesn't apply.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests.requestMatchers(
                                "/api/v1/auth/google/link",
                                "/api/v1/auth/apple/link",
                                "/api/v1/auth/browser/link",
                                "/api/v1/auth/methods")
                        .authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/**")
                        .permitAll()
                        // Sign-in through the browser starts with a plain link (D59).
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/auth/providers",
                                "/api/v1/auth/browser/*/start",
                                "/api/v1/auth/demo",
                                // The update check, so the sign-in screen can be stopped too (FR-UPD-01).
                                "/api/v1/app/version")
                        .permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**")
                        .permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .permitAll()
                        .requestMatchers("/error")
                        .permitAll()
                        // Which phone app may use this address's passkeys (FR-KEY-03).
                        .requestMatchers(HttpMethod.GET, "/.well-known/assetlinks.json")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer.jwt(Customizer.withDefaults()))
                .headers(headers -> headers.httpStrictTransportSecurity(
                        hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(HSTS_MAX_AGE_SECONDS)))
                .build();
    }
}
