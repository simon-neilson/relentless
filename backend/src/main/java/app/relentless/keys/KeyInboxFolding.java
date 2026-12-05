package app.relentless.keys;

import app.relentless.common.crypto.KeyInbox;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Folds in a Private account's inbox before a request that brings its key does its own work
 * (FR-KEY-07), so what arrived while it was locked counts as if it arrived now. A request without
 * the key skips it, and folding never fails the request.
 */
@Configuration
class KeyInboxFolding implements WebMvcConfigurer {

    private final KeyInbox inbox;

    KeyInboxFolding(KeyInbox inbox) {
        this.inbox = inbox;
    }

    @Override
    public void addInterceptors(InterceptorRegistry interceptors) {
        interceptors
                .addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        UUID userId = signedIn();
                        if (userId != null) {
                            inbox.foldIfUnlocking(userId);
                        }
                        return true;
                    }
                })
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns("/api/v1/auth/**");
    }

    private static UUID signedIn() {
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
