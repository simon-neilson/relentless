package app.relentless.coach.proposals;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.context.ContextApi;
import app.relentless.context.ContextService;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Coach-proposed context edits (FR-CTX-08). The coach suggests a section's whole new text and why;
 * nothing changes until the user accepts, and then the change goes through the context service as
 * a new version of the section. A newer proposal for a section replaces any still pending.
 */
@Service
public class ProposalService {

    static final String BODY_FIELD = "context_proposal.body_md";
    static final String REASON_FIELD = "context_proposal.reason";
    static final int MAX_BODY = 20_000;
    static final int MAX_REASON = 500;

    private final ContextProposalRepository proposals;
    private final ContextService context;
    private final RowLevelSecurity rowLevelSecurity;
    private final FieldCipher cipher;
    private final Clock clock;

    ProposalService(
            ContextProposalRepository proposals,
            ContextService context,
            RowLevelSecurity rowLevelSecurity,
            FieldCipher cipher,
            Clock clock) {
        this.proposals = proposals;
        this.context = context;
        this.rowLevelSecurity = rowLevelSecurity;
        this.cipher = cipher;
        this.clock = clock;
    }

    /**
     * Files a proposal from the coach.
     *
     * @return the proposal's id, or what's wrong with it in words Claude can act on
     */
    @Transactional
    public Result propose(UUID userId, String sectionType, String newBody, String reason, UUID sourceOutputId) {
        rowLevelSecurity.bindUser(userId);
        Optional<ContextApi.Section> found = context.list(userId).sections().stream()
                .filter(section -> section.type().equals(sectionType))
                .findFirst();
        if (found.isEmpty()) {
            return Result.problem("There's no section of type " + sectionType + ".");
        }
        ContextApi.Section section = found.get();
        if (newBody == null || newBody.isBlank() || newBody.length() > MAX_BODY) {
            return Result.problem("newBodyMd must be the whole new text, up to " + MAX_BODY + " characters.");
        }
        if (reason == null || reason.isBlank() || reason.length() > MAX_REASON) {
            return Result.problem("reason must say why, in up to " + MAX_REASON + " characters.");
        }
        if (newBody.strip().equals(section.bodyMd().strip())) {
            return Result.problem("That's the section's text as it is now.");
        }
        for (ContextProposal earlier : proposals.findByUserIdAndSectionIdAndStatus(
                userId, section.id(), ProposalsApi.ContextEditStatus.PENDING)) {
            earlier.decide(ProposalsApi.ContextEditStatus.SUPERSEDED, clock.instant());
        }
        ContextProposal proposal = proposals.saveAndFlush(new ContextProposal(
                userId,
                section.id(),
                section.version(),
                cipher.encrypt(userId, BODY_FIELD, newBody.strip()),
                cipher.encrypt(userId, REASON_FIELD, reason.strip()),
                sourceOutputId));
        return Result.filed(proposal.getId());
    }

    /** A proposal filed, or why not. */
    public record Result(UUID id, String problem) {
        static Result filed(UUID id) {
            return new Result(id, null);
        }

        static Result problem(String problem) {
            return new Result(null, problem);
        }
    }

    @Transactional
    public ProposalsApi.ContextEditsResponse list(UUID userId, ProposalsApi.ContextEditStatus status) {
        rowLevelSecurity.bindUser(userId);
        List<ContextProposal> found = status == null
                ? proposals.findByUserIdOrderByCreatedAtDesc(userId)
                : proposals.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status);
        Map<UUID, ContextApi.Section> sections = sections(userId);
        return new ProposalsApi.ContextEditsResponse(found.stream()
                .filter(p -> sections.containsKey(p.getSectionId()))
                .map(p -> toApi(p, sections.get(p.getSectionId())))
                .toList());
    }

    /**
     * Applies the proposal, or the user's own selection of its changes, as a new version of the
     * section.
     *
     * @throws ErrorResponseException 409 if the section has changed since the coach proposed this
     */
    @Transactional
    public ProposalsApi.ContextEdit accept(UUID userId, UUID id, ProposalsApi.AcceptEditRequest request) {
        rowLevelSecurity.bindUser(userId);
        ContextProposal proposal = pending(userId, id);
        String body = request != null && request.bodyMd() != null
                ? request.bodyMd()
                : cipher.decrypt(userId, BODY_FIELD, proposal.getBodyMd());
        ContextApi.Section current = context.get(userId, proposal.getSectionId());
        if (current.version() != proposal.getBaseVersion()) {
            throw problem(
                    HttpStatus.CONFLICT,
                    "This section has changed since the coach suggested this. Look at it again before accepting.");
        }
        // INTEGRATION(M3): ContextService.update records the version as changed by USER; FR-CTX-08's
        // versions should say COACH_APPROVED (ChangedBy exists) once the service takes a changedBy.
        ContextApi.Section updated = context.update(
                userId,
                proposal.getSectionId(),
                new ContextApi.UpdateSectionRequest(proposal.getBaseVersion(), null, body, null, null, null));
        proposal.decide(ProposalsApi.ContextEditStatus.ACCEPTED, clock.instant());
        return toApi(proposals.saveAndFlush(proposal), updated);
    }

    @Transactional
    public ProposalsApi.ContextEdit reject(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        ContextProposal proposal = pending(userId, id);
        proposal.decide(ProposalsApi.ContextEditStatus.REJECTED, clock.instant());
        return toApi(proposals.saveAndFlush(proposal), context.get(userId, proposal.getSectionId()));
    }

    /** Every proposal, for the data export. For a transaction already bound to the user. */
    List<ProposalsApi.ContextEdit> export(UUID userId) {
        Map<UUID, ContextApi.Section> sections = sections(userId);
        return proposals.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(p -> sections.containsKey(p.getSectionId()))
                .map(p -> toApi(p, sections.get(p.getSectionId())))
                .toList();
    }

    private ContextProposal pending(UUID userId, UUID id) {
        ContextProposal proposal = proposals
                .findByIdAndUserId(id, userId)
                .orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "No such proposal"));
        if (proposal.getStatus() != ProposalsApi.ContextEditStatus.PENDING) {
            throw problem(HttpStatus.CONFLICT, "This proposal has already been dealt with.");
        }
        return proposal;
    }

    private Map<UUID, ContextApi.Section> sections(UUID userId) {
        return context.list(userId).sections().stream()
                .collect(Collectors.toMap(ContextApi.Section::id, Function.identity()));
    }

    private ProposalsApi.ContextEdit toApi(ContextProposal proposal, ContextApi.Section section) {
        UUID userId = proposal.getUserId();
        return new ProposalsApi.ContextEdit(
                proposal.getId(),
                section.id(),
                section.type(),
                section.title(),
                proposal.getBaseVersion(),
                section.version(),
                section.bodyMd(),
                cipher.decrypt(userId, BODY_FIELD, proposal.getBodyMd()),
                cipher.decrypt(userId, REASON_FIELD, proposal.getReason()),
                proposal.getStatus(),
                proposal.getSourceOutputId(),
                proposal.getCreatedAt(),
                proposal.getDecidedAt());
    }

    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }
}
