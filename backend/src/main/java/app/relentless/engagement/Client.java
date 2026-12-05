package app.relentless.engagement;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** Which client made a request, from its {@code X-Relentless-Client} header (SPEC §8.5). */
public enum Client {
    ANDROID,
    IOS,
    WEB,
    /** No header, or one we don't know: an older phone build, a script or a test. */
    OTHER;

    public static final String HEADER = "X-Relentless-Client";

    public static Client of(@Nullable String header) {
        if (header == null) {
            return OTHER;
        }
        int slash = header.indexOf('/');
        String platform =
                (slash < 0 ? header : header.substring(0, slash)).trim().toLowerCase(Locale.ROOT);
        return switch (platform) {
            case "android" -> ANDROID;
            case "ios" -> IOS;
            case "web" -> WEB;
            default -> OTHER;
        };
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
