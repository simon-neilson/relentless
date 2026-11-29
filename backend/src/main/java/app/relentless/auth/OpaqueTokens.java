package app.relentless.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;

/**
 * Random secrets handed to clients (refresh tokens, invite codes), and their SHA-256 hashes, which
 * are all the database stores. They carry enough randomness that a fast hash is safe here, unlike
 * passwords.
 */
final class OpaqueTokens {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int REFRESH_TOKEN_BYTES = 32;
    /** Upper-case letters and digits without look-alikes (0/O, 1/I/L, U/V). */
    private static final String INVITE_ALPHABET = "ABCDEFGHJKMNPQRSTWXYZ23456789";

    private static final int INVITE_GROUPS = 4;
    private static final int INVITE_GROUP_LENGTH = 5;

    private OpaqueTokens() {}

    /** 256 random bits, base64url-encoded. */
    static String newRefreshToken() {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Twenty characters in groups of five, such as {@code K7QXM-3RTWA-PZ9HC-4NEYB}: about 97 bits. */
    static String newInviteCode() {
        StringBuilder code = new StringBuilder();
        for (int group = 0; group < INVITE_GROUPS; group++) {
            if (group > 0) {
                code.append('-');
            }
            for (int i = 0; i < INVITE_GROUP_LENGTH; i++) {
                code.append(INVITE_ALPHABET.charAt(RANDOM.nextInt(INVITE_ALPHABET.length())));
            }
        }
        return code.toString();
    }

    /** Invite codes are compared ignoring case, spaces and dashes. */
    static String normalizeInviteCode(String code) {
        return code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
