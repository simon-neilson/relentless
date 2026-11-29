/// Height conversions for the Quick profile. The API stores centimetres to one
/// decimal place, from 50 to 272 (FR-ACC-04).
abstract final class Height {
  static const minCm = 50;
  static const maxCm = 272;

  static const _cmPerInch = 2.54;

  /// Whether the API accepts [cm].
  static bool inRange(num cm) => cm >= minCm && cm <= maxCm;

  /// [cm] to one decimal place, as the API stores it.
  static double round(num cm) => (cm * 10).round() / 10;

  /// [cm] as feet and whole inches, to the nearest inch.
  static ({int feet, int inches}) toFeetAndInches(num cm) {
    final totalInches = (cm / _cmPerInch).round();
    return (feet: totalInches ~/ 12, inches: totalInches % 12);
  }

  static double fromFeetAndInches({required int feet, required int inches}) =>
      round((feet * 12 + inches) * _cmPerInch);
}
