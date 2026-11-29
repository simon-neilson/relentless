/// Switches for the parts of Your coach still being finished, so working
/// screens can ship while the rest is built. Each can be turned on or off at
/// build time, for example `--dart-define=COACH_UPLOAD_FILES=true`.
abstract final class CoachFeatures {
  /// The guided interview (FR-INT-02 to FR-INT-09).
  static const interview = bool.fromEnvironment(
    'COACH_INTERVIEW',
    defaultValue: true,
  );

  /// Pasting text for the coach to sort into sections (FR-INT-07).
  static const upload = bool.fromEnvironment(
    'COACH_UPLOAD',
    defaultValue: true,
  );

  /// Choosing a PDF, Word or text file to upload. The API takes files
  /// already; the app needs a file picker plugin first, so this is off.
  static const uploadFiles = bool.fromEnvironment(
    'COACH_UPLOAD_FILES',
    defaultValue: false,
  );

  /// Derived targets on each section (FR-CTX-06).
  static const targets = bool.fromEnvironment(
    'COACH_TARGETS',
    defaultValue: true,
  );
}
