package app.relentless.sync;

import java.util.List;

/**
 * What Relentless writes to a phone's health hub itself (FR-DEV-13): finished sessions, so other apps
 * see them. It is already here, so a sync never reads it back as a new session or a second burn: its
 * origin is the app's own package on Android, and its bundle ID on the iPhone, both the same.
 */
public final class OwnRecords {

    /** The app's package (Android) and bundle ID (iPhone). */
    public static final String ORIGIN = "app.relentless";

    private OwnRecords() {}

    /** Whether a record from [origin] is one Relentless wrote. */
    public static boolean isOwn(String origin) {
        return origin != null && ORIGIN.equalsIgnoreCase(origin.strip());
    }

    /** Whether every app behind a total is Relentless itself, so the total is its own. */
    public static boolean allOwn(List<String> origins) {
        return origins != null && !origins.isEmpty() && origins.stream().allMatch(OwnRecords::isOwn);
    }
}
