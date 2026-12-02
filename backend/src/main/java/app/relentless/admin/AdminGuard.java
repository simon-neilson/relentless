package app.relentless.admin;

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
 * Every admin route answers as if it didn't exist to anyone without the admin role (FR-ADM-01).
 * Signing in is Spring Security's job, so an anonymous call is still 401; a signed-in caller without
 * the role gets the same 404 as an address that isn't there. The database checks the role again in
 * every admin_* function, so this isn't the only lock.
 */
@Configuration
class AdminGuard implements WebMvcConfigurer {

    static final String ADMIN_PATHS = "/api/v1/admin/**";

    private final AdminAccess access;

    AdminGuard(AdminAccess access) {
        this.access = access;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                            throws NoResourceFoundException {
                        if (!isAdmin()) {
                            String path = request.getRequestURI();
                            throw new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()), path, path);
                        }
                        return true;
                    }
                })
                .addPathPatterns(ADMIN_PATHS);
    }

    private boolean isAdmin() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken auth)) {
            return false;
        }
        String subject = auth.getToken().getSubject();
        if (subject == null) {
            return false;
        }
        try {
            return access.isAdmin(UUID.fromString(subject));
        } catch (IllegalArgumentException notAUserId) {
            return false;
        }
    }
}
