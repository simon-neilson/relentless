package app.relentless.settings;

public enum SettingType {
    /** A whole number, optionally within min and max. */
    INTEGER,
    /** Any number, optionally within min and max. */
    DECIMAL,
    BOOLEAN,
    /** One of a fixed list of strings. */
    CHOICE
}
