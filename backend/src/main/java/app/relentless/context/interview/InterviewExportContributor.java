package app.relentless.context.interview;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every interview with its questions, answers and draft, in the clear. */
@Component
@Order(47)
class InterviewExportContributor implements ExportContributor {

    private final InterviewService interviews;

    InterviewExportContributor(InterviewService interviews) {
        this.interviews = interviews;
    }

    @Override
    public String section() {
        return "interviews";
    }

    @Override
    public List<InterviewService.ExportedInterview> export(UUID userId) {
        return interviews.export(userId);
    }
}
