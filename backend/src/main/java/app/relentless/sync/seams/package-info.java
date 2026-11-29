/**
 * What device sync needs from features other milestones own, as small interfaces (SPEC §13: M5 ran
 * alongside M4, M6 and M7).
 *
 * <ul>
 *   <li>{@link app.relentless.sync.seams.DeviceEntryWriter} and {@link
 *       app.relentless.sync.seams.EntryReader}: entries, implemented over the logging feature's
 *       {@code EntryService} by {@code app.relentless.sync.LoggedEntries}.
 *   <li>{@link app.relentless.sync.seams.WorkoutSessions}: workouts logged in the app (M7).
 *   <li>{@link app.relentless.sync.seams.EstimatedBmr}: the engine's Estimated BMR, implemented by
 *       {@code app.relentless.stats.EngineEstimatedBmr}.
 * </ul>
 *
 * <p>{@code WorkoutSessions} still has a stand-in, {@code NoWorkouts}. Each implementation is a plain
 * component, so a second bean of one interface stops the app from starting rather than one silently
 * winning.
 */
package app.relentless.sync.seams;
