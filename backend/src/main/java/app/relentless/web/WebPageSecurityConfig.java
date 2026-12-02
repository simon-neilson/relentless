package app.relentless.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * The browser controls on the web app's own files (SPEC §9.3, ADR 0007). The page is public, like
 * any sign-in page: it holds code, not data, and every call it makes needs a token. This chain only
 * takes reads of paths outside the API; everything else stays with the API's chain.
 *
 * <p>The content security policy allows scripts only from this origin and Google's sign-in
 * library, and connections only to this origin and Google's sign-in service, so injected markup
 * can neither run code nor send data anywhere else.
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "relentless.web", name = "dir")
class WebPageSecurityConfig {

    static final String CONTENT_SECURITY_POLICY = String.join(
            "; ",
            "default-src 'self'",
            "script-src 'self' https://accounts.google.com/gsi/client",
            // React sets style attributes for chart geometry; Google's button brings a stylesheet.
            "style-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/style",
            "frame-src https://accounts.google.com/gsi/",
            "connect-src 'self' https://accounts.google.com/gsi/",
            "img-src 'self' data: blob:",
            "font-src 'self'",
            "frame-ancestors 'none'",
            "base-uri 'none'",
            "form-action 'self'",
            "object-src 'none'");

    static final String PERMISSIONS_POLICY = "camera=(), microphone=(), geolocation=(), payment=(), usb=()";

    private static final long HSTS_MAX_AGE_SECONDS = 31_536_000;

    @Bean
    @Order(1)
    SecurityFilterChain webPageSecurity(HttpSecurity http) throws Exception {
        // Only reads come here, which CSRF protection leaves alone, so it stays at its default.
        return http.securityMatcher(WebPageSecurityConfig::isPageRead)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .headers(headers -> headers
                        // WebAppConfig sets caching per file: hashed assets for a year, the page never stale.
                        .cacheControl(HeadersConfigurer.CacheControlConfig::disable)
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        // Google's sign-in checks the page's origin, so send the origin but never the path.
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN))
                        .permissionsPolicyHeader(permissions -> permissions.policy(PERMISSIONS_POLICY))
                        .httpStrictTransportSecurity(
                                hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(HSTS_MAX_AGE_SECONDS)))
                .build();
    }

    /** A GET or HEAD of anything that isn't the API's: the page, its files and its own addresses. */
    static boolean isPageRead(HttpServletRequest request) {
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return false;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String relative = path.startsWith("/") ? path.substring(1) : path;
        return !WebAppConfig.PageFallbackResolver.isServerPath(relative);
    }
}
