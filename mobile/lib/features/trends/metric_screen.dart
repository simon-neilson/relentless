import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart' hide TextDirection;
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../core/clock.dart';
import '../../ui/goal_chart.dart';
import '../../ui/legend_chip.dart';
import '../../ui/metric_tile.dart';
import '../../ui/motion.dart';
import '../../ui/screen_background.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../health_connect/sync/refresh_steps.dart';
import '../stats/metric_states.dart';
import '../stats/show_working.dart';
import '../stats/stats_format.dart';
import '../today/metric_tiles.dart';
import '../today/today_data.dart';
import '../train/session_kinds_providers.dart';
import 'readings_card.dart';
import 'trends_data.dart';
import 'trends_screen.dart';
import '../../ui/slow_load_note.dart';

/// One metric over the chosen period (FR-TRD-02): its daily values with the
/// trend, how much of the period has data (FR-TRD-03), and its lows and highs
/// (FR-TRD-04). Counts such as workouts and drinking days also show how often
/// per week.
class MetricScreen extends ConsumerWidget {
  const MetricScreen({super.key, required this.metric});

  final String metric;

  /// Metrics counted per day, shown as "how often" (FR-TRD-02). Session
  /// counts and days are too, whatever their names (FR-TRN-44).
  static const _counts = {
    'alcohol.days',
    'meals.breakfast',
    'meals.lunch',
    'meals.dinner',
  };

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final range = ref.watch(trendRangeProvider);
    final query = (metric: metric, window: range.window);
    final trend = ref.watch(metricTrendProvider(query));
    final sessions = ref.watch(sessionCatalogProvider).value;
    final known = {
      for (final (m, label, _) in chartMetrics(l10n, sessions: sessions))
        m: label,
    };
    final title = trend.value?.label ?? known[metric] ?? metric;
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          title: Text(title, style: TokenText.title),
          actions: [
            if (metric == 'activity.steps' && canRefreshSteps(ref))
              const _RefreshSteps(),
          ],
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            const PeriodPicker(),
            _MetricSource(metric: metric, labels: known),
            const SizedBox(height: TokenLayout.cardGap),
            ...switch (trend) {
              AsyncData(:final value) => _content(context, ref, l10n, value),
              AsyncError(:final error) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(metricTrendProvider(query)),
                  child: Text(l10n.tryAgain),
                ),
              ],
              _ => [const LoadingCentre()],
            },
          ],
        ),
      ),
    );
  }

  /// How often a week, for counts such as workouts and drinking days; null
  /// for any other metric.
  AsyncValue<StatResponse>? _perWeek(WidgetRef ref, String window) =>
      _counts.contains(metric) ||
          isSessionCount(ref.watch(sessionCatalogProvider).value, metric)
      ? ref.watch(
          metricStatProvider((
            metric: metric,
            window: window,
            aggregation: 'perWeek',
          )),
        )
      : null;

  List<Widget> _content(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    TrendResponse t,
  ) {
    if (!(t.available)) return [_notAvailable(l10n)];
    final isMeasurement = metric.startsWith('measurement.');
    final smoothed = isSmoothed(metric);
    final range = ref.watch(trendRangeProvider);
    final perWeek = _perWeek(ref, range.window);
    return [
      _MetricChart(
        key: ValueKey('metricChart-$metric-${range.window}'),
        trend: t,
        metric: metric,
        // Readings and their smoothed line draw as a line, not as bars.
        bars: !isMeasurement && !smoothed,
        // The chart draws in the first time it's opened for a period.
        reveal: Entrances.firstTime('metric-$metric-${range.window}'),
      ),
      const SizedBox(height: TokenLayout.cardGap),
      // The figures themselves beside the trend (Simon, 5 Dec 2026).
      ReadingsCard(trend: t, readings: isMeasurement || smoothed),
      const SizedBox(height: TokenLayout.cardGap),
      _tiles(context, l10n, t, perWeek, range.window),
    ];
  }

  static Widget _notAvailable(AppLocalizations l10n) => GlassCard(
    child: Row(
      children: [
        const Icon(LucideIcons.info, color: TokenColors.accentLight),
        const SizedBox(width: TokenSpace.s10),
        Expanded(child: Text(l10n.metricNotAvailable, style: TokenText.bodyS)),
      ],
    ),
  );

  Widget _tiles(
    BuildContext context,
    AppLocalizations l10n,
    TrendResponse t,
    AsyncValue<StatResponse>? perWeek,
    String window,
  ) {
    final unit = t.unit;
    final isMeasurement = metric.startsWith('measurement.');
    final smoothed = isSmoothed(metric);
    final series = t.series;
    final lastDate = series.isEmpty ? null : DateTime.parse(series.last.date!);
    final (:lowest, :highest) = lowestAndHighest(t);
    return GridView.count(
      crossAxisCount: 2,
      shrinkWrap: true,
      physics: const NeverScrollableScrollPhysics(),
      mainAxisSpacing: TokenSpace.s10,
      crossAxisSpacing: TokenSpace.s10,
      childAspectRatio: 1.7,
      children: [
        MetricTile(
          label: smoothed ? l10n.metricLatestSmoothed : l10n.metricLatestTrend,
          value: StatsFormat.inUnit(t.latest, unit),
          unit: unit,
          note: _confidenceNote(l10n, t.confidence),
          onTap: (isMeasurement || smoothed) && t.latest != null
              ? () => showWorking(
                  context,
                  workingFor(smoothed ? metric : '$metric.trend', on: lastDate),
                )
              : null,
        ),
        MetricTile(
          label: l10n.metricChange,
          value: StatsFormat.change(t.change),
          unit: unit,
          note: t.slopePerWeek == null
              ? null
              : l10n.perWeekNote(StatsFormat.change(t.slopePerWeek, places: 2)),
        ),
        MetricTile(
          label: l10n.metricLowest,
          value: StatsFormat.inUnit(lowest, unit),
          unit: unit,
        ),
        MetricTile(
          label: l10n.metricHighest,
          value: StatsFormat.inUnit(highest, unit),
          unit: unit,
        ),
        if (perWeek != null)
          MetricTile(
            label: l10n.metricPerWeek,
            value: StatsFormat.oneDp(perWeek.value?.value),
            onTap: perWeek.value?.value == null
                ? null
                : () => showWorking(context, (
                    figure: 'aggregate',
                    date: null,
                    metric: metric,
                    window: window,
                    aggregation: 'perWeek',
                  )),
          ),
      ],
    );
  }
}

/// The Lowest and Highest tiles' figures: of the days' own figures, the bars
/// and dots the chart draws and marks as a new low or high, so the highest
/// bar is the Highest. With no day's figure in the window, the trend's.
({double? lowest, double? highest}) lowestAndHighest(TrendResponse t) {
  final figures = [
    for (final p in t.series)
      if (p.value case final value?) value.toDouble(),
  ];
  if (figures.isEmpty) {
    return (lowest: t.lowest?.toDouble(), highest: t.highest?.toDouble());
  }
  return (
    lowest: figures.reduce((a, b) => a < b ? a : b),
    highest: figures.reduce((a, b) => a > b ? a : b),
  );
}

/// The metric's chart with its headline: the latest trend, or the day
/// being scrubbed while a finger is on the chart (FR-TRD-14).
class _MetricChart extends ConsumerStatefulWidget {
  const _MetricChart({
    super.key,
    required this.trend,
    required this.metric,
    required this.bars,
    required this.reveal,
  });

  final TrendResponse trend;
  final String metric;
  final bool bars;
  final bool reveal;

  @override
  ConsumerState<_MetricChart> createState() => _MetricChartState();
}

class _MetricChartState extends ConsumerState<_MetricChart> {
  ChartPoint? _scrubbed;

  /// Your normal behind the line, from the legend (FR-TRD-13).
  bool _showNormal = true;

  static final _day = DateFormat('d MMM', 'en_AU');

  /// Whole numbers from 100 up, one decimal place below.
  static String _figure(double v) =>
      v.abs() >= 100 ? StatsFormat.whole(v) : StatsFormat.oneDp(v);

  static List<ChartPoint> _points(TrendResponse t) => [
    for (final p in t.series)
      if (DateTime.tryParse(p.date ?? '') case final date?)
        ChartPoint(
          date: date,
          value: p.value?.toDouble(),
          trend: p.trend?.toDouble(),
          newLow: p.newLow,
          newHigh: p.newHigh,
        ),
  ];

  // Everything else's charts have your normal (FR-GOAL-15, FR-TRD-13).
  YourNormal? _normal() {
    return ref
        .watch(
          normalsProvider((
            date: apiDate(
              todayAt(
                ref.watch(clockProvider)(),
                ref.watch(cutoffHourProvider).value ?? 3,
              ),
            ),
            metrics: widget.metric,
          )),
        )
        .value
        ?.normals
        .map(yourNormal)
        .nonNulls
        .firstOrNull;
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final t = widget.trend;
    final unit = t.unit;
    final points = _points(t);
    final normal = _normal();
    final scrubbed = _scrubbed;
    final headline = scrubbed == null
        ? StatsFormat.inUnit(t.latest, unit)
        : _figure(scrubbed.shown!);
    // A finger on a day with a reading and a trend shows both.
    final both =
        !widget.bars && scrubbed?.value != null && scrubbed?.trend != null;
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (both)
            _ReadingAndTrend(
              reading: _figure(scrubbed!.value!),
              trend: _figure(scrubbed.trend!),
              unit: unit,
              day: _day.format(scrubbed.date),
            )
          else
            _Headline(
              figure: headline,
              unit: unit,
              caption: scrubbed == null
                  ? (isSmoothed(widget.metric)
                        ? l10n.metricLatestSmoothed
                        : l10n.metricLatestTrend)
                  : _day.format(scrubbed.date),
            ),
          const SizedBox(height: TokenSpace.s12),
          // INTEGRATION(stats): the last period as the comparison series
          // (FR-TRD-14).
          GoalChart(
            points: points,
            // Blue, so the white readings read apart from it.
            colour: TokenColors.accentLight,
            normal: _showNormal && normal != null
                ? (low: normal.low, high: normal.high)
                : null,
            bars: widget.bars,
            reveal: widget.reveal,
            format: _figure,
            formatDate: _day.format,
            labels: GoalChartLabels(
              newLow: l10n.chartNewLow,
              newHigh: l10n.chartNewHigh,
              readingAndTrend: l10n.chartReadingAndTrend,
            ),
            semanticsLabel: l10n.metricChartSemantics(
              t.label ?? widget.metric,
              StatsFormat.inUnit(t.latest, unit),
              StatsFormat.change(t.change),
            ),
            onScrub: (p) => setState(() => _scrubbed = p),
          ),
          ..._footer(l10n, t, normal),
        ],
      ),
    );
  }

  /// Under the chart: its key, your normal, and how much of the period has
  /// data.
  List<Widget> _footer(
    AppLocalizations l10n,
    TrendResponse t,
    YourNormal? normal,
  ) => [
    const SizedBox(height: TokenSpace.s8),
    ChartKey(
      first: widget.bars ? l10n.metricKeyEachDay : l10n.metricKeyReadings,
      bars: widget.bars,
      trend: l10n.metricKeyTrend,
      trendColour: TokenColors.accentLight,
    ),
    if (normal != null) ...[
      const SizedBox(height: TokenSpace.s8),
      LegendChip(
        key: const ValueKey('metricNormalLegend'),
        label: l10n.metricNormalLegend(
          _figure(normal.low),
          _figure(normal.high),
        ),
        style: LineStyle(
          color: TokenColors.accentLight.withValues(alpha: 0.35),
          width: 8,
        ),
        on: _showNormal,
        onChanged: (on) => setState(() => _showNormal = on),
      ),
    ],
    const SizedBox(height: TokenSpace.s8),
    if (isSmoothed(widget.metric)) ...[
      Text(
        l10n.metricSmoothedExplained,
        key: const ValueKey('metricSmoothedExplained'),
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
      const SizedBox(height: TokenSpace.s4),
    ],
    Text(
      l10n.metricCoverage(StatsFormat.percent(t.coverage), t.daysUsed),
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
  ];
}

/// The headline while a finger is on a day with a reading and a trend: the
/// reading large, the trend beside it, and the day.
class _ReadingAndTrend extends StatelessWidget {
  const _ReadingAndTrend({
    required this.reading,
    required this.trend,
    required this.unit,
    required this.day,
  });

  final String reading;
  final String trend;
  final String? unit;
  final String day;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final unit = this.unit ?? '';
    Widget figure(String label, String value, TextStyle style, Key key) =>
        Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(label.toUpperCase(), style: muted),
            Text.rich(
              TextSpan(
                text: value,
                style: style,
                children: [
                  if (unit.isNotEmpty) TextSpan(text: ' $unit', style: muted),
                ],
              ),
              key: key,
            ),
          ],
        );
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        figure(
          l10n.metricReading,
          reading,
          TokenText.displayL,
          const ValueKey('metricHeadline'),
        ),
        const SizedBox(width: TokenSpace.s18),
        figure(
          l10n.metricTrendOnDay,
          trend,
          TokenText.displayM.copyWith(color: TokenColors.accentLight),
          const ValueKey('metricHeadlineTrend'),
        ),
        const Spacer(),
        Text(day, style: muted),
      ],
    );
  }
}

/// What the chart's marks are: the readings' rings (or each day's bars)
/// and the trend's line.
class ChartKey extends StatelessWidget {
  const ChartKey({
    super.key,
    required this.first,
    required this.bars,
    required this.trend,
    required this.trendColour,
  });

  final String first;
  final bool bars;
  final String trend;
  final Color trendColour;

  @override
  Widget build(BuildContext context) {
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return Wrap(
      key: const ValueKey('metricChartKey'),
      spacing: TokenSpace.s16,
      runSpacing: TokenSpace.s4,
      children: [
        Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: bars ? 8 : 9,
              height: bars ? 12 : 9,
              decoration: BoxDecoration(
                color: bars
                    ? TokenColors.accentLight.withValues(alpha: 0.45)
                    : TokenColors.bgBase,
                shape: bars ? BoxShape.rectangle : BoxShape.circle,
                border: bars
                    ? null
                    : Border.all(color: TokenColors.textPrimary, width: 1.4),
              ),
            ),
            const SizedBox(width: TokenSpace.s4),
            Text(first, style: muted),
          ],
        ),
        Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 18,
              height: 3,
              decoration: BoxDecoration(
                color: trendColour,
                borderRadius: BorderRadius.circular(2),
              ),
            ),
            const SizedBox(width: TokenSpace.s4),
            Text(trend, style: muted),
          ],
        ),
      ],
    );
  }
}

/// The chart's headline: the figure, its unit, and what it is (the latest,
/// or the day being scrubbed).
class _Headline extends StatelessWidget {
  const _Headline({
    required this.figure,
    required this.unit,
    required this.caption,
  });

  final String figure;
  final String? unit;
  final String caption;

  @override
  Widget build(BuildContext context) {
    final unit = this.unit;
    return Row(
      crossAxisAlignment: CrossAxisAlignment.baseline,
      textBaseline: TextBaseline.alphabetic,
      children: [
        Text(
          figure,
          key: const ValueKey('metricHeadline'),
          style: TokenText.displayL,
        ),
        if (unit != null && unit.isNotEmpty) ...[
          const SizedBox(width: TokenSpace.s4),
          Text(
            unit,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
        const Spacer(),
        Text(
          caption,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );
  }
}

/// Whether [metric] is a smoothed line through readings, such as the weight
/// trend or a measurement's trend, rather than the readings themselves.
bool isSmoothed(String metric) =>
    metric == 'weight.trend' ||
    (metric.startsWith('measurement.') && metric.endsWith('.trend'));

/// A few words under the latest trend while few readings stand behind it
/// (FR-COACH-13): used, and said to be early. Nothing once it's firm.
String? _confidenceNote(AppLocalizations l10n, FigureConfidence? confidence) {
  final readings = confidence?.readings ?? 0;
  return switch (confidence?.tier) {
    FigureConfidenceTier.few => l10n.trendFewReadings(readings),
    FigureConfidenceTier.early => l10n.trendEarlyRead(readings),
    _ => null,
  };
}

/// Where the metric's figures come from (Simon, 5 Dec 2026; FR-MET-01): the
/// watch, scales or app that sent the newest, your own logging, or the
/// figures it's worked out from, with the (!) when it's late (FR-MET-04).
class _MetricSource extends ConsumerWidget {
  const _MetricSource({required this.metric, required this.labels});

  final String metric;
  final Map<String, String> labels;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final view = statesOf(ref, [metric])?[metric];
    if (view == null) return const SizedBox.shrink();
    final hub = ref.watch(metricHubProvider);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final calculated = (view.from).isNotEmpty;
    return Padding(
      key: const ValueKey('metricSource'),
      padding: const EdgeInsets.only(top: TokenSpace.s10),
      child: Row(
        children: [
          Icon(
            calculated
                ? LucideIcons.calculator
                : (view.types).isNotEmpty
                ? LucideIcons.watch
                : LucideIcons.pencil,
            size: 16,
            color: TokenColors.textMuted,
          ),
          const SizedBox(width: TokenSpace.s8),
          Expanded(
            child: Text(
              view.isLate
                  ? metricLateLine(l10n, view, hub: hub)
                  : view.shown
                  ? metricSourceLine(l10n, view, hub: hub, labels: labels)
                  : metricNoSourceLine(l10n, view, hub: hub),
              style: muted,
            ),
          ),
          if (view.isLate) ...[
            const SizedBox(width: TokenSpace.s8),
            MetricLateBadge(
              key: const ValueKey('metricLate'),
              onTap: () => showMetricStateSheet(context, view, hub: hub),
            ),
          ],
        ],
      ),
    );
  }
}

/// Reads Health Connect again for today's steps (FR-TRD-09), off while a
/// sync is running.
class _RefreshSteps extends ConsumerWidget {
  const _RefreshSteps();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final running = ref.watch(healthSyncProvider.select((s) => s.running));
    return IconButton(
      key: const ValueKey('refreshSteps'),
      tooltip: AppLocalizations.of(context).stepsRefresh,
      icon: const Icon(LucideIcons.refreshCw),
      onPressed: running ? null : () => refreshSteps(context, ref),
    );
  }
}
