package app.relentless.settings;

/**
 * Where a setting is listed: one of Profile's categories (FR-SET-10). The clients hold each
 * category's name, icon and order; a category with nothing in it on a client isn't shown.
 */
public enum SettingCategory {
    DETAILS,
    COACH,
    NOTIFICATIONS,
    TRAINING,
    DEVICES,
    PRIVACY,
    MONEY,
    HELP
}
