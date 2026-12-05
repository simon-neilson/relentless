package app.relentless.settings;

/** Whether a setting is for everyone, or one of the engine's own parameters (FR-SET-06, FR-SET-09). */
public enum SettingLevel {
    /** Listed on its category's page and found by search. */
    EVERYDAY,
    /** Shown only with Show advanced tools on the phone, and under Every setting. */
    ADVANCED
}
