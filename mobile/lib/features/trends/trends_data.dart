import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../core/view_cache.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../health_connect/sync/device_data_changed.dart';
import '../log/day_data.dart';
import '../stats/body_units.dart';
import '../train/weight_units.dart';
import '../stats/stats_format.dart';
import '../today/goals_data.dart';

/// The chart periods (FR-TRD-02): 7, 30, 90 and 365 days, all time, or custom.
enum TrendPeriod { days7, days30, days90, year, all, custom }

/// A period, with the dates of a custom one.
typedef TrendRange = ({TrendPeriod period, DateTime? from, DateTime? to});

extension TrendRangeWindow on TrendRange {
  /// The window as the stats API takes it.
  String get window => switch (period) {
    TrendPeriod.days7 => 'last:7',
    TrendPeriod.days30 => 'last:30',
    TrendPeriod.days90 => 'last:90',
    TrendPeriod.year => 'last:365',
    TrendPeriod.all => 'all',
    TrendPeriod.custom => 'range:${ApiDate.of(from!)}..${ApiDate.of(to!)}',
  };
}

String periodLabel(AppLocalizations l10n, TrendPeriod period) =>
    switch (period) {
      TrendPeriod.days7 => l10n.period7d,
      TrendPeriod.days30 => l10n.period30d,
      TrendPeriod.days90 => l10n.period90d,
      TrendPeriod.year => l10n.period1y,
      TrendPeriod.all => l10n.periodAll,
      TrendPeriod.custom => l10n.periodCustom,
    };

/// The period every chart on Trends shows. All time by default, like the old
/// sheet's chart.
class TrendRangeNotifier extends Notifier<TrendRange> {
  @override
  TrendRange build() => (period: TrendPeriod.all, from: null, to: null);

  void choose(TrendPeriod period) =>
      state = (period: period, from: null, to: null);

  void custom(DateTime from, DateTime to) =>
      state = (period: TrendPeriod.custom, from: from, to: to);
}

final trendRangeProvider = NotifierProvider<TrendRangeNotifier, TrendRange>(
  TrendRangeNotifier.new,
);

/// The body and energy chart for a window (FR-TRD-05). Reloads when an
/// entry is saved, edited, deleted or undone anywhere in the app, and when a
/// sync brings in device data.
///
/// Trends open on the copies kept on the phone, then refresh (NFR-UX-04).
final bodyEnergyProvider = StreamProvider.autoDispose
    .family<ChartResponse, String>((ref, window) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider)
        // Target lines come from your goals.
        ..watch(goalsChangedProvider);
      final stats = ref.watch(apiProvider).stats;
      final body = ref.watch(bodyWeightUnitProvider);
      return cachedThenFresh(
        ref,
        'trends.bodyEnergy.$window',
        fetch: () => stats.getTrendsBodyEnergy(window: window),
        encode: (value) => value.toJson(),
        decode: (json) => ChartResponse.fromJson(_map(json)),
      ).map((chart) => bodyEnergyIn(chart, body));
    }, retry: (_, _) => null);

Map<String, Object?> _map(Object? json) => (json! as Map).cast();

/// The body and energy chart with its weights in [body]'s unit (FR-MEAS-02).
ChartResponse bodyEnergyIn(ChartResponse chart, WeightUnit body) =>
    body == WeightUnit.kg
    ? chart
    : ChartResponse.fromJson(
        BodyUnits.convert(
            chart.toJson(),
            body,
            lists: {
              'days': {'weight', 'weightTrend'},
            },
            objects: {
              'summary': {'weightChange', 'weightTrend'},
            },
          )
          ..['targets'] = [
            for (final t in chart.targets ?? const <TargetView>[])
              t.unit == 'kg'
                  ? BodyUnits.convert(t.toJson(), body, fields: {'value'})
                  : t.toJson(),
          ],
      );

/// A metric's trend in [body]'s unit, when it's in kg (FR-MEAS-02).
TrendResponse trendIn(TrendResponse trend, WeightUnit body) =>
    body == WeightUnit.kg || trend.unit != 'kg'
    ? trend
    : TrendResponse.fromJson(
        BodyUnits.convert(
          trend.toJson(),
          body,
          fields: {'latest', 'change', 'slopePerWeek', 'lowest', 'highest'},
          lists: {
            'series': {'value', 'trend'},
          },
        ),
      );

/// A metric's trend for a window (FR-TRD-02). Reloads with every change to
/// entries, and after a sync.
final metricTrendProvider = StreamProvider.autoDispose
    .family<TrendResponse, ({String metric, String window})>((ref, query) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider)
        // Target lines come from your goals.
        ..watch(goalsChangedProvider);
      final stats = ref.watch(apiProvider).stats;
      final body = ref.watch(bodyWeightUnitProvider);
      return cachedThenFresh(
        ref,
        'trends.trend.${query.metric}.${query.window}',
        fetch: () =>
            stats.getTrends(metric: query.metric, window: query.window),
        encode: (value) => value.toJson(),
        decode: (json) => TrendResponse.fromJson(_map(json)),
      ).map((trend) => trendIn(trend, body));
    }, retry: (_, _) => null);

/// One figure for a metric, such as workouts per week. Reloads with every
/// change to entries, and after a sync.
final metricStatProvider = StreamProvider.autoDispose
    .family<StatResponse, ({String metric, String window, String aggregation})>(
      (ref, query) {
        ref
          ..watch(entriesChangedProvider)
          ..watch(deviceDataChangedProvider);
        final stats = ref.watch(apiProvider).stats;
        return cachedThenFresh(
          ref,
          'trends.stat.${query.metric}.${query.window}.${query.aggregation}',
          fetch: () => stats.getStats(
            metric: query.metric,
            window: query.window,
            aggregation: query.aggregation,
          ),
          encode: (value) => value.toJson(),
          decode: (json) => StatResponse.fromJson(_map(json)),
        );
      },
      retry: (_, _) => null,
    );

/// The measurement types, for charting any of them (FR-TRD-02).
final measurementTypesProvider =
    StreamProvider.autoDispose<List<MeasurementTypeView>>((ref) {
      final types = ref.watch(apiProvider).measurementTypes;
      return cachedThenFresh(
        ref,
        'trends.measurementTypes',
        fetch: () async =>
            (await types.getMeasurementTypes()).types ?? const [],
        encode: (value) => [for (final type in value) type.toJson()],
        decode: (json) => [
          for (final type in json! as List)
            MeasurementTypeView.fromJson(_map(type)),
        ],
      );
    }, retry: (_, _) => null);

/// Which of [metrics] have data in a window, so Trends lists only those.
/// The metrics are joined with commas, so the key compares by value.
final metricsWithDataProvider = StreamProvider.autoDispose
    .family<Map<String, int>, ({String metrics, String window})>((ref, query) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider);
      final stats = ref.watch(apiProvider).stats;
      return cachedThenFresh(
        ref,
        'trends.withData.${query.metrics}.${query.window}',
        fetch: () async {
          final response = await stats.getTrendsWithData(
            metrics: query.metrics.split(','),
            window: query.window,
          );
          return {
            for (final m in response.metrics ?? const <MetricDays>[])
              if (m.metric != null) m.metric!: m.days ?? 0,
          };
        },
        encode: (value) => value,
        decode: (json) => (json! as Map).cast<String, int>(),
      );
    }, retry: (_, _) => null);

/// The estimates worked out from measurements, with each one's latest value
/// or what's missing (FR-MEAS-06). Reloads with every change to entries.
final estimatesProvider = StreamProvider.autoDispose<EstimatesResponse>((ref) {
  ref
    ..watch(entriesChangedProvider)
    ..watch(deviceDataChangedProvider);
  final stats = ref.watch(apiProvider).stats;
  return cachedThenFresh(
    ref,
    'trends.estimates',
    fetch: stats.getTrendsEstimates,
    encode: (value) => value.toJson(),
    decode: (json) => EstimatesResponse.fromJson(_map(json)),
  );
}, retry: (_, _) => null);

/// One estimate over a window (FR-MEAS-07, FR-MEAS-08).
final estimateProvider = StreamProvider.autoDispose
    .family<EstimateResponse, ({String key, String window})>((ref, query) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider);
      final stats = ref.watch(apiProvider).stats;
      return cachedThenFresh(
        ref,
        'trends.estimate.${query.key}.${query.window}',
        fetch: () =>
            stats.getTrendsEstimatesByKey(key: query.key, window: query.window),
        encode: (value) => value.toJson(),
        decode: (json) => EstimateResponse.fromJson(_map(json)),
      );
    }, retry: (_, _) => null);
