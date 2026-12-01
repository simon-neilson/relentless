import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../today/today_data.dart' show currentDayProvider;

/// Today, on the phone's calendar, by [clockProvider]'s clock.
DateTime todayBy(DateTime Function() clock) => DateUtils.dateOnly(clock());

/// Whole calendar days from [from] to [to], ignoring the time of day.
///
/// Counted on UTC dates, so a daylight-saving change in between doesn't make
/// a day 23 hours long and lose it: local midnights either side of one are
/// a day minus an hour apart, which `Duration.inDays` rounds down.
int calendarDaysBetween(DateTime from, DateTime to) => DateTime.utc(
  to.year,
  to.month,
  to.day,
).difference(DateTime.utc(from.year, from.month, from.day)).inDays;

/// A day as the API writes it: `2026-11-29`.
String isoDate(DateTime day) => DateFormat('yyyy-MM-dd').format(day);

/// A day from the API's `2026-11-29`.
DateTime parseIsoDate(String text) => DateTime.parse(text);

/// "Today", "Yesterday", or a short date like "Thu 27 Nov".
String dayLabel(AppLocalizations l10n, DateTime day, DateTime today) {
  final difference = calendarDaysBetween(day, today);
  return switch (difference) {
    0 => l10n.logToday,
    1 => l10n.logYesterday,
    _ => DateFormat('EEE d MMM').format(day),
  };
}

/// "9:10 am" from the API's `09:10:00`.
String? shownTime(String? time) {
  if (time == null || time.length < 5) return null;
  final hour = int.tryParse(time.substring(0, 2));
  final minute = int.tryParse(time.substring(3, 5));
  if (hour == null || minute == null) return null;
  return DateFormat('h:mm a')
      .format(DateTime(2000, 1, 1, hour, minute))
      .toLowerCase();
}

/// The day the Log tab logs to: today unless the date chip says otherwise
/// (FR-BACK-01). Today is the day by the cut-off rule (SPEC §5.1), and it
/// moves on when the day ends, so a Log tab left open overnight logs to the
/// new day.
final logDateProvider = NotifierProvider<LogDateController, DateTime>(
  LogDateController.new,
);

/// The day picked on the date chip, or null for today.
final _pickedLogDateProvider = NotifierProvider<_PickedLogDate, DateTime?>(
  _PickedLogDate.new,
);

class _PickedLogDate extends Notifier<DateTime?> {
  @override
  DateTime? build() => null;

  void pick(DateTime? day) => state = day;
}

class LogDateController extends Notifier<DateTime> {
  @override
  DateTime build() =>
      ref.watch(_pickedLogDateProvider) ?? ref.watch(currentDayProvider);

  /// Logs to [day]. Picking today follows today again.
  void set(DateTime day) {
    final only = DateUtils.dateOnly(day);
    ref
        .read(_pickedLogDateProvider.notifier)
        .pick(only == ref.read(currentDayProvider) ? null : only);
  }

  void reset() => ref.read(_pickedLogDateProvider.notifier).pick(null);
}
