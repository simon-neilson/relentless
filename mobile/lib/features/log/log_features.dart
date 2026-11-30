/// Switches for the parts of the Log tab (M4) that are still being built.
///
/// Each one hides a whole piece of the screen, so nothing half-finished shows
/// on the phone. Turn one on once its screens are done and tested.
abstract final class LogFeatures {
  /// Streams the coach's reply as it's written, from the `text/event-stream`
  /// form of `POST /conversations/{id}/messages` and `/answers` (§6.6,
  /// NFR-UX-02): events show as they happen and the reply's text grows in
  /// place. Off: the app waits for the whole TurnResult as JSON. Off until
  /// it's been tried on the phone over the real network.
  static const streaming = false;

  /// The mic in the composer: hold or tap to talk (FR-NLI-07).
  static const voice = true;

  /// The day view and its history, from the date chip (FR-BACK-02,
  /// FR-HIST-02, FR-HIST-03).
  static const dayView = true;

  /// Reviewing back-fill and import drafts day by day, from the Log tab's
  /// menu (FR-BACK-03, FR-BACK-06).
  static const drafts = true;

  /// Importing a CSV, XLSX or text file: map it, run it, then review its
  /// draft (FR-BACK-06).
  static const imports = true;

  /// The library (foods, meals, activities and suggestions) and measurement
  /// types with their definitions, from the Log tab's menu (FR-FOOD-05,
  /// FR-ACT-04, FR-MEAS-04, FR-MEAS-05).
  static const library = true;

  /// The floating mic-and-compose button on every other screen, which opens
  /// a compact composer (FR-NLI-01, FR-NLI-04). It hides over the live
  /// session, the camera and the tour, which have their own bottom buttons.
  static const universalInput = true;

  /// The composer's camera and gallery: photos of a meal or a label, then
  /// the draft to confirm (FR-FOOD-04).
  static const photos = true;

  /// The card for recent days with nothing logged (FR-BACK-07).
  static const gaps = true;

  /// Backfilled estimates from the weight change across a gap (FR-BACK-08).
  static const backfillEstimates = true;

  /// Body photos, from the Log tab's menu and the day view: the in-app
  /// camera, gallery photos, the result, compare (SPEC §4.17).
  static const bodyPhotos = true;
}
