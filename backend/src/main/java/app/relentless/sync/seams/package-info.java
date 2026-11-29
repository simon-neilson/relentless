/**
 * What device sync needs from features other milestones own, as small interfaces, each with a
 * stand-in until the real one lands (SPEC §13: M5 runs alongside M4, M6 and M7).
 *
 * <ul>
 *   <li>{@link app.relentless.sync.seams.DeviceEntryWriter} and {@link
 *       app.relentless.sync.seams.EntryReader}: entries (M4 logging). Until M4 provides them,
 *       {@link app.relentless.sync.seams.PendingEntries} says entries aren't available, and sync
 *       leaves the types that become entries for a later sync rather than losing them.
 *   <li>{@link app.relentless.sync.seams.SyncChangesets}: changesets with origin sync (M4 history).
 *   <li>{@link app.relentless.sync.seams.DeviceOverrides}: overrides (M4, FR-HIST-04).
 *   <li>{@link app.relentless.sync.seams.WorkoutSessions}: workouts logged in the app (M7).
 *   <li>{@link app.relentless.sync.seams.EstimatedBmr}: the engine's Estimated BMR (M6).
 * </ul>
 *
 * <p>When a milestone provides its implementation, delete the stand-in here: each is a plain
 * component, so two beans of one interface stop the app from starting rather than one silently
 * winning.
 */
package app.relentless.sync.seams;
