package app.relentless.sharing;

import app.relentless.common.web.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * While the switch is off, every sharing route answers as if it didn't exist (SPEC FR-SHR-12), and
 * the manager's routes do too for anyone without the role (FR-SHR-01), as admin routes do. Signing
 * in is Spring Security's job, so an anonymous call is still 401.
 */
@Configuration
class SharingGuard implements WebMvcConfigurer {

    private final SharingProperties properties;
    private final ManagerAccess access;

    SharingGuard(SharingProperties properties, ManagerAccess access) {
        this.properties = properties;
        this.access = access;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                            throws NoResourceFoundException {
                        if (!properties.enabled() && !isDemo()) {
                            throw notFound(request);
                        }
                        return true;
                    }
                })
                .addPathPatterns("/api/v1/me/shares", "/api/v1/me/shares/**");
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                            throws NoResourceFoundException {
                        if ((!properties.enabled() && !isDemo()) || !isManager()) {
                            throw notFound(request);
                        }
                        return true;
                    }
                })
                .addPathPatterns("/api/v1/people", "/api/v1/people/**", "/api/v1/me/manager", "/api/v1/me/manager/**");
    }

    private static NoResourceFoundException notFound(HttpServletRequest request) {
        String path = request.getRequestURI();
        return new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()), path, path);
    }

    /**
     * A demo account sees sharing while the switch is off, so the demo trainer and their people can
     * show it before it's on for everyone (FR-SHR-12, FR-SHR-13). Demos hold only made-up people,
     * and the demo guard stops them sharing with anyone real.
     */
    private static boolean isDemo() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken auth
                && Boolean.TRUE.equals(auth.getToken().getClaimAsBoolean(CurrentUser.DEMO_CLAIM));
    }

    private boolean isManager() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken auth)) {
            return false;
        }
        String subject = auth.getToken().getSubject();
        if (subject == null) {
            return false;
        }
        try {
            return access.isManager(UUID.fromString(subject));
        } catch (IllegalArgumentException notAUserId) {
            return false;
        }
    }
}
