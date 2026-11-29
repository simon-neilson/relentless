/**
 * What device sync needs from features other milestones own, as small interfaces.
 *
 * <ul>
 *   <li>{@link app.relentless.sync.seams.DeviceEntryWriter} and {@link
 *       app.relentless.sync.seams.EntryReader}: entries, implemented over the logging feature's
 *       {@code EntryService} by {@code app.relentless.sync.LoggedEntries}.
 *   <li>{@link app.relentless.sync.seams.WorkoutSessions}: workouts logged in the app, implemented by
 *       {@code app.relentless.training.TrainingWorkouts}.
 *   <li>{@link app.relentless.sync.seams.EstimatedBmr}: the engine's Estimated BMR, implemented by
 *       {@code app.relentless.stats.EngineEstimatedBmr}.
 * </ul>
 *
 * <p>Each implementation is a plain component, so a second bean of one interface stops the app from
 * starting rather than one silently winning.
 */
package app.relentless.sync.seams;
