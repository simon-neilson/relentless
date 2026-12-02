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
    expect(StatsFormat.inUnit(7, 'hours'), '7');
    expect(StatsFormat.inUnit(5.43, 'km'), '5.4');
  });
}
