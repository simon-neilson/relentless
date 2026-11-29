package app.relentless.context.upload;

import java.util.List;

/**
 * What Claude made of an upload, stored encrypted on {@link ContextUpload} (FR-INT-07).
 *
 * @param proposals one per section the upload had something for
 * @param unmapped what fitted no section, in a sentence or two; empty if nothing
 */
public record UploadState(List<Proposal> proposals, String unmapped) {

    /** Where one proposal stands. */
    public enum Decision {
        PENDING,
        /** Its text went into the section. */
        APPLIED,
        DISMISSED
    }

    /**
     * Text for one section.
     *
     * @param items the checklist items it covers
     * @param summary what was taken for the section, in a sentence
     */
    public record Proposal(String sectionId, String bodyMd, List<Item> items, String summary, Decision decision) {

        Proposal decided(Decision decision) {
            return new Proposal(sectionId, bodyMd, items, summary, decision);
        }
    }

    /** @param status COVERED or PARTIAL */
    public record Item(String key, String status, String note) {}
}
