package app.relentless.context.targets;

import app.relentless.context.ContextService.SectionTextSaved;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Suggests a section's targets once its new text is saved (FR-CTX-06, D78), off the request, so
 * saving never waits on Claude. What it finds waits on To check for the person's tap.
 */
@Component
class TargetsAfterSave {

    private final TargetService targets;
    private final boolean enabled;
    private final ExecutorService background = Executors.newVirtualThreadPerTaskExecutor();

    TargetsAfterSave(
            TargetService targets, @Value("${relentless.context.suggest-targets-on-save:true}") boolean enabled) {
        this.targets = targets;
        this.enabled = enabled;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void saved(SectionTextSaved event) {
        if (!enabled) {
            return;
        }
        background.execute(() -> targets.proposeAfterSave(event.userId(), event.sectionId()));
    }
}
