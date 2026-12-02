/// Switches for the parts of Train still being finished, so working screens
/// can ship while the rest is built. Each can be turned on at build time, for
/// example `--dart-define=TRAIN_QUANTITIES=true`.
abstract final class TrainFeatures {
  /// Sets that record what their exercise says: a time, a distance, a count,
  /// a number or only that it was done, beside weight and reps (FR-TRN-40).
  /// On since you can add your own categories and types (slice 4); build
  /// with `--dart-define=TRAIN_QUANTITIES=false` to show weight and reps only.
  // Not const, so a test can turn it off.
  static bool quantities = const bool.fromEnvironment(
    'TRAIN_QUANTITIES',
    defaultValue: true,
  );
}
