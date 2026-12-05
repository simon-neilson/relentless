/**
 * The records device sync shares with the features it reads from and writes to: entries
 * ({@code app.relentless.sync.LoggedEntries}, over the logging feature's {@code EntryService}),
 * workouts logged in the app ({@code app.relentless.training.TrainingWorkouts}) and the engine's
 * Estimated BMR ({@code app.relentless.stats.EngineEstimatedBmr}). Sync calls those classes
 * directly.
 */
package app.relentless.sync.seams;
