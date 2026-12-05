import 'package:intl/intl.dart';

/// How training numbers read on screen: tabular figures in the user's
/// locale, with no needless decimals.
abstract final class TrainFormat {
  static final _kg = NumberFormat('#,##0.##');
  static final _volume = NumberFormat('#,##0');
  static final _percent = NumberFormat('+0.0;-0.0');

  /// A load: 98.2, 40, 42.5.
  static String load(num? kg) => kg == null ? '–' : _kg.format(kg);

  /// A volume, rounded to the kilogram: 5,202.
  static String volume(num? kg) => kg == null ? '–' : _volume.format(kg);

  /// A signed change in kg: +98, −9.
  static String volumeChange(num kg) {
    final rounded = kg.round();
    return rounded >= 0 ? '+$rounded' : '−${rounded.abs()}';
  }

  /// A signed percentage: +15.3%, −0.6%.
  static String percent(num? value) =>
      value == null ? '–' : '${_percent.format(value).replaceFirst('-', '−')}%';

  /// "98.2 × 7", or "65 kg × 7" with the [unit] of a weight typed in the
  /// other unit (FR-TRN-49).
  static String set(num? load, int? reps, {String? unit}) =>
      '${[TrainFormat.load(load), if (load != null) ?unit].join(' ')} '
      '× ${reps ?? '–'}';

  /// A distance: "400 m" under a kilometre, else "5.2 km".
  static String distance(num? meters) {
    if (meters == null) return '–';
    if (meters < 1000) return '${meters.round()} m';
    final km = meters / 1000;
    return '${km.toStringAsFixed(km == km.roundToDouble() ? 0 : 2).replaceFirst(RegExp(r'0$'), '')} km';
  }

  /// A countdown: 0:48, 1:30.
  static String clock(Duration d) {
    final seconds = d.inSeconds < 0 ? 0 : d.inSeconds;
    return '${seconds ~/ 60}:${(seconds % 60).toString().padLeft(2, '0')}';
  }
}
