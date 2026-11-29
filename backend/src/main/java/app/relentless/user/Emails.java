package app.relentless.user;

import java.util.Locale;

public final class Emails {

    private Emails() {}

    /** Emails are matched case-insensitively, so they are stored trimmed and lower-case. */
    public static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
