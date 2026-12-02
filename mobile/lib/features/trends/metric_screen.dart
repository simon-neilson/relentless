import 'dart:math' as math;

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
import '../../ui/metric_tile.dart';
import '../../ui/screen_background.dart';
import '../stats/show_working.dart';
import '../stats/stats_format.dart';
import '../train/session_kinds_providers.dart';
import 'trends_data.dart';
import 'trends_screen.dart';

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
              _ => [const Center(child: CircularProgressIndicator())],
            },
          ],
        ),
      ),
    );
  }

  List<Widget> _content(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    TrendResponse t,
  ) {
    if (!(t.available ?? true)) {
      return [
        GlassCard(
          child: Row(
            children: [
              const Icon(LucideIcons.info, color: TokenColors.accentLight),
              const SizedBox(width: TokenSpace.s10),
              Expanded(
                child: Text(l10n.metricNotAvailable, style: TokenText.bodyS),
              ),
            ],
          ),
        ),
      ];
    }
    final unit = t.unit;
    final series = t.series ?? const <TrendPoint>[];
    final isMeasurement = metric.startsWith('measurement.');
    final range = ref.watch(trendRangeProvider);
    final perWeek =
        _counts.contains(metric) ||
            isSessionCount(ref.watch(sessionCatalogProvider).value, metric)
        ? ref.watch(
            metricStatProvider((
              metric: metric,
              window: range.window,
              aggregation: 'perWeek',
            )),
          )
        : null;
    final lastDate = series.isEmpty ? null : DateTime.parse(series.last.date!);
    return [
      GlassCard(
        hero: true,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Semantics(
              label: l10n.metricChartSemantics(
                t.label ?? metric,
                StatsFormat.inUnit(t.latest, unit),
                StatsFormat.change(t.change),
              ),
              image: true,
              excludeSemantics: true,
              child: SizedBox(
                height: 200,
                child: CustomPaint(
                  size: Size.infinite,
                  painter: MetricPainter(series: series, bars: !isMeasurement),
                ),
              ),
            ),
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.metricCoverage(
                StatsFormat.percent(t.coverage),
                t.daysUsed ?? 0,
              ),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
      ),
      const SizedBox(height: TokenLayout.cardGap),
      GridView.count(
        crossAxisCount: 2,
        shrinkWrap: true,
        physics: const NeverScrollableScrollPhysics(),
        mainAxisSpacing: TokenSpace.s10,
        crossAxisSpacing: TokenSpace.s10,
        childAspectRatio: 1.7,
        children: [
          MetricTile(
            label: l10n.metricLatestTrend,
            value: StatsFormat.inUnit(t.latest, unit),
            unit: unit,
            onTap: isMeasurement && t.latest != null
                ? () => showWorking(
                    context,
                    workingFor('$metric.trend', on: lastDate),
                  )
                : null,
          ),
          MetricTile(
            label: l10n.metricChange,
            value: StatsFormat.change(t.change),
            unit: unit,
            note: t.slopePerWeek == null
                ? null
                : l10n.perWeekNote(
                    StatsFormat.change(t.slopePerWeek, places: 2),
                  ),
          ),
          MetricTile(
            label: l10n.metricLowest,
            value: StatsFormat.inUnit(t.lowest, unit),
            unit: unit,
          ),
          MetricTile(
            label: l10n.metricHighest,
            value: StatsFormat.inUnit(t.highest, unit),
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
                      window: range.window,
                      aggregation: 'perWeek',
                    )),
            ),
        ],
      ),
    ];
  }
}

/// The metric's daily values, as points for measurements and bars for daily
/// amounts, with the trend line over them. New lows and highs are ringed.
class MetricPainter extends CustomPainter {
  MetricPainter({required this.series, required this.bars});

  final List<TrendPoint> series;
  final bool bars;

  @override
  void paint(Canvas canvas, Size size) {
    if (series.isEmpty) return;
    const left = 36.0;
    const bottom = 20.0;
    final plot = Rect.fromLTRB(left, 8, size.width, size.height - bottom);
    final values = [
      for (final p in series) ...[?p.value, ?p.trend],
      if (bars) 0,
    ];
    if (values.isEmpty) return;
    var low = values.reduce(math.min).toDouble();
    var high = values.reduce(math.max).toDouble();
    if (high == low) {
      high += 1;
      low -= bars ? 0 : 1;
    }
    final n = series.length;
    double x(int i) =>
        n == 1 ? plot.center.dx : plot.left + plot.width * i / (n - 1);
    double y(num v) => plot.bottom - (v - low) / (high - low) * plot.height;

    final grid = Paint()..color = TokenColors.chartGrid;
    for (final v in [low, (low + high) / 2, high]) {
      canvas.drawLine(Offset(plot.left, y(v)), Offset(plot.right, y(v)), grid);
      _label(
        canvas,
        StatsFormat.oneDp(v),
        Offset(plot.left - 4, y(v)),
        right: true,
      );
    }

    final barWidth = math.max(1.5, plot.width / n * 0.6);
    for (var i = 0; i < n; i++) {
      final v = series[i].value;
      if (v == null) continue;
      if (bars) {
        canvas.drawRRect(
          RRect.fromRectAndRadius(
            Rect.fromPoints(
              Offset(x(i) - barWidth / 2, y(v)),
              Offset(x(i) + barWidth / 2, y(0)),
            ),
            const Radius.circular(1),
          ),
          Paint()..color = TokenColors.accentLight.withValues(alpha: 0.45),
        );
      } else {
        canvas.drawCircle(
          Offset(x(i), y(v)),
          2,
          Paint()..color = TokenColors.chartWeight.withValues(alpha: 0.6),
        );
      }
      if ((series[i].newLow ?? false) || (series[i].newHigh ?? false)) {
        canvas.drawCircle(
          Offset(x(i), y(v)),
          4.5,
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 1.2
            ..color = (series[i].newLow ?? false)
                ? TokenColors.accentLight
                : TokenColors.statusWarning,
        );
      }
    }
    final path = Path();
    var open = false;
    for (var i = 0; i < n; i++) {
      final t = series[i].trend;
      if (t == null) {
        open = false;
        continue;
      }
      open ? path.lineTo(x(i), y(t)) : path.moveTo(x(i), y(t));
      open = true;
    }
    canvas.drawPath(
      path,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.5
        ..strokeJoin = StrokeJoin.round
        ..color = TokenColors.chartWeight,
    );

    final format = DateFormat('d MMM', 'en_AU');
    _label(
      canvas,
      format.format(DateTime.parse(series.first.date!)),
      Offset(plot.left, size.height - 6),
    );
    _label(
      canvas,
      format.format(DateTime.parse(series.last.date!)),
      Offset(plot.right, size.height - 6),
      right: true,
    );
  }

  static void _label(
    Canvas canvas,
    String text,
    Offset at, {
    bool right = false,
  }) {
    final painter = TextPainter(
      text: TextSpan(
        text: text,
        style: TokenText.caption.copyWith(
          fontSize: 10,
          color: TokenColors.textMuted,
        ),
      ),
      textDirection: TextDirection.ltr,
    )..layout();
    painter.paint(
      canvas,
      Offset(right ? at.dx - painter.width : at.dx, at.dy - painter.height / 2),
    );
  }

  @override
  bool shouldRepaint(MetricPainter old) =>
      old.series != series || old.bars != bars;
}
