/// Switches for the parts of Train still being finished, so working screens
/// can ship while the rest is built. Each can be turned on at build time, for
/// example `--dart-define=TRAIN_QUANTITIES=true`.
abstract final class TrainFeatures {
  /// Sets that record what their exercise says: a time, a distance, a count,
  /// a number or only that it was done, beside weight and reps (FR-TRN-40).
  /// Off until adding
  /// a category or a type lands (slice 4), so no half-built screen ships.
  // INTEGRATION(train): turn on once adding a category or type lands (slice 4).
  // Not const, so a test can turn it on.
  static bool quantities = const bool.fromEnvironment(
    'TRAIN_QUANTITIES',
    defaultValue: false,
  );
}
