package app.relentless.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.AuthenticationFilter;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;

/**
 * The investigator's key (SPEC FR-ADM-19, D70): the owner's investigation task reads the Problems
 * page with a key of its own, sent in {@value #HEADER}, rather than as a signed-in person. It opens
 * only the read-only {@code /api/v1/investigator} routes, and nothing else accepts it. Without the
 * right key, or while none is set ({@code INVESTIGATOR_KEY}), those routes don't exist (404).
 *
 * <p>The key lives in Secret Manager for the API, and as a network secret on the task's own cloud
 * environment, which adds it to requests outside the session, so the task's Claude never sees it.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class InvestigatorSecurity {

    static final String HEADER = "X-Relentless-Investigator";
    static final String PATHS = "/api/v1/investigator/**";
    static final String AUTHORITY = "INVESTIGATOR";

    /** The shortest key accepted, so a weak one set by mistake leaves the routes shut. */
    static final int MIN_KEY_LENGTH = 32;

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 10)
    SecurityFilterChain investigatorRoutes(
            HttpSecurity http, @Value("${relentless.investigation.investigator-key:}") String key) throws Exception {
        String configured = key.strip();
        byte @Nullable [] expected = configured.length() >= MIN_KEY_LENGTH ? sha256(configured) : null;
        AuthenticationFilter keyFilter = new AuthenticationFilter(new KeyCheck(expected), InvestigatorSecurity::keyOf);
        keyFilter.setFailureHandler((request, response, e) -> response.sendError(HttpServletResponse.SC_NOT_FOUND));
        keyFilter.setSuccessHandler((request, response, authentication) -> {});
        // Nothing here is reached with a cookie, and only GET is allowed, so cross-site request
        // forgery has nothing to forge; Spring's protection stays on regardless.
        return http.securityMatcher(PATHS)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(keyFilter, AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(requests -> requests.requestMatchers(HttpMethod.GET, PATHS)
                        .hasAuthority(AUTHORITY)
                        .anyRequest()
                        .denyAll())
                // As the admin routes: to anyone else they aren't there.
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                                (request, response, e) -> response.sendError(HttpServletResponse.SC_NOT_FOUND))
                        .accessDeniedHandler(
                                (request, response, e) -> response.sendError(HttpServletResponse.SC_NOT_FOUND)))
                .build();
    }

    /** The key a request carries, for {@link KeyCheck}; none when it carries none. */
    private static @Nullable Authentication keyOf(HttpServletRequest request) {
        String sent = request.getHeader(HEADER);
        return sent == null ? null : new PreAuthenticatedAuthenticationToken("investigator", sent.strip());
    }

    /** Accepts the investigator's key, compared in constant time, and nothing else. */
    static final class KeyCheck implements AuthenticationManager {

        private final byte @Nullable [] expected;

        KeyCheck(byte @Nullable [] expected) {
            this.expected = expected;
        }

        @Override
        public Authentication authenticate(Authentication authentication) {
            if (expected == null || !(authentication.getCredentials() instanceof String sent)) {
                throw new BadCredentialsException("No investigator key is set");
            }
            if (!MessageDigest.isEqual(expected, sha256(sent))) {
                throw new BadCredentialsException("Not the investigator's key");
            }
            return new PreAuthenticatedAuthenticationToken(
                    "investigator", null, List.of(new SimpleGrantedAuthority(AUTHORITY)));
        }
    }

    static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always there", e);
        }
    }
}
