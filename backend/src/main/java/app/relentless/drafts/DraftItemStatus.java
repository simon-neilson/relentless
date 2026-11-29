package app.relentless.drafts;

/** Where one proposed entry stands. */
public enum DraftItemStatus {
    /** Will be saved when its day is committed. */
    INCLUDED,
    /** Left out by the user. */
    EXCLUDED,
    /** Saved as an entry. */
    COMMITTED
}
