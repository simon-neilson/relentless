import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/log/gaps.dart';
import 'package:relentless/features/log/log_date.dart';

void main() {
  group('calendar days, across a daylight-saving change', () {
    // Local midnights either side of a clock change are a day minus an hour
    // apart, as 1 am here stands in for. Counting by Duration loses a day.
    test('counts whole calendar days, whatever the time of day', () {
      expect(
        calendarDaysBetween(DateTime(2026, 8, 11, 1), DateTime(2026, 12, 1)),
        112,
      );
      expect(
        calendarDaysBetween(DateTime(2026, 11, 30, 23), DateTime(2026, 12, 1)),
        1,
      );
      expect(
        calendarDaysBetween(DateTime(2026, 12, 1), DateTime(2026, 12, 1, 23)),
        0,
      );
      expect(
        calendarDaysBetween(DateTime(2026, 12, 1), DateTime(2026, 11, 30)),
        -1,
      );
    });

    test("a gap's run of days isn't broken by a short day", () {
      final gap = newestGap([
        DateTime(2026, 10, 5),
        DateTime(2026, 10, 4, 1),
        DateTime(2026, 10, 3),
      ]);
      expect(gap, hasLength(3));
    });
  });
}
