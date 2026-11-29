/// The shape of the Relentless mark: a monoline R, drawn in a unit square.
///
/// `BrandMark` (brand_mark.dart) paints it in the app, and
/// `tool/generate_icons.dart` draws the launcher icon, system splash icon and
/// notification icon from the same numbers, so they can't drift apart. Plain
/// Dart with no Flutter imports, so the tool can use it.
///
/// The R is one stroke with round ends and joins: a stem, a bowl that closes
/// back onto the stem, and a leg from the bowl to the baseline.
abstract final class BrandGeometry {
  /// Stroke width, as a fraction of the square.
  static const double markStroke = 0.13;

  /// The stem's centre line.
  static const double markStemX = 0.335;
  static const double markTop = 0.24;
  static const double markBottom = 0.76;

  /// The bowl: straight along the top to [markBowlTurnX], round a half circle
  /// of [markBowlRadius], and straight back to the stem.
  static const double markBowlTurnX = 0.53;
  static const double markBowlRadius = 0.135;

  /// The leg runs from the bottom of the bowl to the baseline.
  static const double markLegStartX = 0.47;
  static const double markLegEndX = 0.665;

  /// Where the bottom of the bowl meets the stem.
  static const double markWaist = markTop + 2 * markBowlRadius;

  /// The top and bottom of the ink, where the mark's gradient starts and ends.
  static const double markInkTop = markTop - markStroke / 2;
  static const double markInkBottom = markBottom + markStroke / 2;

  /// The mark's size inside the brand ring, as a fraction of the ring's
  /// diameter. The splash draws a 56 px mark in a 132 px ring.
  static const double markInRing = 56 / 132;
}
