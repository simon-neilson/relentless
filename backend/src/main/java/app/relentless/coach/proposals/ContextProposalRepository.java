package app.relentless.coach.proposals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ContextProposalRepository extends JpaRepository<ContextProposal, UUID> {

    Optional<ContextProposal> findByIdAndUserId(UUID id, UUID userId);

    List<ContextProposal> findByUserIdOrderByCreatedAtDesc(UUID userId);

    List<ContextProposal> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, ProposalsApi.ContextEditStatus status);

    List<ContextProposal> findByUserIdAndSectionIdAndStatus(
            UUID userId, UUID sectionId, ProposalsApi.ContextEditStatus status);
}
