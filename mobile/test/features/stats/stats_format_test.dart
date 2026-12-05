import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/stats/stats_format.dart';

void main() {
  test('a running pace is minutes and seconds per km', () {
    expect(StatsFormat.pace(5.7), '5:42');
    expect(StatsFormat.pace(6), '6:00');
    expect(StatsFormat.pace(null), StatsFormat.missing);
    expect(StatsFormat.inUnit(5.7, 'min/km'), '5:42');
  });

  test('counts and minutes are whole numbers', () {
    expect(StatsFormat.inUnit(2.6, 'meals'), '3');
    expect(StatsFormat.inUnit(132.4, 'min'), '132');
    expect(StatsFormat.inUnit(7.5, 'hours'), '7.5');
    expect(StatsFormat.inUnit(5.43, 'km'), '5.4');
  });

  // The cases the web runs too (docs/RULES.md).
  test('every unit shows the places testdata/unit_places.json gives it', () {
    final cases =
        (jsonDecode(File('../testdata/unit_places.json').readAsStringSync())
                as Map<String, Object?>)['cases']!
            as List<Object?>;
    for (final c in cases.cast<Map<String, Object?>>()) {
      final unit = c['unit'] as String?;
      expect(StatsFormat.places(unit), c['places'], reason: '$unit');
      expect(StatsFormat.isCount(unit), c['count'], reason: '$unit');
    }
  });
}
