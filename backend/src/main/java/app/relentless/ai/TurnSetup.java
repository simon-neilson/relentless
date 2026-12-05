package app.relentless.ai;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.logging.DayService;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.user.AppUserRepository;
import com.anthropic.models.messages.TextBlockParam;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * What a turn of the agent loop needs to know before it calls Claude: the task's settings, the
 * person's timezone, day and its status, the system prompt and the day's log. Each read is its own
 * short transaction bound to the user.
 */
@Component
class TurnSetup {

    private final ConsentService consents;
    private final AiSettingsService settings;
    private final AppUserRepository users;
    private final EntryService entries;
    private final DayService days;
    private final PromptAssembler prompts;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;

    TurnSetup(
            ConsentService consents,
            AiSettingsService settings,
            AppUserRepository users,
            EntryService entries,
            DayService days,
            PromptAssembler prompts,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions) {
        this.consents = consents;
        this.settings = settings;
        this.users = users;
        this.entries = entries;
        this.days = days;
        this.prompts = prompts;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
    }

    /** What a turn needs to know: the task's settings, the person's timezone and current day. */
    record Turn(TaskSettings settings, ZoneId zone, LocalDate day, String dayStatus) {

        /** Where the turn's tool calls run, from the screen the person is on. */
        ToolExecutor.ToolCallContext tools(JsonNode screen) {
            return new ToolExecutor.ToolCallContext(day, zone, screen);
        }
    }

    /**
     * What a turn needs, once AI processing is agreed to (FR-DATA-04) and the task is on. Throws a
     * problem otherwise.
     */
    Turn of(UUID userId, String task) {
        return bound(userId, () -> {
            if (!consents.isCurrent(userId, ConsentKind.AI_PROCESSING)) {
                throw Problems.of(HttpStatus.FORBIDDEN, "AI features are off because AI processing isn't agreed to.");
            }
            TaskSettings s;
            try {
                s = settings.settings(userId, task);
            } catch (IllegalArgumentException e) {
                throw Problems.notFound("No such task");
            }
            if (!s.enabled()) {
                throw Problems.conflict("That AI task is turned off in your settings.");
            }
            ZoneId zone = ZoneId.of(users.findById(userId).orElseThrow().getTimezone());
            LocalDate day = entries.currentDay(userId);
            String status = days.statuses(userId, day, day).get(day).name();
            return new Turn(s, zone, day, status);
        });
    }

    /** The task's system prompt for the day, read bound to the user. */
    List<TextBlockParam> system(UUID userId, TaskSettings settings, LocalDate day) {
        return bound(userId, () -> prompts.system(userId, settings, day));
    }

    /** The log day's food and activity as they stand, those removed too (FR-FOOD-10). */
    List<EntriesApi.Entry> dayLog(UUID userId, LocalDate day) {
        return bound(
                userId,
                () -> entries.entriesBound(userId, day, day, EnumSet.of(EntryKind.FOOD, EntryKind.ACTIVITY), true));
    }

    /** Runs work in its own transaction bound to the user. */
    <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }
}
