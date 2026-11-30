import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../log/day_data.dart';
import '../stats/stats_format.dart';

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
/// entry is saved, edited, deleted or undone anywhere in the app.
final bodyEnergyProvider = FutureProvider.autoDispose
    .family<ChartResponse, String>((ref, window) {
      ref.watch(entriesChangedProvider);
      return ref.watch(apiProvider).stats.getTrendsBodyEnergy(window: window);
    }, retry: (_, _) => null);

/// A metric's trend for a window (FR-TRD-02). Reloads with every change to
/// entries.
final metricTrendProvider = FutureProvider.autoDispose
    .family<TrendResponse, ({String metric, String window})>((ref, query) {
      ref.watch(entriesChangedProvider);
      return ref
          .watch(apiProvider)
          .stats
          .getTrends(metric: query.metric, window: query.window);
    }, retry: (_, _) => null);

/// One figure for a metric, such as workouts per week. Reloads with every
/// change to entries.
final metricStatProvider = FutureProvider.autoDispose
    .family<StatResponse, ({String metric, String window, String aggregation})>(
      (ref, query) {
        ref.watch(entriesChangedProvider);
        return ref
            .watch(apiProvider)
            .stats
            .getStats(
              metric: query.metric,
              window: query.window,
              aggregation: query.aggregation,
            );
      },
      retry: (_, _) => null,
    );

/// The measurement types, for charting any of them (FR-TRD-02).
final measurementTypesProvider =
    FutureProvider.autoDispose<List<MeasurementTypeView>>((ref) async {
      final response = await ref
          .watch(apiProvider)
          .measurementTypes
          .getMeasurementTypes();
      return response.types ?? const [];
    }, retry: (_, _) => null);
