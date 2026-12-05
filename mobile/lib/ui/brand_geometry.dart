/// The shape of the Relentless mark: a monoline R and its full stop, drawn in a
/// unit square.
///
/// `BrandMark` (brand_mark.dart) paints it in the app, and
/// `tool/generate_icons.dart` draws the launcher icon, system splash icon and
/// notification icon from the same numbers, so they can't drift apart. Plain
/// Dart with no Flutter imports, so the tool can use it.
///
/// The R is one stroke with round ends and joins: a stem, a bowl that closes
/// back onto the stem, and a leg from the bowl to the baseline. A round full
/// stop sits on the baseline after the leg, in `accent.blue`. The R moves left
/// to make room, so the R and its stop together sit in the middle.
abstract final class BrandGeometry {
  /// Stroke width, as a fraction of the square.
  static const double markStroke = 0.13;

  /// The stem's centre line.
  static const double markStemX = 0.225;
  static const double markTop = 0.24;
  static const double markBottom = 0.76;

  /// The bowl: straight along the top to [markBowlTurnX], round a half circle
  /// of [markBowlRadius], and straight back to the stem.
  static const double markBowlTurnX = 0.42;
  static const double markBowlRadius = 0.135;

  /// The leg runs from the bottom of the bowl to the baseline.
  static const double markLegStartX = 0.36;
  static const double markLegEndX = 0.555;

  /// The full stop: a dot a little heavier than the stroke, sitting on the
  /// same baseline as the R's ink, a short gap after the leg's round end.
  static const double markStopRadius = 0.085;
  static const double markStopX = 0.755;
  static const double markStopY = markInkBottom - markStopRadius;

  /// Where the bottom of the bowl meets the stem.
  static const double markWaist = markTop + 2 * markBowlRadius;

  /// The top and bottom of the ink, where the mark's gradient starts and ends.
  static const double markInkTop = markTop - markStroke / 2;
  static const double markInkBottom = markBottom + markStroke / 2;

  /// The mark's size inside the brand ring, as a fraction of the ring's
  /// diameter. The splash draws a 56 px mark in a 132 px ring.
  static const double markInRing = 56 / 132;

  /// The wordmark's full stop, in ems of the wordmark's size: a round dot in
  /// `accent.blue`, sitting on the baseline [wordmarkStopGap] after the last
  /// letter. The web's wordmark (web/src/ui/Wordmark.module.css) uses the same
  /// figures.
  static const double wordmarkStopSize = 0.24;
  static const double wordmarkStopGap = 0.04;
}
