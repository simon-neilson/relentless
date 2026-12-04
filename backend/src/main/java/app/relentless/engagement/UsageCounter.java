package app.relentless.engagement;

import app.relentless.problems.ProblemReports;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Counts each signed-in request that succeeded against its function (FR-ADM-05), and records each
 * one the server failed as a problem (FR-ADM-15). Counting never changes or fails a request: a
 * problem is logged, without anything about the person, and the request goes on.
 */
@Configuration
class UsageCounter implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(UsageCounter.class);

    private final FunctionRegistry registry;
    private final UsageDays days;
    private final ProblemReports problems;

    UsageCounter(FunctionRegistry registry, UsageDays days, ProblemReports problems) {
        this.registry = registry;
        this.days = days;
        this.problems = problems;
    }

    @Override
    public void addInterceptors(InterceptorRegistry interceptors) {
        interceptors
                .addInterceptor(new AsyncHandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        registry.match(request.getMethod(), request.getRequestURI())
                                .ifPresent(m -> CurrentFunction.set(m.function().id()));
                        return true;
                    }

                    @Override
                    public void afterConcurrentHandlingStarted(
                            HttpServletRequest request, HttpServletResponse response, Object handler) {
                        CurrentFunction.clear();
                    }

                    @Override
                    public void afterCompletion(
                            HttpServletRequest request,
                            HttpServletResponse response,
                            Object handler,
                            @Nullable Exception ex) {
                        CurrentFunction.clear();
                        count(request, response, ex);
                    }
                })
                .addPathPatterns("/api/v1/**");
    }

    void count(HttpServletRequest request, HttpServletResponse response, @Nullable Exception ex) {
        if (ex != null || response.getStatus() >= 500) {
            serverFailed(request, ex != null && response.getStatus() < 500 ? 500 : response.getStatus());
            return;
        }
        if (response.getStatus() >= 400) {
            return;
        }
        UUID userId = signedIn();
        if (userId == null) {
            return;
        }
        Optional<FunctionRegistry.Match> match = registry.match(request.getMethod(), request.getRequestURI());
        if (match.isEmpty()) {
            log.warn(
                    "No function for {} {}",
                    request.getMethod(),
                    request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
            return;
        }
        try {
            days.count(
                    userId,
                    match.get().function().id(),
                    Client.of(request.getHeader(Client.HEADER)),
                    match.get().active());
        } catch (RuntimeException e) {
            log.warn(
                    "Couldn't count a request to {}: {}",
                    match.get().function().id(),
                    e.getClass().getSimpleName());
        }
    }

    /** A request the server failed: recorded as a problem against its function (FR-ADM-15). */
    private void serverFailed(HttpServletRequest request, int status) {
        UUID userId = signedIn();
        if (userId == null) {
            return;
        }
        String function = registry.match(request.getMethod(), request.getRequestURI())
                .map(m -> m.function().id())
                .orElse("unknown");
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        try {
            problems.recordServer(
                    userId,
                    function,
                    request.getMethod(),
                    pattern != null ? pattern.toString() : request.getRequestURI(),
                    status);
        } catch (RuntimeException e) {
            log.warn(
                    "Couldn't record a failed request to {}: {}",
                    function,
                    e.getClass().getSimpleName());
        }
    }

    private static @Nullable UUID signedIn() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken auth)) {
            return null;
        }
        try {
            String subject = auth.getToken().getSubject();
            return subject == null ? null : UUID.fromString(subject);
        } catch (IllegalArgumentException notAUserId) {
            return null;
        }
    }
}
