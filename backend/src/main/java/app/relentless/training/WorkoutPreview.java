package app.relentless.training;

import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A session as it would start now (FR-TRN-15). It starts the session and rolls the transaction back,
 * so the preview has exactly what a real start would: the planned sets, last time's numbers and the
 * suggested weights.
 */
@Component
class WorkoutPreview {

    private final WorkoutService workouts;
    private final TransactionTemplate transactions;

    WorkoutPreview(WorkoutService workouts, PlatformTransactionManager transactionManager) {
        this.workouts = workouts;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    WorkoutApi.WorkoutView preview(UUID userId, UUID sessionTemplateId, Integer weekNo) {
        return Objects.requireNonNull(transactions.execute(status -> {
            status.setRollbackOnly();
            return workouts.start(
                    userId, new WorkoutApi.StartWorkoutRequest(null, sessionTemplateId, null, weekNo, null, null));
        }));
    }
}
