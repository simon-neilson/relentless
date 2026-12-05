import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_text.dart';
import '../../ui/legend_chip.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import '../../ui/session_icons.dart';
import '../auth/demo_account.dart';
import '../goals/goal_cards.dart';
import '../goals/past_goals.dart';
import '../goals/week_strip.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../log/log_features.dart';
import '../shell/tab_page.dart';
import '../stats/balance_words.dart';
import '../stats/body_units.dart';
import '../stats/metric_states.dart';
import '../stats/show_working.dart';
import '../stats/stats_format.dart';
import '../train/session_kinds_providers.dart';
import 'body_energy_chart.dart';
import 'goals_section.dart';
import 'gym_attendance.dart';
import 'trends_data.dart';

/// Trends (SPEC §7.4, FR-TRD-02 to FR-TRD-05): the body and energy chart first,
/// with its headline figures, each showing its working, then the other charts.
///
/// [asGoals] makes it the Goals tab of the Goals layout (FR-GOAL-15, D51):
/// your goals first, with a way to set them when there are none, then every
/// other chart under Everything else.
class TrendsScreen extends ConsumerStatefulWidget {
  const TrendsScreen({super.key, this.asGoals = false});

  final bool asGoals;

  @override
  ConsumerState<TrendsScreen> createState() => _TrendsScreenState();
}

class _TrendsScreenState extends ConsumerState<TrendsScreen> {
  // Weight and its goal first; the other lines are a tap away on the legend
  // (FR-TRD-05; app review, recommendation 16).
  final _lines = {ChartLine.weight};

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final range = ref.watch(trendRangeProvider);
    final chart = ref.watch(bodyEnergyProvider(range.window));
    final syncing = ref.watch(healthSyncProvider.select((s) => s.running));
    return RefreshIndicator(
      onRefresh: () async {
        ref.invalidate(bodyEnergyProvider(range.window));
        await ref.read(bodyEnergyProvider(range.window).future);
      },
      child: TabPage(
        title: widget.asGoals ? l10n.tabGoals : l10n.tabTrends,
        children: [
          if (widget.asGoals) ...[
            if (GoalsSection.goalsOf(ref) case final goals?) ...[
              const GoalWeekStrip(),
              GoalCards(goals: goals),
            ] else
              const _NoGoals(),
            SectionLabel(l10n.goalsEverythingElse),
          ],
          const PeriodPicker(),
          if (syncing)
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 4),
              child: Text(
                l10n.trendsSyncing,
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
            ),
          // While a chart reloads, such as after a sync, the last one stays.
          ...switch (chart) {
            AsyncValue(:final value?) => [
              if (!widget.asGoals && GoalsSection.goalsOf(ref) != null)
                const GoalsSection(),
              _ChartCard(
                chart: value,
                lines: _lines,
                onToggle: (line, on) =>
                    setState(() => on ? _lines.add(line) : _lines.remove(line)),
              ),
              _Headlines(chart: value),
              if (GymAttendanceCard.of(ref) != null) const GymAttendanceCard(),
              const _MoreCharts(),
              const _Estimates(),
            ],
            AsyncError(:final error) => [
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    ErrorMessage(ApiProblem.from(error).message(l10n)),
                    TextButton(
                      onPressed: () =>
                          ref.invalidate(bodyEnergyProvider(range.window)),
                      child: Text(l10n.tryAgain),
                    ),
                  ],
                ),
              ),
            ],
            _ => [_Loading(label: l10n.trendsLoading)],
          },
          // A demo account takes in no photos (FR-ACC-12).
          if (LogFeatures.bodyPhotos && !ref.watch(demoAccountProvider))
            const _BodyPhotosCard(),
          if (widget.asGoals) const PastGoals(),
        ],
      ),
    );
  }
}

/// The Goals tab with no goals yet: a way to set them with the coach, as
/// Today's goals card offers (FR-GOAL-05).
class _NoGoals extends StatelessWidget {
  const _NoGoals();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        key: const ValueKey('goalsTabEmpty'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.goalsEmpty,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s8),
          TextButton(
            onPressed: () => context.push(AppRoutes.yourCoach),
            child: Text(l10n.goalsSetUp),
          ),
        ],
      ),
    );
  }
}

/// Body photos are progress, so they're here with the charts (FR-PHOTO-01;
/// app review, recommendation 15).
class _BodyPhotosCard extends StatelessWidget {
  const _BodyPhotosCard();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      padding: EdgeInsets.zero,
      child: ListTile(
        key: const ValueKey('trendsBodyPhotos'),
        minTileHeight: 64,
        leading: const Icon(LucideIcons.personStanding),
        title: Text(l10n.bodyPhotosTitle),
        subtitle: Text(l10n.trendsBodyPhotosBody),
        trailing: const Icon(LucideIcons.chevronRight),
        onTap: () => context.push(AppRoutes.bodyPhotos),
      ),
    );
  }
}

/// The chart's place while it loads: a spinner and what's happening, so a
/// slow load doesn't look like no data.
class _Loading extends StatelessWidget {
  const _Loading({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) => Container(
    height: 340,
    decoration: BoxDecoration(
      color: TokenColors.surfaceGlass,
      borderRadius: BorderRadius.circular(TokenRadius.card),
    ),
    child: Center(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          const CircularProgressIndicator(),
          const SizedBox(height: TokenSpace.s14),
          Text(
            label,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    ),
  );
}

/// 7D · 30D · 90D · 1Y · All, and a custom range (FR-TRD-02).
class PeriodPicker extends ConsumerWidget {
  const PeriodPicker({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final range = ref.watch(trendRangeProvider);
    final notifier = ref.read(trendRangeProvider.notifier);
    Future<void> pickCustom() async {
      final now = DateTime.now();
      final picked = await showDateRangePicker(
        context: context,
        firstDate: DateTime(now.year - 10),
        lastDate: now,
        initialDateRange: range.from == null
            ? null
            : DateTimeRange(start: range.from!, end: range.to!),
      );
      if (picked != null) notifier.custom(picked.start, picked.end);
    }

    return Row(
      children: [
        Expanded(
          child: Segmented<TrendPeriod>(
            semanticLabel: l10n.periodLabel,
            segments: [
              for (final period in TrendPeriod.values)
                if (period != TrendPeriod.custom)
                  (period, periodLabel(l10n, period)),
            ],
            selected: range.period,
            onSelected: notifier.choose,
          ),
        ),
        const SizedBox(width: TokenSpace.s8),
        Semantics(
          button: true,
          selected: range.period == TrendPeriod.custom,
          label: l10n.periodCustom,
          excludeSemantics: true,
          child: InkResponse(
            onTap: pickCustom,
            radius: TokenLayout.minTouchTarget / 2,
            child: Container(
              width: TokenLayout.minTouchTarget,
              height: TokenLayout.minTouchTarget,
              decoration: BoxDecoration(
                gradient: range.period == TrendPeriod.custom
                    ? TokenGradients.brand
                    : null,
                color: range.period == TrendPeriod.custom
                    ? null
                    : TokenColors.surfacePill,
                shape: BoxShape.circle,
                border: Border.all(color: TokenColors.borderGlass),
              ),
              child: Icon(
                LucideIcons.calendarRange,
                size: 18,
                color: range.period == TrendPeriod.custom
                    ? TokenColors.textOnGradient
                    : TokenColors.textPrimary,
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _ChartCard extends ConsumerWidget {
  const _ChartCard({
    required this.chart,
    required this.lines,
    required this.onToggle,
  });

  final ChartResponse chart;
  final Set<ChartLine> lines;
  final void Function(ChartLine line, bool on) onToggle;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // Weights come in the body-weight unit (FR-MEAS-02).
    final weightUnit = ref.watch(bodyWeightUnitProvider).symbol(l10n);
    final dates = DateFormat('d MMM', 'en_AU');
    final window = chart.window;
    final summary = chart.summary;
    final coverage = chart.coverage;
    final hasReconstructed = (chart.days ?? const <ChartDay>[]).any(
      (d) => d.reconstructed ?? false,
    );
    return GlassCard(
      hero: true,
      padding: const EdgeInsets.fromLTRB(12, 16, 12, 16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 4),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.baseline,
              textBaseline: TextBaseline.alphabetic,
              children: [
                Expanded(
                  child: Semantics(
                    header: true,
                    child: Text(l10n.bodyAndEnergy, style: TokenText.title),
                  ),
                ),
                if (window != null)
                  Text(
                    '${dates.format(DateTime.parse(window.from!))} – ${dates.format(DateTime.parse(window.to!))}',
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
              ],
            ),
          ),
          Wrap(
            spacing: 6,
            children: [
              for (final line in ChartLine.values)
                LegendChip(
                  label: _lineLabel(l10n, line),
                  style: chartStyles[line]!,
                  on: lines.contains(line),
                  onChanged: (on) => onToggle(line, on),
                ),
            ],
          ),
          BodyEnergyChart(
            chart: chart,
            lines: lines,
            labels: ChartLabels(
              leftUnit: l10n.chartLeftUnit(weightUnit),
              rightUnit: l10n.kcal,
              startBmr: l10n.startBmr,
              newLow: l10n.newLow,
            ),
            semanticLabel: l10n.chartSemantics(
              StatsFormat.oneDp(summary?.weightTrend),
              StatsFormat.change(summary?.weightChange),
              StatsFormat.oneDp(summary?.waistTrend),
              StatsFormat.change(summary?.waistChange),
              balanceInWords(l10n, summary?.balanceSmoothed),
              StatsFormat.whole(summary?.bmr),
              weightUnit,
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 4),
            child: Text(
              [
                l10n.coverageLine(
                  StatsFormat.percent(coverage?.intake),
                  StatsFormat.percent(coverage?.weight),
                ),
                l10n.shadedNotLogged,
                if (hasReconstructed) l10n.reconstructedMarked,
                l10n.newLowMarked,
                l10n.pinchToZoom,
              ].join(' · '),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
        ],
      ),
    );
  }

  static String _lineLabel(AppLocalizations l10n, ChartLine line) =>
      switch (line) {
        ChartLine.weight => l10n.weight,
        ChartLine.waist => l10n.waist,
        ChartLine.deficit => l10n.chartBalance,
        ChartLine.bmr => l10n.estimatedBmrShort,
      };
}

class _Headlines extends ConsumerWidget {
  const _Headlines({required this.chart});

  final ChartResponse chart;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final weightUnit = ref.watch(bodyWeightUnitProvider).symbol(l10n);
    final summary = chart.summary;
    final days = chart.days ?? const <ChartDay>[];
    final end = days.isEmpty ? null : DateTime.parse(days.last.date!);
    final from = chart.window?.from == null
        ? null
        : DateFormat(
            'd MMM',
            'en_AU',
          ).format(DateTime.parse(chart.window!.from!));
    final last = days.isEmpty ? null : days.last;
    final lowConfidence = last?.bmrLowConfidence ?? false;
    return Column(
      children: [
        IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                child: _Headline(
                  label: l10n.weightTrend,
                  value: StatsFormat.oneDp(summary?.weightTrend),
                  unit: weightUnit,
                  change: summary?.weightChange == null
                      ? null
                      : l10n.changeSince(
                          StatsFormat.change(summary!.weightChange),
                          from ?? '',
                        ),
                  onTap: summary?.weightTrend == null
                      ? null
                      : () => showWorking(
                          context,
                          workingFor('weight.trend', on: end),
                        ),
                ),
              ),
              const SizedBox(width: TokenSpace.s10),
              Expanded(
                child: _Headline(
                  label: l10n.waistTrend,
                  value: StatsFormat.oneDp(summary?.waistTrend),
                  unit: l10n.cm,
                  change: summary?.waistChange == null
                      ? null
                      : l10n.changeSince(
                          StatsFormat.change(summary!.waistChange),
                          from ?? '',
                        ),
                  onTap: summary?.waistTrend == null
                      ? null
                      : () => showWorking(
                          context,
                          workingFor('measurement.waist.trend', on: end),
                        ),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s10),
        IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                child: _Headline(
                  label: l10n.smoothedDeficit,
                  value: StatsFormat.whole(summary?.balanceSmoothed?.abs()),
                  unit: (summary?.balanceSmoothed ?? 0) > 0
                      ? l10n.balanceSurplusCaption
                      : l10n.balanceDeficitCaption,
                  onTap: summary?.balanceSmoothed == null
                      ? null
                      : () => showWorking(
                          context,
                          workingFor('energy.balanceSmoothed', on: end),
                        ),
                ),
              ),
              const SizedBox(width: TokenSpace.s10),
              Expanded(
                child: _Headline(
                  label: l10n.estimatedBmrShort,
                  value: StatsFormat.whole(summary?.bmr),
                  unit: l10n.kcal,
                  // The words its Show the working sheet says beside the
                  // figure, which the server writes (SPEC §5.3).
                  note: summary?.bmrNote,
                  warning: lowConfidence,
                  onTap: summary?.bmr == null
                      ? null
                      : () => showWorking(
                          context,
                          workingFor('bmr.estimate', on: end),
                        ),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _Headline extends StatelessWidget {
  const _Headline({
    required this.label,
    required this.value,
    required this.unit,
    this.change,
    this.note,
    this.warning = false,
    this.onTap,
  });

  final String label;
  final String value;
  final String unit;
  final String? change;
  final String? note;
  final bool warning;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    const radius = BorderRadius.all(Radius.circular(TokenRadius.tile));
    return Semantics(
      button: onTap != null,
      child: Material(
        color: TokenColors.surfaceGlass,
        shape: const RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(color: TokenColors.borderGlass),
        ),
        child: InkWell(
          borderRadius: radius,
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(TokenSpace.s14),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        label,
                        style: TokenText.caption.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ),
                    if (onTap != null)
                      const Icon(
                        LucideIcons.info,
                        size: 12,
                        color: TokenColors.textMuted,
                      ),
                  ],
                ),
                const SizedBox(height: TokenSpace.s4),
                Text.rich(
                  TextSpan(
                    text: value,
                    children: [
                      TextSpan(
                        text: ' $unit',
                        style: TokenText.caption.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ),
                  style: TokenText.displayM.copyWith(fontSize: 22),
                ),
                if (change != null) ...[
                  const SizedBox(height: TokenSpace.s4),
                  GradientText(
                    change!,
                    style: TokenText.caption.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ],
                if (note != null) ...[
                  const SizedBox(height: TokenSpace.s4),
                  Row(
                    children: [
                      if (warning) ...[
                        const Icon(
                          LucideIcons.triangleAlert,
                          size: 12,
                          color: TokenColors.statusWarning,
                        ),
                        const SizedBox(width: TokenSpace.s4),
                      ],
                      Expanded(
                        child: Text(
                          note!,
                          style: TokenText.caption.copyWith(
                            color: warning
                                ? TokenColors.statusWarning
                                : TokenColors.textMuted,
                          ),
                        ),
                      ),
                    ],
                  ),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// The other charts (FR-TRD-02): intake, balance and protein, any measurement,
/// sleep and heart rate, how often you work out and drink, and training volume.
class _MoreCharts extends ConsumerWidget {
  const _MoreCharts();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final types = ref.watch(measurementTypesProvider).value ?? const [];
    final window = ref.watch(trendRangeProvider).window;
    final candidates = [
      ...chartMetrics(l10n, sessions: ref.watch(sessionCatalogProvider).value),
      for (final type in types)
        if (type.key != 'weight' &&
            type.key != 'waist' &&
            type.archivedAt == null &&
            type.valueKind != MeasurementTypeViewValueKind.text)
          (
            'measurement.${type.key}',
            type.label ?? type.key!,
            LucideIcons.ruler,
          ),
    ];
    // Only the charts with data in the period; all of them if that can't be
    // checked, so a failed check never hides one.
    final withData = ref.watch(
      metricsWithDataProvider((
        metrics: [for (final (metric, _, _) in candidates) metric].join(','),
        window: window,
      )),
    );
    final inPeriod = switch (withData) {
      AsyncValue(:final value?) => [
        for (final c in candidates)
          if (value.containsKey(c.$1)) c,
      ],
      AsyncError() => candidates,
      _ => null,
    };
    // A chart whose metric has no source, or is ignored, keeps its history
    // under Past data, collapsed (FR-MET-03). Unknown states show.
    final states = statesOf(ref, [
      for (final (metric, _, _) in candidates) metric,
    ]);
    final metrics = inPeriod == null
        ? null
        : [
            for (final c in inPeriod)
              if (showMetric(states, c.$1)) c,
          ];
    final past = inPeriod == null
        ? const <(String, String, IconData)>[]
        : [
            for (final c in inPeriod)
              if (!showMetric(states, c.$1)) c,
          ];
    final hub = ref.watch(metricHubProvider);

    Widget chartRow((String, String, IconData) c, {bool quiet = false}) {
      final (metric, label, icon) = c;
      final state = states?[metric];
      return ListTile(
        key: ValueKey('chart-$metric'),
        leading: Icon(icon, size: 20, color: TokenColors.textMuted),
        title: Text(
          label,
          style: TokenText.bodyS.copyWith(
            color: quiet ? TokenColors.textMuted : null,
          ),
        ),
        trailing: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            if (state != null && state.isLate)
              MetricLateBadge(
                key: ValueKey('late-$metric'),
                onTap: () => showMetricStateSheet(context, state, hub: hub),
              ),
            const SizedBox(width: TokenSpace.s8),
            const Icon(
              LucideIcons.chevronRight,
              size: 18,
              color: TokenColors.textMuted,
            ),
          ],
        ),
        onTap: () => context.push(AppRoutes.trendsMetric(metric)),
      );
    }

    return GlassCard(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(18, 6, 18, 4),
            child: SectionLabel(l10n.moreCharts),
          ),
          if (metrics == null)
            const Padding(
              padding: EdgeInsets.all(TokenSpace.s16),
              child: Center(child: CircularProgressIndicator()),
            )
          else if (metrics.isEmpty)
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 6, 18, 10),
              child: Text(
                l10n.noOtherChartsWithData,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ),
          for (final c in metrics ?? const <(String, String, IconData)>[])
            chartRow(c),
          if (past.isNotEmpty)
            Theme(
              data: Theme.of(context)
                  .copyWith(dividerColor: Colors.transparent),
              child: ExpansionTile(
                key: const ValueKey('pastData'),
                tilePadding: const EdgeInsets.symmetric(horizontal: 18),
                title: Text(
                  l10n.trendsPastData(past.length),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
                subtitle: Text(
                  l10n.trendsPastDataNote,
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
                children: [for (final c in past) chartRow(c, quiet: true)],
              ),
            ),
        ],
      ),
    );
  }
}

/// Estimates worked out from measurements, such as visceral fat (FR-MEAS-06).
/// Listed whether or not there's data yet: with none, the screen says which
/// measurements it needs. Hidden while it loads or if it can't be read.
class _Estimates extends ConsumerWidget {
  const _Estimates();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final estimates = ref.watch(estimatesProvider).value?.estimates;
    if (estimates == null || estimates.isEmpty) return const SizedBox.shrink();
    return GlassCard(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(18, 6, 18, 4),
            child: SectionLabel(l10n.estimatesSection),
          ),
          for (final estimate in estimates)
            if (estimate.equation case EstimateEquation(
              :final key?,
              :final label?,
            ))
              ListTile(
                leading: const Icon(
                  LucideIcons.gauge,
                  size: 20,
                  color: TokenColors.textMuted,
                ),
                title: Text(label, style: TokenText.bodyS),
                subtitle: Text(
                  switch (estimate.latest?.value) {
                    final num value => [
                      NumberFormat.decimalPatternDigits(
                        decimalDigits: (estimate.equation!.decimals ?? 0)
                            .toInt(),
                      ).format(value),
                      if (estimate.equation!.unit case final unit?
                          when unit != 'ratio')
                        unit,
                    ].join(' '),
                    _ => l10n.estimateNotYet,
                  },
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
                trailing: const Icon(
                  LucideIcons.chevronRight,
                  size: 18,
                  color: TokenColors.textMuted,
                ),
                onTap: () => context.push(AppRoutes.trendsEstimate(key)),
              ),
        ],
      ),
    );
  }
}

/// The charts listed under the body and energy chart, other than measurement
/// types: metric, label and icon. Sessions come from your categories and
/// types (FR-TRN-44): how many of each category's, and each type's named
/// totals, as the server names them.
List<(String, String, IconData)> chartMetrics(
  AppLocalizations l10n, {
  SessionCategoriesResponse? sessions,
}) => [
  ('measurement.weight', l10n.weight, LucideIcons.scale),
  ('measurement.waist', l10n.waist, LucideIcons.ruler),
  ('intake.kcal', l10n.metricIntake, LucideIcons.utensils),
  ('energy.balance', l10n.metricBalance, LucideIcons.flame),
  ('intake.protein', l10n.protein, LucideIcons.beef),
  ('sleep.duration', l10n.metricSleep, LucideIcons.moon),
  ('heart.avg', l10n.metricHeart, LucideIcons.heartPulse),
  for (final m in liveSessionMetrics(sessions))
    if (m.metric.metric case final metric?)
      if (m.type == null
          ? metric.endsWith('.count')
          : !_sessionMeasures.any((x) => metric.endsWith('.$x')))
        (
          metric,
          m.metric.label ?? metric,
          sessionIcon(m.type?.icon ?? m.category.icon),
        ),
  ('alcohol.days', l10n.metricDrinking, LucideIcons.wine),
  ('training.volume', l10n.metricTrainingVolume, LucideIcons.chartColumn),
  ('activity.steps', l10n.steps, LucideIcons.footprints),
  ('activity.activeMinutes', l10n.metricActiveMinutes, LucideIcons.timer),
  ('activity.activeHours', l10n.metricActiveHours, LucideIcons.clock),
  ('activity.longestStillHours', l10n.metricLongestStill, LucideIcons.armchair),
  ('meals.count', l10n.metricMeals, LucideIcons.utensilsCrossed),
];

/// The figures every category and type has; anything else is a named total.
const _sessionMeasures = ['count', 'minutes', 'days'];
