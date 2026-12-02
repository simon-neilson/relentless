package app.relentless.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.auth.GoogleIdentity;
import app.relentless.auth.InvalidGoogleTokenException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class E2eGoogleIdTokensTest {

    private final E2eGoogleIdTokens tokens = new E2eGoogleIdTokens(new MockEnvironment());

    @Test
    void aTokenNamesItsAccountOnATestDomain() {
        GoogleIdentity identity = tokens.verify("e2e|Journey-1");

        assertThat(identity.subject()).isEqualTo("Journey-1");
        assertThat(identity.email()).isEqualTo("journey-1@e2e.example.test");
        assertThat(identity.emailVerified()).isTrue();
    }

    @Test
    void anythingElseIsRefused() {
        for (String token : new String[] {"", "e2e|", "e2e|a b", "fake-google|x|y|true", "eyJhbGciOi"}) {
            assertThatThrownBy(() -> tokens.verify(token)).isInstanceOf(InvalidGoogleTokenException.class);
        }
    }

    @Test
    void theStandInsRefuseToStartWithProd() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("e2e", "prod");

        assertThatThrownBy(() -> new E2eGoogleIdTokens(prod)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new E2eInviteController(null, prod)).isInstanceOf(IllegalStateException.class);
    }
}
