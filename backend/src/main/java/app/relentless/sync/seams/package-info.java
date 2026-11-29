/**
 * What device sync needs from features other milestones own, as small interfaces (SPEC §13: M5 ran
 * alongside M4, M6 and M7).
 *
 * <ul>
 *   <li>{@link app.relentless.sync.seams.DeviceEntryWriter} and {@link
 *       app.relentless.sync.seams.EntryReader}: entries, implemented over the logging feature's
 *       {@code EntryService} by {@code app.relentless.sync.LoggedEntries}.
 *   <li>{@link app.relentless.sync.seams.DeviceOverrides}: overrides (M4, FR-HIST-04).
 *   <li>{@link app.relentless.sync.seams.WorkoutSessions}: workouts logged in the app (M7).
 *   <li>{@link app.relentless.sync.seams.EstimatedBmr}: the engine's Estimated BMR (M6).
 * </ul>
 *
 * <p>The last three have stand-ins until their milestones provide them. When one lands, delete its
 * stand-in here: each is a plain component, so two beans of one interface stop the app from
 * starting rather than one silently winning.
 */
package app.relentless.sync.seams;
