package app.relentless.auth;

import app.relentless.common.demo.DemoUsers;
import app.relentless.common.web.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/** Issues short-lived access tokens (15 minutes by default, FR-ACC-02). */
@Component
class AccessTokens {

    private final JwtEncoder encoder;
    private final AuthProperties.JwtSettings settings;
    private final Clock clock;
    private final DemoUsers demoUsers;

    AccessTokens(JwtEncoder encoder, AuthProperties properties, Clock clock, DemoUsers demoUsers) {
        this.encoder = encoder;
        this.settings = properties.jwt();
        this.clock = clock;
        this.demoUsers = demoUsers;
    }

    String issue(UUID userId, UUID sessionId) {
        Instant now = clock.instant();
        JwtClaimsSet.Builder builder = JwtClaimsSet.builder()
                .issuer(settings.issuer())
                .audience(List.of(settings.audience()))
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(settings.accessTokenTtl()))
                .id(UUID.randomUUID().toString())
                .claim(CurrentUser.SESSION_CLAIM, sessionId.toString());
        if (demoUsers.isDemo(userId)) {
            // Marks a demo account's token, so the API can refuse what a demo can't do (FR-ACC-12).
            builder.claim(CurrentUser.DEMO_CLAIM, true);
        }
        JwtClaimsSet claims = builder.build();
        JwsHeader header = JwsHeader.with(JwtConfig.ALGORITHM).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    Duration ttl() {
        return settings.accessTokenTtl();
    }
}
