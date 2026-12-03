package app.relentless.keys;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Your key's switches ({@code relentless.privacy.user-keys}, SPEC FR-KEY-14).
 *
 * @param privateOffered whether Private custody can be chosen. Off until unlocking works on the
 *     phone and the web and has been tried on real phones.
 */
@ConfigurationProperties("relentless.privacy.user-keys")
public record KeysProperties(boolean privateOffered) {}
