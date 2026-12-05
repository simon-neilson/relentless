package app.relentless.keys;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Your key's switches ({@code relentless.privacy.user-keys}, SPEC FR-KEY-14).
 *
 * @param privateOffered whether everyone can choose Private custody. Admins can before it's on, to
 *     try it on real phones. Off until unlocking has been tried there.
 */
@ConfigurationProperties("relentless.privacy.user-keys")
public record KeysProperties(boolean privateOffered) {}
