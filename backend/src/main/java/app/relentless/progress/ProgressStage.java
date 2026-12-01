package app.relentless.progress;

/** What a long request is doing now, named so the app can say it in plain words. */
public enum ProgressStage {
    /** Uploading: opening the file and reading each sheet, a sheet at a time. */
    READING_FILE,
    /** Uploading: looking through the sheets for the days to bring in. */
    FINDING_DAYS,
    /** Uploading: keeping the import's rows. */
    SAVING_IMPORT,
    /** Running: reading the sheet's rows into days. */
    READING_ROWS,
    /** Running: checking which days are already saved or waiting in a draft. */
    CHECKING_LOGGED,
    /** Running: turning each new day into entries, a day at a time. */
    BUILDING_DRAFT,
    /** Running: fitting the entries around what's already logged on those days. */
    FITTING_ENTRIES,
    /** Running: keeping the draft, a part at a time. */
    SAVING_DRAFT,
    /** Saving a draft: storing its entries, an entry at a time. */
    SAVING_ENTRIES,
    /** Saving a draft: marking its days saved. */
    FINISHING
}
