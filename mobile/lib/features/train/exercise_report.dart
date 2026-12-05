part of 'exercise_screen.dart';

// The exercise's report: its records and charts over the period.

class _Report extends ConsumerWidget {
  const _Report({
    required this.report,
    required this.item,
    required this.quantities,
    required this.period,
    required this.onPeriod,
    required this.onChanged,
  });

  final ExerciseReport report;
  final ExerciseItem item;
  final Set<SetQuantity> quantities;
  final ExercisePeriod period;
  final ValueChanged<ExercisePeriod> onPeriod;

  /// A set was changed: the page loads again.
  final VoidCallback onChanged;

  Future<void> _openSet(
    BuildContext context,
    WidgetRef ref,
    String? workoutId,
    String? setId,
  ) async {
    if (workoutId == null || setId == null) return;
    final changed = await openSetEditor(
      context,
      ref,
      workoutId: workoutId,
      setId: setId,
      onOpenSession: () => context.push(AppRoutes.trainSessionView(workoutId)),
      onUndone: onChanged,
    );
    if (changed) {
      onChanged();
      ref.invalidate(exerciseSummariesProvider);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final history = report.history ?? const <ExerciseSession>[];
    final records = report.records;
    final reps = records?.mostRepsAtLoad ?? const <RepsAtLoad>[];
    final weights = isWeightAndReps(quantities);
    // Records and volumes are worked out in kg and shown in the exercise's
    // unit; a record set typed in it shows as typed (FR-TRN-49).
    final unit =
        WeightUnit.from(report.weightUnit) ??
        WeightUnit.from(item.weightUnit) ??
        WeightUnit.kg;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (weights && records?.heaviestLoad != null) ...[
          _recordsCard(context, ref, records!, unit),
          const SizedBox(height: TokenLayout.cardGap),
        ],
        if (weights && reps.isNotEmpty) ...[
          _mostReps(context, ref, reps, unit),
          const SizedBox(height: TokenLayout.cardGap),
        ],
        if (weights) _overTime(l10n, history),
        const SizedBox(height: TokenLayout.cardGap),
        Padding(
          padding: const EdgeInsets.fromLTRB(4, 0, 4, TokenSpace.s8),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Expanded(
                child: SectionLabel(l10n.trainSessionsHeading(history.length)),
              ),
              if (history.isNotEmpty)
                Text(l10n.trainTapSetToChange, style: reportMuted),
            ],
          ),
        ),
        if (history.isEmpty)
          Text(l10n.trainNoHistory, style: reportMuted)
        else
          _sessions(context, ref, history, unit),
      ],
    );
  }

  /// The heaviest set, best e1RM and best session, each opening its set.
  Widget _recordsCard(
    BuildContext context,
    WidgetRef ref,
    ExerciseRecords records,
    WeightUnit unit,
  ) {
    final l10n = AppLocalizations.of(context);
    final symbol = unit.symbol(l10n);
    final heaviest = records.heaviestSet;
    return GlassCard(
      hero: true,
      padding: const EdgeInsets.all(TokenSpace.s16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _Record(
                label: l10n.trainHeaviest,
                value:
                    WeightUnit.from(heaviest?.enteredUnit) == unit &&
                        heaviest?.enteredAmount != null
                    ? TrainFormat.load(heaviest?.enteredAmount)
                    : WeightFormat.load(records.heaviestLoad, unit),
                unit: symbol,
                on: heaviest?.occurredOn,
                onTap: () => _openSet(
                  context,
                  ref,
                  heaviest?.workoutId,
                  heaviest?.setId,
                ),
              ),
              _Record(
                label: l10n.trainBestE1rm,
                value: WeightFormat.load(records.bestE1rm, unit),
                unit: symbol,
                on: records.bestE1rmSet?.occurredOn,
                onTap: () => _openSet(
                  context,
                  ref,
                  records.bestE1rmSet?.workoutId,
                  records.bestE1rmSet?.setId,
                ),
              ),
              _Record(
                label: l10n.trainBestSession,
                value: WeightFormat.volume(records.bestVolume, unit),
                unit: symbol,
                on: records.bestVolumeOn,
                onTap: records.bestVolumeWorkoutId == null
                    ? null
                    : () => context.push(
                        AppRoutes.trainSessionView(
                          records.bestVolumeWorkoutId!,
                        ),
                      ),
              ),
            ],
          ),
          if ((report.stallWeeks ?? 0) > 0) ...[
            const SizedBox(height: TokenSpace.s10),
            Text(
              l10n.trainStalledFor(report.stallWeeks!),
              style: reportMuted.copyWith(color: TokenColors.statusWarning),
            ),
          ],
        ],
      ),
    );
  }

  /// The most reps done at each load, each opening its set.
  Widget _mostReps(
    BuildContext context,
    WidgetRef ref,
    List<RepsAtLoad> reps,
    WeightUnit unit,
  ) => ReportCard(
    label: AppLocalizations.of(context).trainMostRepsLabel,
    children: [
      Wrap(
        spacing: TokenSpace.s8,
        runSpacing: TokenSpace.s8,
        children: [
          for (final m in reps.take(6))
            ActionChip(
              label: Text(
                '${TrainFormat.set(loadIn(m.load, unit), m.reps)} · '
                '${_date(m.occurredOn)}',
              ),
              onPressed: m.setId == null
                  ? null
                  : () => _openSet(context, ref, m.workoutId, m.setId),
            ),
        ],
      ),
    ],
  );

  /// e1RM and volume over the chosen period.
  Widget _overTime(AppLocalizations l10n, List<ExerciseSession> history) {
    final counted = [
      for (final h in history)
        if ((h.volume ?? 0) > 0) h,
    ];
    return ReportCard(
      label: l10n.trainOverTime,
      children: [
        Segmented<ExercisePeriod>(
          semanticLabel: l10n.trainPeriodLabel,
          segments: [
            (ExercisePeriod.threeMonths, l10n.trainPeriod3m),
            (ExercisePeriod.year, l10n.trainPeriod1y),
            (ExercisePeriod.all, l10n.trainPeriodAll),
          ],
          selected: period,
          onSelected: onPeriod,
        ),
        const SizedBox(height: TokenSpace.s12),
        if (counted.length > 1)
          ..._chart(l10n, counted)
        else
          Text(l10n.trainNoHistory, style: reportMuted),
      ],
    );
  }

  List<Widget> _chart(AppLocalizations l10n, List<ExerciseSession> counted) => [
    SizedBox(
      height: 130,
      child: Semantics(
        label: l10n.trainChartSemantics(counted.length),
        child: CustomPaint(
          painter: LinesPainter([
            [for (final h in counted) h.bestE1rm?.toDouble()],
            [for (final h in counted) h.volume?.toDouble()],
          ]),
        ),
      ),
    ),
    const SizedBox(height: TokenSpace.s4),
    Row(
      children: [
        Text(_date(counted.first.occurredOn), style: reportMuted),
        const Spacer(),
        Text(_date(counted.last.occurredOn), style: reportMuted),
      ],
    ),
    const SizedBox(height: TokenSpace.s8),
    Wrap(
      spacing: TokenSpace.s16,
      runSpacing: TokenSpace.s4,
      children: [
        Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            const ChartKey(color: TokenColors.textPrimary),
            const SizedBox(width: 6),
            TermHelp(
              term: l10n.trainE1rm,
              meaning: l10n.termE1rmMeaning,
              style: reportMuted,
            ),
          ],
        ),
        Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            const ChartKey(color: TokenColors.accentLight, dashed: true),
            const SizedBox(width: 6),
            Text(l10n.trainVolume, style: reportMuted),
          ],
        ),
      ],
    ),
  ];

  /// Every session, latest first, with its sets.
  Widget _sessions(
    BuildContext context,
    WidgetRef ref,
    List<ExerciseSession> history,
    WeightUnit unit,
  ) => GlassCard(
    padding: const EdgeInsets.fromLTRB(14, 6, 14, 6),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final (i, h) in history.reversed.indexed) ...[
          if (i > 0) const ReportDivider(),
          _SessionBlock(
            session: h,
            exercise: item.name ?? '',
            previous: history.length - 2 - i >= 0
                ? history[history.length - 2 - i]
                : null,
            quantities: quantities,
            unit: item.unit,
            weightUnit: unit,
            records: report.records,
            onOpenSession: h.workoutId == null
                ? null
                : () => context.push(AppRoutes.trainSessionView(h.workoutId!)),
            onSet: (set) => _openSet(context, ref, h.workoutId, set.id),
          ),
        ],
      ],
    ),
  );
}

/// A record: its label, figure and the date of the set that made it, which
/// opens that set.
class _Record extends StatelessWidget {
  const _Record({
    required this.label,
    required this.value,
    required this.unit,
    required this.on,
    required this.onTap,
  });

  final String label;
  final String value;

  /// "kg" or "lb".
  final String unit;
  final String? on;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Semantics(
        button: onTap != null,
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.chip),
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(2),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  label.toUpperCase(),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TokenText.label.copyWith(
                    fontSize: 10,
                    color: TokenColors.textMuted,
                  ),
                ),
                const SizedBox(height: TokenSpace.s4),
                Text.rich(
                  TextSpan(
                    text: value,
                    style: TokenText.displayM,
                    children: [TextSpan(text: ' $unit', style: reportMuted)],
                  ),
                ),
                if (on != null) ...[
                  const SizedBox(height: 2),
                  Text(
                    '${_date(on)} ›',
                    style: reportMuted.copyWith(
                      color: TokenColors.accentLight,
                      fontWeight: FontWeight.w600,
                    ),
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
