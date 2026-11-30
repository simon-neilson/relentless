import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../core/view_cache.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../log/day_data.dart';
import '../stats/stats_format.dart';

/// The cut-off hour that ends a day (`day.cutoffHour`, SPEC §5.1), from the
/// user's settings. Until they load, or offline, it's the published default.
final cutoffHourProvider = FutureProvider<int>((ref) async {
  try {
    final response = await ref.watch(apiProvider).settings.getSettings();
    for (final setting in response.settings ?? const []) {
      if (setting.key == 'day.cutoffHour' && setting.value is num) {
        return (setting.value! as num).toInt();
      }
    }
  } on Object {
    // Fall through to the default.
  }
  return _defaultCutoffHour;
}, retry: (_, _) => null);

/// `day.cutoffHour`'s default in the backend's settings/defaults.yml, for when
/// the setting can't be read.
const _defaultCutoffHour = 3;

/// Today by the cut-off rule: before the cut-off hour it's still yesterday.
DateTime todayAt(DateTime now, int cutoffHour) {
  final date = DateTime(now.year, now.month, now.day);
  return now.hour < cutoffHour ? date.subtract(const Duration(days: 1)) : date;
}

/// The day Today is showing. Null means today, whatever today is.
class SelectedDay extends Notifier<DateTime?> {
  @override
  DateTime? build() => null;

  void show(DateTime? day) => state = day;
}

final selectedDayProvider = NotifierProvider<SelectedDay, DateTime?>(
  SelectedDay.new,
);

/// The date Today shows.
final shownDayProvider = Provider<DateTime>((ref) {
  final chosen = ref.watch(selectedDayProvider);
  if (chosen != null) return chosen;
  final cutoff = ref.watch(cutoffHourProvider).value ?? _defaultCutoffHour;
  return todayAt(ref.watch(clockProvider)(), cutoff);
});

/// A day's energy figures (FR-TRD-01). Reloads when an entry is saved,
/// edited or undone anywhere in the app.
///
/// Both open on the copy kept on the phone, then refresh (NFR-UX-04).
final dayStatsProvider = StreamProvider.autoDispose.family<DayResponse, String>(
  (ref, date) {
    ref.watch(entriesChangedProvider);
    final stats = ref.watch(apiProvider).stats;
    return cachedThenFresh(
      ref,
      'today.stats.$date',
      fetch: () => stats.getStatsDaysByDate(date: date),
      encode: (value) => value.toJson(),
      decode: (json) => DayResponse.fromJson((json! as Map).cast()),
    );
  },
  retry: (_, _) => null,
);

/// A day's entries, for the timeline. Reloads with every change to entries.
final dayEntriesProvider = StreamProvider.autoDispose.family<DayView, String>((
  ref,
  date,
) {
  ref.watch(entriesChangedProvider);
  final entries = ref.watch(apiProvider).entries;
  return cachedThenFresh(
    ref,
    'today.entries.$date',
    fetch: () => entries.getDaysByDate(date: date),
    encode: (value) => value.toJson(),
    decode: (json) => DayView.fromJson((json! as Map).cast()),
  );
}, retry: (_, _) => null);

/// The share of [day]'s Estimated BMR burnt by [now] (FR-TRD-01): the part of
/// the day's 24 hours, from midnight, gone so far. So half by midday, 0 before
/// the day starts and 1 once it's over. A day's length comes from the
/// calendar, so a daylight-saving change is counted right.
double bmrShareAt(DateTime day, DateTime now) {
  final start = DateTime(day.year, day.month, day.day);
  final end = DateTime(day.year, day.month, day.day + 1);
  if (!now.isAfter(start)) return 0;
  if (!now.isBefore(end)) return 1;
  return now.difference(start).inSeconds / end.difference(start).inSeconds;
}

/// Ticks once a minute while Today shows, so figures that build up through
/// the day stay current.
final minuteTickProvider = StreamProvider.autoDispose<int>(
  (ref) => Stream.periodic(const Duration(minutes: 1), (i) => i),
);

String apiDate(DateTime day) => ApiDate.of(day);
