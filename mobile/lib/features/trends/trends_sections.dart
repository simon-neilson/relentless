part of 'trends_screen.dart';

// Trends: the headline figures, the more-charts list and the estimates list.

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
    // Opens a figure's working, once there's a figure.
    VoidCallback? working(num? value, String figure) => value == null
        ? null
        : () => showWorking(context, workingFor(figure, on: end));
    String? since(num? change) => change == null
        ? null
        : l10n.changeSince(StatsFormat.change(change), from ?? '');
    return Column(
      children: [
        _pair(
          _Headline(
            label: l10n.weightTrend,
            value: StatsFormat.oneDp(summary?.weightTrend),
            unit: weightUnit,
            change: since(summary?.weightChange),
            onTap: working(summary?.weightTrend, 'weight.trend'),
          ),
          _Headline(
            label: l10n.waistTrend,
            value: StatsFormat.oneDp(summary?.waistTrend),
            unit: l10n.cm,
            change: since(summary?.waistChange),
            onTap: working(summary?.waistTrend, 'measurement.waist.trend'),
          ),
        ),
        const SizedBox(height: TokenSpace.s10),
        _pair(
          _Headline(
            label: l10n.smoothedDeficit,
            value: StatsFormat.whole(summary?.balanceSmoothed?.abs()),
            unit: (summary?.balanceSmoothed ?? 0) > 0
                ? l10n.balanceSurplusCaption
                : l10n.balanceDeficitCaption,
            onTap: working(summary?.balanceSmoothed, 'energy.balanceSmoothed'),
          ),
          _Headline(
            label: l10n.estimatedBmrShort,
            value: StatsFormat.whole(summary?.bmr),
            unit: l10n.kcal,
            // The words its Show the working sheet says beside the
            // figure, which the server writes (SPEC §5.3).
            note: summary?.bmrNote,
            warning: lowConfidence,
            onTap: working(summary?.bmr, 'bmr.estimate'),
          ),
        ),
      ],
    );
  }

  /// Two headlines side by side, the same height.
  static Widget _pair(Widget a, Widget b) => IntrinsicHeight(
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Expanded(child: a),
        const SizedBox(width: TokenSpace.s10),
        Expanded(child: b),
      ],
    ),
  );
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

  /// Every chart there could be: the fixed ones, your session counts, and
  /// your measurements other than weight and waist.
  static List<_ChartLink> _candidates(AppLocalizations l10n, WidgetRef ref) {
    final types = ref.watch(measurementTypesProvider).value ?? const [];
    return [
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
  }

  /// The charts to show, null while it's checked which have data in the
  /// period, and the ones kept under Past data.
  static (List<_ChartLink>?, List<_ChartLink>) _split(
    List<_ChartLink> candidates,
    AsyncValue<Map<String, int>> withData,
    Map<String, MetricStateView>? states,
  ) {
    final inPeriod = switch (withData) {
      AsyncValue(:final value?) => [
        for (final c in candidates)
          if (value.containsKey(c.$1)) c,
      ],
      AsyncError() => candidates,
      _ => null,
    };
    final metrics = inPeriod == null
        ? null
        : [
            for (final c in inPeriod)
              if (showMetric(states, c.$1)) c,
          ];
    final past = inPeriod == null
        ? const <_ChartLink>[]
        : [
            for (final c in inPeriod)
              if (!showMetric(states, c.$1)) c,
          ];
    return (metrics, past);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final window = ref.watch(trendRangeProvider).window;
    final candidates = _candidates(l10n, ref);
    // Only the charts with data in the period; all of them if that can't be
    // checked, so a failed check never hides one.
    final withData = ref.watch(
      metricsWithDataProvider((
        metrics: [for (final (metric, _, _) in candidates) metric].join(','),
        window: window,
      )),
    );
    // A chart whose metric has no source, or is ignored, keeps its history
    // under Past data, collapsed (FR-MET-03). Unknown states show.
    final states = statesOf(ref, [
      for (final (metric, _, _) in candidates) metric,
    ]);
    final (metrics, past) = _split(candidates, withData, states);
    final hub = ref.watch(metricHubProvider);
    Widget row(_ChartLink c, {bool quiet = false}) =>
        _ChartRow(chart: c, state: states?[c.$1], hub: hub, quiet: quiet);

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
          for (final c in metrics ?? const <_ChartLink>[]) row(c),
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
                children: [for (final c in past) row(c, quiet: true)],
              ),
            ),
        ],
      ),
    );
  }
}

/// A chart to open: its metric, its name and its icon.
typedef _ChartLink = (String, String, IconData);

/// A row that opens a chart, with a late badge when its data is late.
class _ChartRow extends StatelessWidget {
  const _ChartRow({
    required this.chart,
    required this.state,
    required this.hub,
    this.quiet = false,
  });

  final _ChartLink chart;
  final MetricStateView? state;
  final String hub;

  /// Muted, for a chart under Past data.
  final bool quiet;

  @override
  Widget build(BuildContext context) {
    final (metric, label, icon) = chart;
    final state = this.state;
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
