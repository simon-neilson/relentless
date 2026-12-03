import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/view_cache.dart';
import '../health_connect/sync/device_data_changed.dart';
import '../log/day_data.dart';
import '../stats/stats_format.dart';
import '../today/goals_data.dart';

/// A goal's page on a day (FR-GOAL-16): the goal as Today sees it, and the
/// figures moving with it (FR-GOAL-17). Reloads when an entry, a sync or a
/// goal changes, and opens on the copy kept on the phone (NFR-UX-04).
final goalPageProvider = StreamProvider.autoDispose
    .family<GoalPage, ({String id, String date})>((ref, query) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider)
        ..watch(goalsChangedProvider);
      final goals = ref.watch(apiProvider).goals;
      return cachedThenFresh(
        ref,
        'goals.page.${query.id}.${query.date}',
        fetch: () => goals.getGoalsByIdPage(id: query.id, date: query.date),
        encode: (value) => value.toJson(),
        decode: (json) => GoalPage.fromJson((json! as Map).cast()),
      );
    }, retry: (_, _) => null);

/// The ranges a goal's chart offers (FR-GOAL-16): 1M, 3M, 6M, 1Y and All.
enum GoalRange { month, quarter, half, year, all }

extension GoalRangeWindow on GoalRange {
  /// How many days back the range reaches; null for all time.
  int? get days => switch (this) {
    GoalRange.month => 30,
    GoalRange.quarter => 91,
    GoalRange.half => 182,
    GoalRange.year => 365,
    GoalRange.all => null,
  };

  /// The window as the stats API takes it.
  String get window => switch (days) {
    final days? => 'last:$days',
    null => 'all',
  };
}

/// The same days a year earlier, as the stats API takes them, to draw
/// faintly behind a goal's line (FR-GOAL-16); null when the range has no
/// days to shift.
String? yearEarlierWindow(DateTime? first, DateTime? last) {
  if (first == null || last == null) return null;
  DateTime back(DateTime d) => DateTime(d.year - 1, d.month, d.day);
  return 'range:${ApiDate.of(back(first))}..${ApiDate.of(back(last))}';
}
