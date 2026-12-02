package app.relentless.consent;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * Who runs this Relentless server, for the privacy notice ({@code relentless.operator}, SPEC §9.1).
 *
 * <p>Set at deploy time, never in the repo, which is public. Unset values leave the notice pointing
 * people to whoever invited them.
 *
 * @param name the person or organisation that runs the server and holds the data
 * @param privacyEmail where to send privacy questions, requests and complaints
 */
@ConfigurationProperties("relentless.operator")
public record OperatorProperties(String name, String privacyEmail) {

    public OperatorProperties {
        name = StringUtils.hasText(name) ? name.strip() : null;
        privacyEmail = StringUtils.hasText(privacyEmail) ? privacyEmail.strip() : null;
    }
}
