package app.relentless.drafts;

import app.relentless.history.ChangeOrigin;

/** Where a draft came from (SPEC §3). */
public enum DraftOrigin {
    BACKFILL(ChangeOrigin.BACKFILL),
    IMPORT(ChangeOrigin.IMPORT),
    PHOTO(ChangeOrigin.PHOTO);

    private final ChangeOrigin changeOrigin;

    DraftOrigin(ChangeOrigin changeOrigin) {
        this.changeOrigin = changeOrigin;
    }

    /** The origin of the changeset its entries are saved in. */
    public ChangeOrigin changeOrigin() {
        return changeOrigin;
    }
}
