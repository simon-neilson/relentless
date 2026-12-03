package app.relentless.logging;

/** Where an entry came from (SPEC §3). */
public enum EntrySource {
    CHAT,
    PHOTO,
    /** A form, or a tap on a library chip. */
    FORM,
    IMPORT,
    BACKFILL,
    /** A backfilled estimate worked out from a weight change across a gap (FR-BACK-08). */
    ESTIMATE,
    /** Android's Health Connect hub (SPEC §4.14). */
    HEALTH_CONNECT,
    /** The iPhone's Apple Health hub (SPEC §4.20, FR-DEV-11): a device hub like Health Connect. */
    APPLE_HEALTH,
    /** A finished gym session (M7). */
    WORKOUT,
    /**
     * A connected source's session (SPEC §4.21): its minutes, never a burn or steps it didn't record,
     * so the device rules for those never meet it.
     */
    SOURCE;

    /**
     * Whether a phone's health hub brought the entry in (Health Connect or Apple Health), so the
     * device rules apply to it: the larger figure wins, and a logged estimate steps aside (FR-DEV-06).
     */
    public boolean isDevice() {
        return this == HEALTH_CONNECT || this == APPLE_HEALTH;
    }

    /**
     * Whether the user said what this was themselves: in chat, a photo, a form or chip, or a recall
     * backfill. Imports, weight-change estimates, devices, workouts and connected sources are made by
     * the system, so they never stand for something the user logged (FR-FOOD-05 suggestions).
     */
    public boolean isLoggedByUser() {
        return this == CHAT || this == PHOTO || this == FORM || this == BACKFILL;
    }
}
