package app.relentless.changes;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/** What changed since an app last looked (SPEC §8.10, FR-SYNC-03). */
public final class ChangesApi {

    private ChangesApi() {}

    /**
     * @param changes what changed, oldest first: each record once, as it is now
     * @param cursor where to ask from next time
     * @param more there's more: ask again from the cursor straight away
     * @param reset the app's copy can't be brought up to date this way: it last looked longer ago
     *     than changes are kept, or before the server's data was restored. Reload what's shown, then
     *     ask from the cursor.
     */
    @Schema(name = "SyncChanges")
    public record SyncChanges(List<RecordChange> changes, long cursor, boolean more, boolean reset) {}

    /**
     * @param kind what the record is: session, sessionExercise, set, block, sessionTemplate, food,
     *     activity, measurement, goal, milestone, goalPlan, goalPause, foodItem, meal, activityItem,
     *     setting. More may be added: an app passes over a kind it doesn't know.
     * @param id the record's id; a goal's plan or pause has its goal's
     * @param parentId the record it belongs to: an exercise's or a set's session, a milestone's goal
     * @param version the record's version, which goes up with every change (FR-SYNC-02)
     * @param deleted it was deleted, or soft-deleted (FR-SYNC-04)
     */
    public record RecordChange(
            String kind, UUID id, @Schema(nullable = true) UUID parentId, long version, boolean deleted) {}
}
