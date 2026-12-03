package app.relentless.imports;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.AgentLoop;
import app.relentless.common.crypto.KeyUnlock;
import app.relentless.common.web.Problems;
import app.relentless.imports.ImportsApi.ImportView;
import app.relentless.progress.ProgressReporter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;

/**
 * Runs the parts of an import that call Claude, outside any transaction (FR-BACK-06, §6.6). Each
 * runs as a one-off {@code import_map} conversation through the agent loop:
 *
 * <ul>
 *   <li>proposing a mapping, while the person waits;
 *   <li>itemising the notes, in the background, about ten days per call. The import goes QUEUED,
 *       RUNNING, then READY or FAILED, with its progress counted.
 * </ul>
 */
@Component
class ImportRunner implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ImportRunner.class);

    private final ImportService imports;
    private final AgentLoop loop;
    private final ExecutorService background = Executors.newVirtualThreadPerTaskExecutor();

    ImportRunner(ImportService imports, AgentLoop loop) {
        this.imports = imports;
        this.loop = loop;
    }

    /** Asks Claude to propose a mapping, and returns the import with it. */
    ImportView proposeMapping(UUID userId, UUID id) {
        String message = imports.proposalMessage(userId, id);
        UUID conversation = loop.start(userId, ImportService.TASK, true);
        loop.checkCanRun(userId, conversation);
        imports.attachConversation(userId, id, conversation);
        List<AgentEvent> events = new ArrayList<>();
        loop.message(userId, conversation, message, null, events::add);
        boolean proposed = events.stream()
                .anyMatch(e -> e.type() == AgentEvent.Type.APPLIED
                        && "import_mapping_proposed".equals(e.applied().kind()));
        log.info("Import {}: mapping {} in conversation {}", id, proposed ? "proposed" : "not proposed", conversation);
        if (!proposed) {
            throw Problems.of(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    error(events).orElse("Claude couldn't propose a mapping for this file.")
                            + " Map the columns yourself instead.");
        }
        return imports.get(userId, id);
    }

    /** Runs the import in its mode: daily totals straight away, itemising in the background. */
    ImportView run(UUID userId, UUID id, ProgressReporter progress) {
        ImportView job = imports.get(userId, id);
        if (job.mode() == null) {
            throw Problems.conflict("Choose how the days come in first.");
        }
        if (job.mode() == ImportMode.DAILY_TOTALS) {
            return imports.runDailyTotals(userId, id, progress);
        }
        if (imports.daysToItemise(userId, id) == 0) {
            return imports.queueItemised(userId, id, null);
        }
        UUID conversation = loop.start(userId, ImportService.TASK, true);
        loop.checkCanRun(userId, conversation);
        ImportView queued = imports.queueItemised(userId, id, conversation);
        if (queued.status() == ImportStatus.QUEUED) {
            background.submit(KeyUnlock.carry(() -> itemise(userId, id, conversation)));
        }
        return queued;
    }

    private void itemise(UUID userId, UUID id, UUID conversation) {
        try {
            List<String> batches = imports.startItemising(userId, id);
            int done = 0;
            for (int i = 0; i < batches.size(); i++) {
                List<AgentEvent> events = new ArrayList<>();
                loop.message(userId, conversation, batches.get(i), null, events::add);
                Optional<String> error = error(events);
                if (error.isPresent()) {
                    log.warn("Import {} stopped at batch {} of {}", id, i + 1, batches.size());
                    imports.fail(
                            userId,
                            id,
                            "Itemising stopped at batch " + (i + 1) + " of " + batches.size() + ": " + error.get()
                                    + " Nothing was added; run it again.");
                    return;
                }
                done += ImportService.BATCH_DAYS;
                imports.progress(userId, id, done);
            }
            imports.finishItemised(userId, id);
        } catch (ErrorResponseException e) {
            log.warn("Import {} failed: {}", id, e.getStatusCode());
            imports.fail(userId, id, e.getBody().getDetail());
        } catch (RuntimeException e) {
            log.warn("Import {} failed: {}", id, e.getClass().getSimpleName());
            imports.fail(userId, id, "Itemising failed. Nothing was added; try again in a moment.");
        }
    }

    private static Optional<String> error(List<AgentEvent> events) {
        return events.stream()
                .filter(e -> e.type() == AgentEvent.Type.ERROR)
                .map(AgentEvent::text)
                .findFirst();
    }

    @Override
    public void destroy() {
        background.shutdown();
    }
}
