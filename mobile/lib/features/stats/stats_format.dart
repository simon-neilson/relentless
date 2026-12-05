import 'package:intl/intl.dart';

/// Numbers as the app shows them (DESIGN.md §2: tabular figures, a true minus
/// sign). Missing values show as an en dash, never as zero (P3).
abstract final class StatsFormat {
  static const missing = '–';

  static final _whole = NumberFormat('#,##0', 'en_AU');
  static final _oneDp = NumberFormat('#,##0.0', 'en_AU');
  static final _twoDp = NumberFormat('#,##0.00', 'en_AU');
  static final _toFourDp = NumberFormat('#,##0.00##', 'en_AU');
  static final _oneOrTwoDp = NumberFormat('#,##0.0#', 'en_AU');

  /// 1,954, or −1,052.
  static String whole(num? value) =>
      value == null ? missing : _minus(_whole.format(value.round()));

  /// 100.3
  static String oneDp(num? value) =>
      value == null ? missing : _minus(_oneDp.format(value));

  static String twoDp(num? value) =>
      value == null ? missing : _minus(_twoDp.format(value));

  /// A number in a table of working: whole when it is one (21, not 21.00),
  /// else to two places, and up to four for a share under 1 (0.0394).
  static String tidy(num? value) {
    if (value == null) return missing;
    if (value == value.roundToDouble()) return whole(value);
    return value.abs() < 1 ? _minus(_toFourDp.format(value)) : twoDp(value);
  }

  /// A weigh-in as it was entered: 89.4, or 8.95 when it has a hundredth.
  static String weighIn(num? kg) =>
      kg == null ? missing : _minus(_oneOrTwoDp.format(kg));

  /// +0.4 or −15.1: a change, with its sign.
  static String change(num? value, {int places = 1}) {
    if (value == null) return missing;
    final text = places == 0
        ? whole(value)
        : places == 2
        ? twoDp(value)
        : oneDp(value);
    return value > 0 ? '+$text' : text;
  }

  /// 64%
  static String percent(num? share) =>
      share == null ? missing : '${(share * 100).round()}%';

  /// Units whose figures are whole numbers. Every other unit shows one
  /// decimal place. The one list for the app: the web's matches it, and both
  /// run the cases in testdata/unit_places.json (docs/RULES.md).
  static const _wholeUnits = {
    'kcal',
    'kcal/day',
    'steps',
    'g',
    'min',
    'bpm',
    'ms',
    'count',
    'records',
    'meals',
    'runs',
    ..._countUnits,
  };

  /// Counts said without their unit: "1 to go", not "1 sessions to go".
  static const _countUnits = {'sessions', 'times', 'days', 'workouts'};

  /// How many decimal places a figure in [unit] shows: 0 or 1.
  static int places(String? unit) => _wholeUnits.contains(unit) ? 0 : 1;

  /// Whether [unit] is a count, said without its unit.
  static bool isCount(String? unit) => _countUnits.contains(unit);

  /// A value in the unit it's measured in, to [places]: 1,954 kcal, 101.4 kg.
  /// A pace in min/km as minutes and seconds.
  static String inUnit(num? value, String? unit) => unit == 'min/km'
      ? pace(value)
      : places(unit) == 0
      ? whole(value)
      : oneDp(value);

  /// A running pace in minutes per km as minutes and seconds: 5:42.
  static String pace(num? minutesPerKm) {
    if (minutesPerKm == null) return missing;
    final seconds = (minutesPerKm * 60).round();
    return '${seconds ~/ 60}:${(seconds % 60).toString().padLeft(2, '0')}';
  }

  static String _minus(String text) => text.replaceAll('-', '−');
}

/// Dates as the API sends them, yyyy-MM-dd.
abstract final class ApiDate {
  static final _format = DateFormat('yyyy-MM-dd');

  static String of(DateTime date) => _format.format(date);

  static DateTime parse(String text) => DateTime.parse(text);
}
