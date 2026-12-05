package app.relentless.context.targets;

import app.relentless.context.ContextService.SectionText;
import app.relentless.context.ai.ContextModel;
import app.relentless.context.ai.Prompts;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Asks Claude which measurable targets a section implies (FR-CTX-06), on the {@code
 * context_extract} task (SPEC §6.2). The section's text goes in marked as data (FR-CTX-09).
 */
@Component
class TargetProposer {

    private final ContextModel model;

    TargetProposer(ContextModel model) {
        this.model = model;
    }

    /**
     * Call it outside any transaction.
     *
     * @param existing the targets the section already has, in words with their status, so they
     *     aren't proposed again; a confirmed one starts with its tag, such as "[T1] ", so a change to
     *     it can say which it changes (D78)
     */
    List<TargetProposal.Tagged> propose(UUID userId, SectionText section, List<String> existing, LocalDate today) {
        StringBuilder input = new StringBuilder("Today is ").append(today).append(".\n\n");
        input.append("The section, of type ")
                .append(section.type())
                .append(", titled \"")
                .append(Prompts.escape(section.title()))
                .append("\":\n\n")
                .append(Prompts.data("section_text", section.bodyMd()))
                .append("\n\n");
        if (existing.isEmpty()) {
            input.append("The section has no targets yet.");
        } else {
            input.append("The targets the section already has:\n\n")
                    .append(Prompts.data("existing_targets", String.join("\n", existing)));
        }
        input.append("\n\nReturn the new targets this section implies.");

        JsonNode answer = model.generate(new ContextModel.Request(
                userId,
                ContextModel.CONTEXT_EXTRACT,
                Prompts.instructions("targets"),
                "",
                input.toString(),
                TargetProposal.CHANGES_SCHEMA));
        return TargetProposal.taggedFrom(answer.get("targets"));
    }
}
