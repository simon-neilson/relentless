import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/view_cache.dart';
import '../health_connect/sync/device_data_changed.dart';
import '../log/day_data.dart';
import '../stats/body_units.dart';
import '../stats/stats_format.dart';
import '../train/weight_units.dart';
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
      final body = ref.watch(bodyWeightUnitProvider);
      return cachedThenFresh(
        ref,
        'goals.page.${query.id}.${query.date}',
        fetch: () => goals.getGoalsByIdPage(id: query.id, date: query.date),
        encode: (value) => value.toJson(),
        decode: (json) => GoalPage.fromJson((json! as Map).cast()),
      ).map((page) => goalPageIn(page, body));
    }, retry: (_, _) => null);

/// A weekly goal's figure for each week of a window, for its chart
/// (FR-GOAL-16), worked out by the server by the goal's own rule. Reloads
/// when an entry, a sync or a goal changes.
final goalWeeksProvider = FutureProvider.autoDispose
    .family<GoalChartWeeks, ({String id, String date, String window})>((
      ref,
      query,
    ) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider)
        ..watch(goalsChangedProvider);
      return ref
          .watch(apiProvider)
          .goals
          .getGoalsByIdWeeks(
            id: query.id,
            date: query.date,
            window: query.window,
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

/// Past goals (FR-GOAL-22): every retired goal, most recently retired first.
/// Reloads when a goal changes.
final pastGoalsProvider = FutureProvider.autoDispose<PastGoalsResponse>((ref) {
  ref.watch(goalsChangedProvider);
  final body = ref.watch(bodyWeightUnitProvider);
  return ref.watch(apiProvider).goals.getGoalsPast().then((past) {
    if (body == WeightUnit.kg) return past;
    final json = past.toJson();
    final goals = json['goals'];
    if (goals is List) {
      json['goals'] = [
        for (final p in goals)
          if (p is Map && p['goal'] is Map)
            {
              ...p.cast<String, Object?>(),
              'goal': goalIn((p['goal']! as Map).cast(), body),
            }
          else
            p,
      ];
    }
    return PastGoalsResponse.fromJson(json);
  });
}, retry: (_, _) => null);

/// A goal's page with a goal in kg, and the figures moving with it in kg,
/// shown in [body]'s unit (FR-MEAS-02).
GoalPage goalPageIn(GoalPage page, WeightUnit body) {
  if (body == WeightUnit.kg) return page;
  final json = page.toJson();
  final goal = json['goal'];
  if (goal is Map) json['goal'] = goalIn(goal.cast(), body);
  json['moving'] = [
    for (final m in page.moving)
      m.unit == 'kg'
          ? BodyUnits.convert(m.toJson(), body, fields: {'usual', 'recent'})
          : m.toJson(),
  ];
  return GoalPage.fromJson(json);
}

/// Pauses a goal, or resumes it, moving its date and open milestones back by
/// the days it was paused when [shift] says so (FR-GOAL-22).
Future<void> setGoalPaused(
  WidgetRef ref,
  String goalId, {
  required bool paused,
  bool shift = false,
}) async {
  await ref
      .read(apiProvider)
      .goals
      .postGoalsByIdLifecycle(
        id: goalId,
        body: GoalLifecycleRequest(
          action: paused
              ? GoalLifecycleRequestAction.pause
              : GoalLifecycleRequestAction.resume,
          shift: paused ? null : shift,
        ),
      );
  ref.read(goalsChangedProvider.notifier).changed();
}

/// Makes a past goal active again (FR-GOAL-22).
Future<void> reactivateGoal(WidgetRef ref, String goalId) async {
  await ref
      .read(apiProvider)
      .goals
      .postGoalsByIdLifecycle(
        id: goalId,
        body: const GoalLifecycleRequest(
          action: GoalLifecycleRequestAction.reactivate,
        ),
      );
  ref.read(goalsChangedProvider.notifier).changed();
}

/// To check on a day (FR-TRD-16): what's waiting on the person's answer,
/// newest first. Reloads when an entry or a goal changes.
final todayChecksProvider = FutureProvider.autoDispose
    .family<TodayChecks, String>((ref, date) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(goalsChangedProvider);
      return ref.watch(apiProvider).goals.getTodayChecks(date: date);
    }, retry: (_, _) => null);
