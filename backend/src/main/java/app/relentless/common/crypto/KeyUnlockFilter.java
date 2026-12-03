package app.relentless.common.crypto;

import app.relentless.common.web.CurrentUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Base64;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads {@code X-Relentless-Key: <copy id>.<secret>} (SPEC §8.5, FR-KEY-04) into {@link KeyUnlock}
 * for the length of the request. Runs after sign-in is checked, so it can tie the key to the
 * request's session. The header's value is never logged; a malformed one is refused with 400.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class KeyUnlockFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Relentless-Key";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        KeyUnlock.Presented presented = null;
        if (header != null && !header.isBlank()) {
            presented = parse(header.strip(), session());
            if (presented == null) {
                response.sendError(
                        HttpStatus.BAD_REQUEST.value(), "The " + HEADER + " header isn't <copy id>.<secret>");
                return;
            }
        }
        KeyUnlock.begin(presented);
        try {
            chain.doFilter(request, response);
        } finally {
            KeyUnlock.end();
        }
    }

    static KeyUnlock.Presented parse(String value, UUID sessionId) {
        int dot = value.indexOf('.');
        if (dot <= 0 || dot == value.length() - 1) {
            return null;
        }
        try {
            UUID copyId = UUID.fromString(value.substring(0, dot));
            byte[] secret = Base64.getUrlDecoder().decode(value.substring(dot + 1));
            if (secret.length < CopySecrets.MIN_SECRET_BYTES || secret.length > CopySecrets.MAX_SECRET_BYTES) {
                return null;
            }
            return new KeyUnlock.Presented(copyId, secret, sessionId);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static UUID session() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            String sid = jwt.getToken().getClaimAsString(CurrentUser.SESSION_CLAIM);
            if (sid != null) {
                try {
                    return UUID.fromString(sid);
                } catch (IllegalArgumentException e) {
                    return null;
                }
            }
        }
        return null;
    }
}
