package app.relentless.context.upload;

import app.relentless.context.CoverageStatus;
import app.relentless.context.upload.UploadState.Decision;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/context/uploads}. */
public final class UploadApi {

    /** About 10 MB of file, once decoded. */
    static final int MAX_BASE64 = 14_000_000;

    static final int MAX_TEXT = 100_000;

    private UploadApi() {}

    /**
     * A document or pasted text to sort into your sections. Send either {@code text}, or a file as
     * {@code contentBase64} with its {@code mediaType}.
     *
     * @param mediaType application/pdf, the Word .docx type, text/markdown or text/plain
     * @param fileName shown back to you while you review; not sent to the coach
     */
    public record UploadRequest(
            @Size(max = MAX_TEXT) String text,
            @Size(max = MAX_BASE64) String contentBase64,
            @Size(max = 120) String mediaType,
            @Size(max = 200) String fileName) {}

    /** How an accepted proposal's text goes into its section. */
    public enum Mode {
        /** After what the section says already. */
        APPEND,
        /** Instead of it. */
        REPLACE
    }

    /**
     * Accepts one proposal, as you've edited it.
     *
     * @param activate make the section active, so the coach uses it
     */
    public record ApplyRequest(
            @NotNull @Size(max = app.relentless.context.ContextApi.MAX_BODY)
            String bodyMd,

            @NotNull Mode mode,
            boolean activate) {}

    /** A checklist item the proposal covers, as it would stand once applied. */
    public record ProposedItem(String key, String label, CoverageStatus status) {}

    /**
     * What the coach took from the upload for one section.
     *
     * @param position use it to apply or dismiss this proposal
     * @param sectionHasText the section says something already, so you can add to it or replace it
     */
    public record ProposalView(
            int position,
            UUID sectionId,
            String sectionType,
            String sectionTitle,
            boolean sectionHasText,
            String bodyMd,
            String summary,
            List<ProposedItem> items,
            Decision decision) {}

    /**
     * An upload and its proposals, for review.
     *
     * @param unmapped what fitted no section; empty if nothing
     */
    public record UploadView(
            UUID id,
            ContextUpload.Status status,
            String fileName,
            String unmapped,
            List<ProposalView> proposals,
            Instant createdAt) {}

    /** @param uploads uploads still waiting for review, newest first */
    public record UploadsResponse(List<UploadView> uploads) {}
}
