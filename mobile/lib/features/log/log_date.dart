import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';

/// Today, on the phone's calendar, by [clockProvider]'s clock.
DateTime todayBy(DateTime Function() clock) => DateUtils.dateOnly(clock());

/// A day as the API writes it: `2026-11-29`.
String isoDate(DateTime day) => DateFormat('yyyy-MM-dd').format(day);

/// A day from the API's `2026-11-29`.
DateTime parseIsoDate(String text) => DateTime.parse(text);

/// "Today", "Yesterday", or a short date like "Thu 27 Nov".
String dayLabel(AppLocalizations l10n, DateTime day, DateTime today) {
  final difference = today.difference(DateUtils.dateOnly(day)).inDays;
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
/// (FR-BACK-01).
final logDateProvider = NotifierProvider<LogDateController, DateTime>(
  LogDateController.new,
);

class LogDateController extends Notifier<DateTime> {
  @override
  DateTime build() => todayBy(ref.read(clockProvider));

  void set(DateTime day) => state = DateUtils.dateOnly(day);

  void reset() => state = todayBy(ref.read(clockProvider));
}
