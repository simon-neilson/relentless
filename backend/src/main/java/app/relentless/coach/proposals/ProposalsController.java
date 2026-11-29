package app.relentless.coach.proposals;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/context/proposals")
@Tag(name = "Proposals", description = "Changes the coach suggests to your context, for you to approve (FR-CTX-08)")
class ProposalsController {

    private final ProposalService proposals;

    ProposalsController(ProposalService proposals) {
        this.proposals = proposals;
    }

    @GetMapping
    @Operation(
            operationId = "getProposals",
            summary = "Changes the coach has suggested",
            description =
                    "Newest first, each with the section's text now and the suggested text, to show line by line.")
    ProposalsApi.ContextEditsResponse list(
            CurrentUser user, @RequestParam(required = false) ProposalsApi.ContextEditStatus status) {
        return proposals.list(user.id(), status);
    }

    @PostMapping("/{id}/accept")
    @Operation(
            operationId = "acceptProposal",
            summary = "Accept a suggested change",
            description = "It becomes a new version of the section. Send bodyMd to keep only some of the changes. 409"
                    + " if the section has changed since.")
    ProposalsApi.ContextEdit accept(
            CurrentUser user,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ProposalsApi.AcceptEditRequest request) {
        return proposals.accept(user.id(), id, request);
    }

    @PostMapping("/{id}/reject")
    @Operation(operationId = "rejectProposal", summary = "Reject a suggested change")
    ProposalsApi.ContextEdit reject(CurrentUser user, @PathVariable UUID id) {
        return proposals.reject(user.id(), id);
    }
}
