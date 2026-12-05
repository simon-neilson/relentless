import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../core/clock.dart';

/// A day's device figures, what was logged by hand, and the value in effect
/// after overrides (FR-DEV-06, FR-HIST-04).
class DeviceDayView {
  const DeviceDayView({
    required this.date,
    required this.steps,
    required this.activeKcal,
    required this.overrides,
  });

  /// yyyy-MM-dd.
  final String date;
  final EffectiveValue steps;
  final EffectiveValue activeKcal;

  /// The day's overrides of steps and active calories, oldest first.
  final List<OverrideView> overrides;

  bool get hasAnything =>
      [steps, activeKcal].any(
        (v) => v.device != null || v.logged != null || v.overridden == true,
      ) ||
      overrides.isNotEmpty;

  List<OverrideView> of(OverrideResultOverrideMetric metric) => [
    for (final o in overrides)
      if (o.metric == metric) o,
  ];
}

/// The last week, newest first: only days with something on them.
final recentDeviceDaysProvider =
    FutureProvider.autoDispose<List<DeviceDayView>>((ref) async {
      final api = ref.watch(apiProvider).overrides;
      final today = ref.watch(clockProvider)();
      String date(DateTime d) =>
          '${d.year.toString().padLeft(4, '0')}-'
          '${d.month.toString().padLeft(2, '0')}-'
          '${d.day.toString().padLeft(2, '0')}';
      final from = date(DateTime(today.year, today.month, today.day - 6));
      final to = date(today);
      final (effective, overrides) = await (
        api.getEffective(from: from, to: to),
        api.getOverrides(from: from, to: to),
      ).wait;
      final dayOverrides = <String, List<OverrideView>>{};
      for (final o in overrides.overrides) {
        if (o.targetEntryId != null || o.date == null) continue;
        dayOverrides.putIfAbsent(o.date!, () => []).add(o);
      }
      return [
        for (final day in effective.reversed)
          if (day.date != null)
            DeviceDayView(
              date: day.date!,
              steps: day.steps ?? const EffectiveValue(overridden: false),
              activeKcal:
                  day.activeKcal ?? const EffectiveValue(overridden: false),
              overrides: dayOverrides[day.date!] ?? const [],
            ),
      ].where((d) => d.hasAnything).toList();
    });
