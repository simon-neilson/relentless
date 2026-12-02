package app.relentless.e2e;

import java.util.Arrays;
import org.springframework.core.env.Environment;

/**
 * Keeps the end-to-end stand-ins out of production (TEST-STRATEGY §5.4). The {@code e2e} profile
 * signs anyone in with a made-up Google token and hands out invites, so the app refuses to start
 * when it's active alongside {@code prod}.
 */
final class E2eGuard {

    static final String PROFILE = "e2e";

    private E2eGuard() {}

    static void refuseProd(Environment environment) {
        if (Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            throw new IllegalStateException("The e2e profile can't run with the prod profile.");
        }
    }
}
