package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OpaqueTokensTest {

    @Test
    void inviteCodesAreGroupedAndUnambiguous() {
        String code = OpaqueTokens.newInviteCode();

        assertThat(code).matches("[A-HJKMNP-TW-Z2-9]{5}(-[A-HJKMNP-TW-Z2-9]{5}){3}");
        assertThat(OpaqueTokens.newInviteCode()).isNotEqualTo(code);
    }

    @Test
    void inviteCodesMatchIgnoringCaseSpacesAndDashes() {
        assertThat(OpaqueTokens.normalizeInviteCode(" k7qxm-3rtwa pz9hc-4neyb "))
                .isEqualTo("K7QXM3RTWAPZ9HC4NEYB");
    }

    @Test
    void refreshTokensAreLongAndUrlSafe() {
        assertThat(OpaqueTokens.newRefreshToken()).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    void hashesAreSha256() {
        assertThat(OpaqueTokens.sha256("abc")).hasSize(32);
        assertThat(OpaqueTokens.sha256("abc")).isEqualTo(OpaqueTokens.sha256("abc"));
    }
}
