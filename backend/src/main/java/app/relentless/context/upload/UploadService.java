package app.relentless.context.upload;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.ChangedBy;
import app.relentless.context.ContextService;
import app.relentless.context.ContextService.SectionRef;
import app.relentless.context.CoverageApi;
import app.relentless.context.CoverageService;
import app.relentless.context.CoverageStatus;
import app.relentless.context.SectionStatus;
import app.relentless.context.upload.UploadState.Decision;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uploads into context (FR-INT-07): a document or pasted text is mapped onto the person's sections
 * as proposals. They review each one, edit it, add it to the section or replace the section's
 * text with it, or dismiss it. Then the interview can ask about what's still missing.
 *
 * <p>The upload is read in memory and never stored. Only the proposals are kept, always encrypted.
 * The upload is data, never instructions (FR-CTX-09).
 */
@Service
public class UploadService {

    private static final String FIELD = "context_upload.proposals";
    private static final int MAX_FILE = 10 * 1024 * 1024;

    private final ContextUploadRepository uploads;
    private final UploadExtractor extractor;
    private final ContextService context;
    private final CoverageService coverage;
    private final RowLevelSecurity rowLevelSecurity;
    private final FieldCipher cipher;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    UploadService(
            ContextUploadRepository uploads,
            UploadExtractor extractor,
            ContextService context,
            CoverageService coverage,
            RowLevelSecurity rowLevelSecurity,
            FieldCipher cipher,
            TransactionTemplate transactions,
            JsonMapper json) {
        this.uploads = uploads;
        this.extractor = extractor;
        this.context = context;
        this.coverage = coverage;
        this.rowLevelSecurity = rowLevelSecurity;
        this.cipher = cipher;
        this.transactions = transactions;
        this.json = json;
    }

    /** Reads the upload, asks Claude to sort it, and keeps the proposals for review. */
    public UploadApi.UploadView upload(UUID userId, UploadApi.UploadRequest request) {
        String text = null;
        byte[] pdf = null;
        boolean hasText = request.text() != null && !request.text().isBlank();
        boolean hasFile =
                request.contentBase64() != null && !request.contentBase64().isBlank();
        if (hasText == hasFile) {
            throw Problems.badRequest("Send either text or a file.");
        }
        if (hasText) {
            text = request.text();
        } else {
            byte[] bytes;
            try {
                bytes = Base64.getMimeDecoder().decode(request.contentBase64());
            } catch (IllegalArgumentException e) {
                throw Problems.badRequest("The file didn't arrive whole. Try again.");
            }
            if (bytes.length > MAX_FILE) {
                throw Problems.badRequest("That file is too big. Up to 10 MB.");
            }
            String type = request.mediaType() == null
                    ? ""
                    : request.mediaType().toLowerCase(Locale.ROOT).strip();
            switch (type) {
                case DocumentText.PDF -> pdf = bytes;
                case DocumentText.DOCX -> text = DocumentText.docx(bytes);
                case "text/plain", "text/markdown", "text/x-markdown" -> text = DocumentText.utf8(bytes);
                default -> throw Problems.badRequest("Upload a PDF, Word document, Markdown or text file.");
            }
        }
        if (text != null && text.isBlank()) {
            throw Problems.badRequest("There's no text in that.");
        }
        if (text != null && text.length() > UploadApi.MAX_TEXT) {
            throw Problems.badRequest("That's too long to read in one go. Try a part of it.");
        }

        List<UploadExtractor.Target> sections = transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            context.requireHealthDataConsent(userId);
            List<UploadExtractor.Target> targets = new ArrayList<>();
            for (SectionRef section : context.refsBound(userId)) {
                if (section.status() == SectionStatus.ARCHIVED) {
                    continue;
                }
                targets.add(new UploadExtractor.Target(
                        section, context.coversOf(section.type()), coverage.sectionBound(userId, section.id())));
            }
            return targets;
        });
        UploadState state = extractor.extract(userId, sections, text, pdf);
        String name = request.fileName() == null ? "" : request.fileName().strip();
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            ContextUpload upload = new ContextUpload(
                    UUID.randomUUID(),
                    userId,
                    name.isEmpty() ? "" : cipher.encrypt(userId, FIELD, name),
                    cipher.encrypt(userId, FIELD, json.writeValueAsString(state)));
            if (state.proposals().isEmpty()) {
                upload.setStatus(ContextUpload.Status.DONE);
            }
            return view(uploads.saveAndFlush(upload));
        });
    }

    /** Uploads still waiting for review, newest first. */
    @Transactional
    public UploadApi.UploadsResponse open(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new UploadApi.UploadsResponse(
                uploads.findByUserIdAndStatusOrderByCreatedAtDesc(userId, ContextUpload.Status.REVIEW).stream()
                        .map(this::view)
                        .toList());
    }

    @Transactional
    public UploadApi.UploadView get(UUID userId, UUID uploadId) {
        rowLevelSecurity.bindUser(userId);
        return view(load(userId, uploadId));
    }

    /** Puts one proposal's text, as edited, into its section, and marks the items it covers. */
    @Transactional
    public UploadApi.UploadView apply(UUID userId, UUID uploadId, int position, UploadApi.ApplyRequest request) {
        rowLevelSecurity.bindUser(userId);
        ContextUpload upload = load(userId, uploadId);
        UploadState state = read(upload);
        UploadState.Proposal proposal = pending(upload, state, position);
        UUID sectionId = UUID.fromString(proposal.sectionId());
        String current = context.textBound(userId, sectionId).bodyMd();
        String body = request.mode() == UploadApi.Mode.APPEND && !current.isBlank()
                ? current.stripTrailing() + "\n\n" + request.bodyMd().strip()
                : request.bodyMd().strip();
        context.replaceBodyBound(userId, sectionId, body, request.activate(), ChangedBy.USER);
        CoverageApi.SectionCoverage now = coverage.sectionBound(userId, sectionId);
        for (UploadState.Item item : proposal.items()) {
            CoverageStatus wanted = CoverageStatus.valueOf(item.status());
            CoverageStatus was = now.items().stream()
                    .filter(i -> i.key().equals(item.key()))
                    .map(CoverageApi.CoverageItem::status)
                    .findFirst()
                    .orElse(CoverageStatus.NOT_COVERED);
            // Never mark down what's already covered, or overrule "not relevant".
            if (was == CoverageStatus.COVERED || was == CoverageStatus.NOT_RELEVANT) {
                continue;
            }
            if (was == CoverageStatus.PARTIAL && wanted == CoverageStatus.PARTIAL) {
                continue;
            }
            coverage.setItemBound(userId, sectionId, item.key(), wanted, item.note());
        }
        return decide(upload, state, position, Decision.APPLIED);
    }

    @Transactional
    public UploadApi.UploadView dismiss(UUID userId, UUID uploadId, int position) {
        rowLevelSecurity.bindUser(userId);
        ContextUpload upload = load(userId, uploadId);
        UploadState state = read(upload);
        pending(upload, state, position);
        return decide(upload, state, position, Decision.DISMISSED);
    }

    /** Throws an upload's proposals away. */
    @Transactional
    public void discard(UUID userId, UUID uploadId) {
        rowLevelSecurity.bindUser(userId);
        uploads.delete(load(userId, uploadId));
    }

    /** The proposals of every upload, in the clear, for the data export. */
    @Transactional
    public List<UploadApi.UploadView> export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return uploads.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(this::view)
                .toList();
    }

    private UploadApi.UploadView decide(ContextUpload upload, UploadState state, int position, Decision decision) {
        List<UploadState.Proposal> proposals = new ArrayList<>(state.proposals());
        proposals.set(position, proposals.get(position).decided(decision));
        UploadState next = new UploadState(proposals, state.unmapped());
        upload.setProposals(cipher.encrypt(upload.getUserId(), FIELD, json.writeValueAsString(next)));
        if (proposals.stream().noneMatch(p -> p.decision() == Decision.PENDING)) {
            upload.setStatus(ContextUpload.Status.DONE);
        }
        return view(uploads.saveAndFlush(upload));
    }

    private static UploadState.Proposal pending(ContextUpload upload, UploadState state, int position) {
        if (position < 0 || position >= state.proposals().size()) {
            throw Problems.notFound("No such proposal");
        }
        UploadState.Proposal proposal = state.proposals().get(position);
        if (upload.getStatus() != ContextUpload.Status.REVIEW || proposal.decision() != Decision.PENDING) {
            throw Problems.conflict("That proposal has been dealt with.");
        }
        return proposal;
    }

    private UploadApi.UploadView view(ContextUpload upload) {
        UUID userId = upload.getUserId();
        UploadState state = read(upload);
        List<UploadApi.ProposalView> proposals = new ArrayList<>();
        List<SectionRef> sections = context.refsBound(userId);
        for (int i = 0; i < state.proposals().size(); i++) {
            UploadState.Proposal p = state.proposals().get(i);
            UUID sectionId = UUID.fromString(p.sectionId());
            SectionRef section = sections.stream()
                    .filter(s -> s.id().equals(sectionId))
                    .findFirst()
                    .orElse(null);
            if (section == null) {
                // The section has been deleted since.
                continue;
            }
            CoverageApi.SectionCoverage sectionCoverage = coverage.sectionBound(userId, sectionId);
            List<UploadApi.ProposedItem> items = p.items().stream()
                    .map(item -> new UploadApi.ProposedItem(
                            item.key(),
                            sectionCoverage.items().stream()
                                    .filter(c -> c.key().equals(item.key()))
                                    .map(CoverageApi.CoverageItem::label)
                                    .findFirst()
                                    .orElse(item.key()),
                            CoverageStatus.valueOf(item.status())))
                    .toList();
            proposals.add(new UploadApi.ProposalView(
                    i,
                    sectionId,
                    section.type(),
                    section.title(),
                    !context.textBound(userId, sectionId).bodyMd().isBlank(),
                    p.bodyMd(),
                    p.summary(),
                    items,
                    p.decision()));
        }
        return new UploadApi.UploadView(
                upload.getId(),
                upload.getStatus(),
                upload.getSourceName().isEmpty() ? "" : cipher.decrypt(userId, FIELD, upload.getSourceName()),
                state.unmapped(),
                proposals,
                upload.getCreatedAt());
    }

    private UploadState read(ContextUpload upload) {
        return json.readValue(cipher.decrypt(upload.getUserId(), FIELD, upload.getProposals()), UploadState.class);
    }

    private ContextUpload load(UUID userId, UUID uploadId) {
        return uploads.findByIdAndUserId(uploadId, userId).orElseThrow(() -> Problems.notFound("No such upload"));
    }
}
