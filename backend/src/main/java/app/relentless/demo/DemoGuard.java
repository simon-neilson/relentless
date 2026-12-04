package app.relentless.demo;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * What a demo account can't do (SPEC FR-ACC-12). A demo is shared by anyone with the link and holds
 * made-up data, so nothing real may reach it and nobody may lock others out of it: no phone sync,
 * body photos, files, bank files or outside connections, no Google or Apple link, own AI or key,
 * and no deleting it or signing its other devices out. Everything else works as in any account, and what people change
 * stays for the next person.
 *
 * <p>It also keeps the demo's simulated sources sending while someone uses it: at most every ten
 * minutes, a request fills in what they'd have sent since the last time.
 */
@Configuration
class DemoGuard implements WebMvcConfigurer {

    static final String NOT_IN_DEMO = "That isn't available in a demo account.";

    private static final Set<String> WRITES = Set.of("POST", "PUT", "PATCH", "DELETE");

    /** Each rule: the methods it covers, and the paths. */
    private record Rule(Set<String> methods, String path) {}

    private static final List<Rule> REFUSED = List.of(
            new Rule(WRITES, "/api/v1/sync/health-connect"),
            new Rule(WRITES, "/api/v1/sync/healthkit"),
            new Rule(WRITES, "/api/v1/sources/**"),
            new Rule(WRITES, "/api/v1/body-photos/**"),
            new Rule(WRITES, "/api/v1/body-photos"),
            new Rule(WRITES, "/api/v1/imports/**"),
            new Rule(WRITES, "/api/v1/imports"),
            new Rule(WRITES, "/api/v1/context/uploads/**"),
            new Rule(WRITES, "/api/v1/context/uploads"),
            new Rule(WRITES, "/api/v1/me/dataset/import"),
            new Rule(WRITES, "/api/v1/training/history/import"),
            new Rule(WRITES, "/api/v1/auth/google/link"),
            new Rule(WRITES, "/api/v1/auth/apple/link"),
            new Rule(WRITES, "/api/v1/auth/browser/link"),
            new Rule(WRITES, "/api/v1/money/imports"),
            new Rule(WRITES, "/api/v1/money/imports/**"),
            new Rule(WRITES, "/api/v1/exercises/import"),
            new Rule(WRITES, "/api/v1/ai/own/**"),
            new Rule(WRITES, "/api/v1/ai/own"),
            new Rule(WRITES, "/api/v1/me/key/**"),
            new Rule(WRITES, "/api/v1/me/shares"),
            new Rule(WRITES, "/api/v1/me/shares/**"),
            new Rule(WRITES, "/api/v1/me/manager/**"),
            new Rule(WRITES, "/api/v1/me/manager"),
            new Rule(WRITES, "/api/v1/people/**"),
            new Rule(Set.of("DELETE"), "/api/v1/me"),
            new Rule(Set.of("DELETE"), "/api/v1/me/sessions/*"));

    private static final Duration TOP_UP_EVERY = Duration.ofMinutes(10);
    private static final Logger log = LoggerFactory.getLogger(DemoGuard.class);

    private final AntPathMatcher paths = new AntPathMatcher();
    private final ObjectProvider<DemoService> demos;
    private final Cache<UUID, Boolean> toppedUp = Caffeine.newBuilder()
            .expireAfterWrite(TOP_UP_EVERY)
            .maximumSize(1000)
            .build();

    DemoGuard(ObjectProvider<DemoService> demos) {
        this.demos = demos;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        if (!(SecurityContextHolder.getContext().getAuthentication()
                                        instanceof JwtAuthenticationToken auth)
                                || !isDemo(auth)) {
                            return true;
                        }
                        if (refused(request.getMethod(), request.getRequestURI())) {
                            throw Problems.of(HttpStatus.FORBIDDEN, NOT_IN_DEMO);
                        }
                        String subject = auth.getToken().getSubject();
                        if (subject != null) {
                            topUp(UUID.fromString(subject));
                        }
                        return true;
                    }
                })
                .addPathPatterns("/api/v1/**");
    }

    boolean refused(String method, String path) {
        return REFUSED.stream().anyMatch(rule -> rule.methods().contains(method) && paths.match(rule.path(), path));
    }

    private void topUp(UUID userId) {
        if (toppedUp.asMap().putIfAbsent(userId, Boolean.TRUE) != null) {
            return;
        }
        try {
            demos.getObject().topUp(userId);
        } catch (RuntimeException e) {
            log.warn("Couldn't top up demo account {}", userId, e);
        }
    }

    private static boolean isDemo(JwtAuthenticationToken auth) {
        return Boolean.TRUE.equals(auth.getToken().getClaimAsBoolean(CurrentUser.DEMO_CLAIM));
    }
}
