package app.relentless.assistant;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.InputShortcut;
import app.relentless.history.ChangeOrigin;
import app.relentless.library.EstimateCache;
import app.relentless.library.LibraryApi;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntryService;
import app.relentless.settings.SettingsService;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * With {@code ai.skipExactRepeats} on (off by default), an exact repeat of a phrase the person has
 * confirmed before is logged straight from the estimate cache, with no call to Claude (FR-FOOD-09).
 */
@Component
class RepeatShortcut implements InputShortcut {

    private final SettingsService settings;
    private final EstimateCache cache;
    private final EntryService entries;
    private final JsonMapper json;

    RepeatShortcut(SettingsService settings, EstimateCache cache, EntryService entries, JsonMapper json) {
        this.settings = settings;
        this.cache = cache;
        this.entries = entries;
        this.json = json;
    }

    @Override
    public Optional<Handled> handle(UUID userId, UUID conversationId, String task, String text, LocalDate day) {
        if (!"assistant".equals(task)
                || !settings.value(userId, "ai.skipExactRepeats").asBoolean(false)) {
            return Optional.empty();
        }
        Optional<LibraryApi.CacheMatch> match = cache.exact(userId, text);
        if (match.isEmpty()) {
            return Optional.empty();
        }
        List<EntryInput> inputs = match.get().items().stream()
                .map(i -> new EntryInput(
                        i.kind(),
                        day,
                        null,
                        i.description(),
                        i.provenance(),
                        i.confidence(),
                        i.assumptions(),
                        i.food(),
                        i.activity(),
                        i.measurement()))
                .toList();
        EntriesApi.ChangeResult result = entries.logBound(
                userId,
                inputs,
                new ChangeMeta(
                        ChangeOrigin.CHAT,
                        null,
                        "repeat:" + conversationId + ":" + UUID.randomUUID(),
                        conversationId,
                        null,
                        null));
        cache.hit(userId, match.get().id());
        String names =
                result.entries().stream().map(EntriesApi.Entry::description).collect(Collectors.joining(", "));
        return Optional.of(new Handled(List.of(
                AgentEvent.applied(new AgentEvent.Applied(
                        "entries_logged", "Logged " + names, result.changesetId(), json.valueToTree(result.entries()))),
                AgentEvent.text("Logged " + names + ", the same as last time."))));
    }
}
