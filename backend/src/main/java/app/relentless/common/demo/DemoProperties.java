package app.relentless.common.demo;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Demo accounts ({@code relentless.demo}, SPEC FR-ACC-12).
 *
 * @param enabled whether the sign-in screen offers the demos, and demo sign-in works
 * @param aiDailyCapAud what every demo account together may spend on AI in a day, in A$
 * @param signInsPerHour demo sign-ins allowed from one address in an hour
 * @param maxProfiles the most demo profiles there can be, copies included
 */
@ConfigurationProperties("relentless.demo")
public record DemoProperties(boolean enabled, BigDecimal aiDailyCapAud, int signInsPerHour, int maxProfiles) {

    public DemoProperties {
        if (aiDailyCapAud == null) {
            aiDailyCapAud = new BigDecimal("3");
        }
        if (aiDailyCapAud.signum() < 0) {
            throw new IllegalArgumentException("relentless.demo.ai-daily-cap-aud can't be negative");
        }
        if (signInsPerHour <= 0) {
            signInsPerHour = 30;
        }
        if (maxProfiles <= 0) {
            maxProfiles = 20;
        }
    }
}
