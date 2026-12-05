import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/view_cache.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/metric_tile.dart';
import '../../ui/normal_band.dart';
import '../../ui/section_label.dart';
import '../health_connect/sync/device_data_changed.dart';
import '../log/day_data.dart';
import '../stats/metric_states.dart';
import '../stats/show_working.dart';
import '../stats/stats_format.dart';
import '../train/session_kinds_providers.dart';
import 'goals_data.dart';
import 'today_more_cards.dart';
import '../stats/body_units.dart';
import '../train/weight_units.dart';

/// The groups the metrics that can go on Today are listed in (FR-TRD-09).
enum MetricGroup { body, activity, sessions, food, energy, sleep, heart }

/// A metric Today's Metrics card can show: the stats metric, its name and
/// its group.
typedef TodayMetric = ({String metric, String label, MetricGroup group});

/// The most tiles the Metrics card holds, as the server's TodayLayouts.
const maxTodayMetrics = 12;

/// The tiles before any are chosen: the five Today showed before
/// (FR-TRD-09). The same as the server's TodayLayouts defaults.
const defaultTodayMetrics = [
  'measurement.weight',
  'measurement.waist',
  'activity.steps',
  'sleep.duration',
  'heart.resting',
];

String metricGroupName(AppLocalizations l10n, MetricGroup group) =>
    switch (group) {
      MetricGroup.body => l10n.metricGroupBody,
      MetricGroup.activity => l10n.metricGroupActivity,
      MetricGroup.sessions => l10n.metricGroupSessions,
      MetricGroup.food => l10n.metricGroupFood,
      MetricGroup.energy => l10n.metricGroupEnergy,
      MetricGroup.sleep => l10n.metricGroupSleep,
      MetricGroup.heart => l10n.metricGroupHeart,
    };

/// Every metric that can be added, in its group's order (FR-TRD-09): the
/// figures the stats service has for a day (SPEC §5.5), with every
/// measurement type in use under Body and every live session category and
/// type under Sessions (FR-GOAL-11), named as the server names them.
List<TodayMetric> todayMetricCatalog(
  AppLocalizations l10n,
  List<MeasurementTypeView> types, {
  SessionCategoriesResponse? sessions,
}) => [
  (metric: 'measurement.weight', label: l10n.weight, group: MetricGroup.body),
  (metric: 'measurement.waist', label: l10n.waist, group: MetricGroup.body),
  for (final type in types)
    if (type.key != null &&
        type.key != 'weight' &&
        type.key != 'waist' &&
        type.archivedAt == null &&
        type.valueKind != MeasurementTypeViewValueKind.text)
      (
        metric: 'measurement.${type.key}',
        label: type.label ?? type.key!,
        group: MetricGroup.body,
      ),
  (metric: 'activity.steps', label: l10n.steps, group: MetricGroup.activity),
  (
    metric: 'activity.activeKcal',
    label: l10n.metricActiveBurn,
    group: MetricGroup.activity,
  ),
  (
    metric: 'activity.activeMinutes',
    label: l10n.metricActiveMinutes,
    group: MetricGroup.activity,
  ),
  (
    metric: 'activity.activeHours',
    label: l10n.metricActiveHours,
    group: MetricGroup.activity,
  ),
  (
    metric: 'activity.longestStillHours',
    label: l10n.metricLongestStill,
    group: MetricGroup.activity,
  ),
  for (final m in liveSessionMetrics(sessions))
    if (m.metric.metric case final metric?)
      (
        metric: metric,
        label: m.metric.label ?? metric,
        group: MetricGroup.sessions,
      ),
  (metric: 'meals.count', label: l10n.metricMeals, group: MetricGroup.food),
  (metric: 'intake.kcal', label: l10n.metricIntake, group: MetricGroup.food),
  (metric: 'intake.protein', label: l10n.protein, group: MetricGroup.food),
  (metric: 'intake.carbs', label: l10n.carbs, group: MetricGroup.food),
  (metric: 'intake.fat', label: l10n.fat, group: MetricGroup.food),
  (metric: 'intake.fibre', label: l10n.fibre, group: MetricGroup.food),
  (metric: 'intake.sugar', label: l10n.metricSugar, group: MetricGroup.food),
  (
    metric: 'alcohol.stdDrinks',
    label: l10n.metricAlcohol,
    group: MetricGroup.food,
  ),
  (
    metric: 'bmr.estimate',
    label: l10n.metricRestingBurn,
    group: MetricGroup.energy,
  ),
  (
    metric: 'energy.out',
    label: l10n.metricEnergyOut,
    group: MetricGroup.energy,
  ),
  (
    metric: 'energy.balance',
    label: l10n.metricBalance,
    group: MetricGroup.energy,
  ),
  (metric: 'sleep.duration', label: l10n.metricSleep, group: MetricGroup.sleep),
  (
    metric: 'sleep.inBed',
    label: l10n.metricTimeInBed,
    group: MetricGroup.sleep,
  ),
  (metric: 'sleep.deep', label: l10n.metricDeepSleep, group: MetricGroup.sleep),
  (
    metric: 'sleep.light',
    label: l10n.metricLightSleep,
    group: MetricGroup.sleep,
  ),
  (metric: 'sleep.rem', label: l10n.metricRemSleep, group: MetricGroup.sleep),
  (metric: 'sleep.awake', label: l10n.metricAwake, group: MetricGroup.sleep),
  (
    metric: 'heart.resting',
    label: l10n.vitalsResting,
    group: MetricGroup.heart,
  ),
  (metric: 'heart.avg', label: l10n.metricHeartAvg, group: MetricGroup.heart),
  (metric: 'heart.min', label: l10n.metricHeartMin, group: MetricGroup.heart),
  (metric: 'heart.max', label: l10n.metricHeartMax, group: MetricGroup.heart),
];

/// The figures for a day's tiles, in one call (FR-TRD-09). The metrics are
/// joined with commas, so the key compares by value. Reloads when an entry
/// changes or a sync brings in device data, and opens on the copy kept on
/// the phone (NFR-UX-04).
final dayTilesProvider = StreamProvider.autoDispose
    .family<DayTiles, ({String date, String metrics})>((ref, query) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider)
        // A tile's target comes from your goals.
        ..watch(goalsChangedProvider);
      final stats = ref.watch(apiProvider).stats;
      // A figure in kg shows in the body-weight unit (FR-MEAS-02).
      final body = ref.watch(bodyWeightUnitProvider);
      return cachedThenFresh(
        ref,
        'today.tiles.${query.date}.${query.metrics}',
        fetch: () => stats.getStatsDaysByDateTiles(
          date: query.date,
          metrics: query.metrics.split(','),
        ),
        encode: (value) => value.toJson(),
        decode: (json) => DayTiles.fromJson((json! as Map).cast()),
      ).map(
        (r) => body == WeightUnit.kg
            ? r
            : DayTiles.fromJson({
                ...r.toJson(),
                'tiles': BodyUnits.items(
                  [for (final t in r.tiles ?? const <DayTile>[]) t.toJson()],
                  body,
                  const {'value', 'average7', 'trend'},
                ),
              }),
      );
    }, retry: (_, _) => null);

/// `activity.weeklyActiveMinutes`'s default in the backend's
/// settings/defaults.yml: the adult guideline of 150 minutes a week.
const defaultWeeklyActiveMinutes = 150;

/// Your normal for each of a day's metrics (FR-TRD-13), for the tiles in the
/// Goals layout. Metrics without enough days are left out.
final normalsProvider = StreamProvider.autoDispose
    .family<MetricNormals, ({String date, String metrics})>((ref, query) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider);
      final stats = ref.watch(apiProvider).stats;
      final body = ref.watch(bodyWeightUnitProvider);
      return cachedThenFresh(
        ref,
        'today.normals.${query.date}.${query.metrics}',
        fetch: () => stats.getStatsNormal(
          date: query.date,
          metrics: query.metrics.split(','),
        ),
        encode: (value) => value.toJson(),
        decode: (json) => MetricNormals.fromJson((json! as Map).cast()),
      ).map(
        (r) => body == WeightUnit.kg
            ? r
            : MetricNormals.fromJson({
                ...r.toJson(),
                'normals': BodyUnits.items(
                  [
                    for (final n in r.normals ?? const <MetricNormal>[])
                      n.toJson(),
                  ],
                  body,
                  const {'value', 'low', 'high', 'lowest', 'highest', 'median'},
                ),
              }),
      );
    }, retry: (_, _) => null);

/// Your normal for a metric as the tiles use it (FR-TRD-13): the band, and
/// the scale it sits on.
typedef YourNormal = ({
  String metric,
  String? unit,
  double low,
  double high,
  double lowest,
  double highest,
});

/// [normal] as the tiles use it; null when the server left a figure out.
YourNormal? yourNormal(MetricNormal normal) {
  final MetricNormal(:metric, :low, :high, :lowest, :highest) = normal;
  if (metric == null ||
      low == null ||
      high == null ||
      lowest == null ||
      highest == null) {
    return null;
  }
  return (
    metric: metric,
    unit: normal.unit,
    low: low.toDouble(),
    high: high.toDouble(),
    lowest: lowest.toDouble(),
    highest: highest.toDouble(),
  );
}

/// What screen readers hear for your normal: "56 bpm, inside your normal of
/// 52 to 60" (DESIGN.md §6 `NormalBand`).
String normalSemantics(
  AppLocalizations l10n,
  String metric,
  YourNormal normal,
  double value,
) {
  String say(num v) {
    final f = tileFigure(l10n, metric, v, normal.unit);
    return f.unit == null ? f.value : '${f.value} ${f.unit}';
  }

  final low = tileFigure(l10n, metric, normal.low, normal.unit).value;
  final high = tileFigure(l10n, metric, normal.high, normal.unit).value;
  if (value > normal.high) return l10n.normalAbove(say(value), low, high);
  if (value < normal.low) return l10n.normalBelow(say(value), low, high);
  return l10n.normalInside(say(value), low, high);
}

/// Whether [value] sits on a goal's wrong side of [normal]: above it for an
/// at-most goal, below it for an at-least one (FR-TRD-13). Being outside
/// your normal is otherwise no fault.
bool normalWrongSide(
  YourNormal normal,
  double value,
  List<GoalProgress> goals,
) {
  for (final goal in goals) {
    if (goal.metric != normal.metric) continue;
    switch (goal.comparator) {
      case GoalProgressComparator.atMost when value > normal.high:
      case GoalProgressComparator.atLeast when value < normal.low:
        return true;
      default:
        break;
    }
  }
  return false;
}

/// The week's active minutes the Active minutes tile is shown against
/// (`activity.weeklyActiveMinutes`, FR-ACT-06). Until the settings load, or
/// offline, it's the published default.
final weeklyActiveMinutesProvider = FutureProvider<int>((ref) async {
  try {
    final response = await ref.watch(apiProvider).settings.getSettings();
    for (final setting in response.settings ?? const []) {
      if (setting.key == 'activity.weeklyActiveMinutes' &&
          setting.value is num) {
        return (setting.value! as num).toInt();
      }
    }
  } on Object {
    // Fall through to the default.
  }
  return defaultWeeklyActiveMinutes;
}, retry: (_, _) => null);

/// A tile's figure in its unit's form: hours as "7 h 15 m", whole numbers
/// for counts, kcal, grams, minutes and heart rates, one decimal place for
/// measurements and drinks. The unit to show after it, if any.
({String value, String? unit}) tileFigure(
  AppLocalizations l10n,
  String metric,
  num? value,
  String? unit,
) {
  if (value == null) return (value: StatsFormat.missing, unit: null);
  if (unit == 'h') return (value: hoursAndMinutes(value), unit: null);
  if (unit == 'min/km') {
    return (value: StatsFormat.pace(value), unit: l10n.unitPerKm);
  }
  if (unit == 'km') return (value: StatsFormat.oneDp(value), unit: unit);
  if (metric.startsWith('measurement.')) {
    return (value: StatsFormat.oneDp(value), unit: unit);
  }
  return switch (unit) {
    'steps' ||
    'workouts' ||
    'sessions' ||
    'days' => (value: StatsFormat.whole(value), unit: null),
    'std drinks' => (value: StatsFormat.oneDp(value), unit: l10n.stdDrinks),
    'bpm' => (value: StatsFormat.whole(value), unit: l10n.bpm),
    _ => (value: StatsFormat.whole(value), unit: unit),
  };
}

/// Today's Metrics card (FR-TRD-09): the tiles you chose, three to a row,
/// each with the day's figure and, muted, a measurement's trend or the
/// 7-day average. A measurement opens Show the working for its trend, steps
/// reads Health Connect again, and the rest open their chart.
class MetricsCard extends ConsumerWidget {
  const MetricsCard({
    super.key,
    required this.date,
    required this.metrics,
    required this.refreshingSteps,
    required this.onStepsTap,
    this.showNormal = false,
  });

  /// Shows your normal under each figure that has one (FR-TRD-13), in the
  /// Goals layout.
  final bool showNormal;

  /// The day, as the API writes it.
  final String date;

  /// The tiles, in order.
  final List<String> metrics;

  /// A Health Connect sync is running, so steps may be about to change.
  final bool refreshingSteps;

  /// Reads Health Connect again for a fresh step count.
  final VoidCallback onStepsTap;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // A tile with no source, or ignored, is left off and stays in the
    // layout, back when its data is (FR-MET-03). Unknown states show.
    final states = statesOf(ref, metrics);
    final shownMetrics = [
      for (final m in metrics)
        if (showMetric(states, m)) m,
    ];
    final tiles = _MetricTiles(
      context: context,
      l10n: l10n,
      byMetric: _tilesByMetric(ref),
      names: {
        // Session figures are named by the server, on the tile.
        for (final m in todayMetricCatalog(l10n, const [])) m.metric: m.label,
      },
      normals: _normals(ref),
      goals: _goals(ref),
      on: ApiDate.parse(date),
      weeklyActiveMinutes:
          ref.watch(weeklyActiveMinutesProvider).value ??
          defaultWeeklyActiveMinutes,
      states: states,
      hub: ref.watch(metricHubProvider),
      body: ref.watch(bodyWeightUnitProvider),
      refreshingSteps: refreshingSteps,
      onStepsTap: onStepsTap,
    );

    return Column(
      key: const ValueKey('metricsCard'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _header(context, l10n),
        ..._rows(shownMetrics, tiles.tile),
        if (shownMetrics.isEmpty && metrics.isNotEmpty)
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s4),
            child: Text(
              l10n.todayMetricsNoneComingIn,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ),
      ],
    );
  }

  Map<String?, DayTile> _tilesByMetric(WidgetRef ref) {
    final tiles = ref
        .watch(dayTilesProvider((date: date, metrics: metrics.join(','))))
        .value;
    return {
      for (final tile in tiles?.tiles ?? const <DayTile>[]) tile.metric: tile,
    };
  }

  Map<String, YourNormal> _normals(WidgetRef ref) {
    if (!showNormal) return const {};
    final normalList =
        ref
            .watch(normalsProvider((date: date, metrics: metrics.join(','))))
            .value
            ?.normals ??
        const <MetricNormal>[];
    return {
      for (final normal in normalList.map(yourNormal).nonNulls)
        normal.metric: normal,
    };
  }

  List<GoalProgress> _goals(WidgetRef ref) {
    if (!showNormal) return const <GoalProgress>[];
    return ref.watch(goalsProvider(date)).value?.goals ??
        const <GoalProgress>[];
  }

  Widget _header(BuildContext context, AppLocalizations l10n) => Row(
    children: [
      const SizedBox(width: TokenSpace.s4),
      Expanded(child: SectionLabel(l10n.todayCardMetrics)),
      IconButton(
        key: const ValueKey('editMetrics'),
        tooltip: l10n.todayMetricsEdit,
        visualDensity: VisualDensity.compact,
        icon: const Icon(
          LucideIcons.slidersHorizontal,
          size: 16,
          color: TokenColors.textMuted,
        ),
        onPressed: () => context.push(AppRoutes.editTodayMetrics),
      ),
    ],
  );

  /// The tiles three to a row, the last row padded with gaps.
  static List<Widget> _rows(
    List<String> shownMetrics,
    Widget Function(String metric) tile,
  ) {
    final rows = <Widget>[];
    for (var i = 0; i < shownMetrics.length; i += 3) {
      final row = shownMetrics.skip(i).take(3).toList();
      if (rows.isNotEmpty) rows.add(const SizedBox(height: TokenSpace.s10));
      rows.add(
        IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              for (var j = 0; j < 3; j++) ...[
                if (j > 0) const SizedBox(width: TokenSpace.s10),
                Expanded(
                  child: j < row.length ? tile(row[j]) : const SizedBox(),
                ),
              ],
            ],
          ),
        ),
      );
    }
    return rows;
  }
}

/// Builds the Metrics card's tiles from what the card watched: each tile's
/// figure, its note, where a tap goes, your normal and the (!) badge.
class _MetricTiles {
  const _MetricTiles({
    required this.context,
    required this.l10n,
    required this.byMetric,
    required this.names,
    required this.normals,
    required this.goals,
    required this.on,
    required this.weeklyActiveMinutes,
    required this.states,
    required this.hub,
    required this.body,
    required this.refreshingSteps,
    required this.onStepsTap,
  });

  final BuildContext context;
  final AppLocalizations l10n;
  final Map<String?, DayTile> byMetric;
  final Map<String, String> names;
  final Map<String, YourNormal> normals;
  final List<GoalProgress> goals;
  final DateTime on;
  final int weeklyActiveMinutes;
  final Map<String, MetricStateView>? states;
  final String hub;
  final WeightUnit body;
  final bool refreshingSteps;
  final VoidCallback onStepsTap;

  Widget tile(String metric) {
    final t = byMetric[metric];
    final figure = tileFigure(l10n, metric, t?.value, t?.unit);
    return MetricTile(
      key: ValueKey('tile-$metric'),
      label: names[metric] ?? t?.label ?? metric,
      value: figure.value,
      unit: figure.unit,
      note: _note(metric, t),
      footer: _band(metric, t),
      badge: _badge(metric, t, figure),
      onTap: _onTap(metric, t),
    );
  }

  String? _note(String metric, DayTile? t) {
    final isMeasurement = metric.startsWith('measurement.');
    final trendFigure = isMeasurement && t?.trend != null
        ? StatsFormat.oneDp(t!.trend)
        : null;
    return switch (metric) {
      'activity.steps' when refreshingSteps => l10n.stepsRefreshing,
      _ when trendFigure != null => l10n.trendNote(trendFigure),
      // A count of sessions, of any category or type, by the week.
      _ when t?.average7 != null && t?.unit == 'sessions' =>
        l10n.todayMetricsPerWeek(StatsFormat.oneDp(t!.average7! * 7)),
      // The week's active minutes against the guideline's 150, or
      // the user's own figure (FR-ACT-06).
      'activity.activeMinutes' when t?.average7 != null =>
        l10n.todayMetricsActiveWeek(
          StatsFormat.whole(t!.average7! * 7),
          StatsFormat.whole(weeklyActiveMinutes),
        ),
      _ when !isMeasurement && t?.average7 != null => l10n.todayMetricsAverage(
        tileFigure(l10n, metric, t!.average7, t.unit).value,
      ),
      _ => null,
    };
  }

  VoidCallback? _onTap(String metric, DayTile? t) => switch (metric) {
    'activity.steps' => onStepsTap,
    _ when metric.startsWith('measurement.') =>
      t?.trend == null
          ? null
          : () => showWorking(
              context,
              workingFor(
                metric == 'measurement.weight'
                    ? 'weight.trend'
                    : '$metric.trend',
                on: on,
              ),
            ),
    _ => () => context.push(AppRoutes.trendsMetric(metric)),
  };

  Widget? _band(String metric, DayTile? t) {
    final normal = normals[metric];
    final shown = t?.value?.toDouble();
    if (normal == null || shown == null || refreshingSteps) return null;
    return NormalBand(
      key: ValueKey('normal-$metric'),
      low: normal.low,
      high: normal.high,
      value: shown,
      from: normal.lowest,
      to: normal.highest,
      wrongSide: normalWrongSide(normal, shown, goals),
      semanticsLabel: normalSemantics(l10n, metric, normal, shown),
    );
  }

  /// The (!): late, or a figure outside what's possible (FR-MET-04,
  /// FR-MET-06). The range is in kg where the tile shows lb.
  Widget? _badge(
    String metric,
    DayTile? t,
    ({String value, String? unit}) figure,
  ) {
    final state = states?[metric];
    if (state == null) return null;
    final wrong = !refreshingSteps && state.looksWrong(_inKg(t));
    if (!(state.isLate || wrong)) return null;
    return MetricLateBadge(
      key: ValueKey('late-$metric'),
      size: 18,
      onTap: () => showMetricStateSheet(
        context,
        state,
        hub: hub,
        wrongValue: wrong ? t?.value : null,
        wrongFigure: wrong ? [figure.value, ?figure.unit].join(' ') : null,
      ),
    );
  }

  /// The tile's figure in kg where the tile shows lb, as the state's range is.
  num? _inKg(DayTile? t) {
    final value = t?.value;
    if (value == null) return null;
    final unit = t?.unit;
    final inLb =
        unit != null && unit == BodyUnits.unit('kg', body) && unit != 'kg';
    final scale = inLb ? BodyUnits.value(1, 'kg', body) ?? 1 : 1;
    return value / scale;
  }
}
