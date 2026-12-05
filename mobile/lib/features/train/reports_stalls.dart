part of 'reports_screen.dart';

// Stalled lifts: the card, each tile and its facts.

/// Exercises with no new best for a while, the longest first: the best and
/// the latest set, the set that would beat the best, and ways on: the
/// exercise's history, or the coach, who knows your progression rules.
class _StallsCard extends StatelessWidget {
  const _StallsCard({required this.report, required this.onShowExercise});

  final SessionReport report;
  final ValueChanged<String> onShowExercise;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final stalls = report.stalls ?? const <Stall>[];
    final threshold = report.stallWeeks ?? 3;
    return ReportCard(
      label: l10n.trainStalls,
      trailing: stalls.isEmpty ? null : '${stalls.length}',
      note: stalls.isEmpty ? null : l10n.trainStallsNote(threshold),
      children: [
        if (stalls.isEmpty)
          Row(
            children: [
              const Icon(
                LucideIcons.circleCheck,
                size: 16,
                color: TokenColors.accentLight,
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(
                child: Text(l10n.trainNoStalls(threshold), style: reportMuted),
              ),
            ],
          ),
        for (final (i, s) in stalls.indexed) ...[
          if (i > 0) const SizedBox(height: TokenSpace.s10),
          _StallTile(stall: s, onShowExercise: onShowExercise),
        ],
      ],
    );
  }
}

class _StallTile extends ConsumerWidget {
  const _StallTile({required this.stall, required this.onShowExercise});

  final Stall stall;
  final ValueChanged<String> onShowExercise;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final s = stall;
    final best = s.best;
    final latest = s.latest;
    final target = s.target;
    return Container(
      padding: const EdgeInsets.fromLTRB(14, 12, 14, 4),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Text(
                  s.name ?? '',
                  style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
                ),
              ),
              const SizedBox(width: TokenSpace.s8),
              StatusPill(
                icon: LucideIcons.hourglass,
                text: l10n.trainStallWeeks(s.weeks ?? 0),
                colour: TokenColors.statusWarning,
              ),
            ],
          ),
          if (best != null || latest != null) ...[
            const SizedBox(height: TokenSpace.s10),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (best != null)
                  _StallFact(
                    label: l10n.trainStallBest,
                    set: best.toJson(),
                    reps: best.reps,
                    e1rm: best.e1rm,
                    on: best.occurredOn,
                    setId: best.setId,
                    workoutId: best.workoutId,
                  ),
                if (latest != null)
                  _StallFact(
                    label: l10n.trainStallLatest,
                    set: latest.toJson(),
                    reps: latest.reps,
                    e1rm: latest.e1rm,
                    on: latest.occurredOn,
                    setId: latest.setId,
                    workoutId: latest.workoutId,
                  ),
              ],
            ),
          ],
          if (target != null) ...[
            const SizedBox(height: TokenSpace.s10),
            _target(l10n, target),
          ],
          const SizedBox(height: TokenSpace.s4),
          _actions(context, l10n),
        ],
      ),
    );
  }

  /// A set to aim for.
  Widget _target(AppLocalizations l10n, StallTarget2 target) => Row(
    children: [
      const Icon(LucideIcons.target, size: 14, color: TokenColors.textTarget),
      const SizedBox(width: 6),
      Expanded(
        child: Text.rich(
          TextSpan(
            text: l10n.trainStallTarget,
            style: reportMuted,
            children: [
              TextSpan(
                text: _typedSet(l10n, target.toJson(), target.reps),
                style: reportFigure.copyWith(color: TokenColors.textTarget),
              ),
            ],
          ),
        ),
      ),
    ],
  );

  /// See the exercise's history, and ask the coach what to try.
  Widget _actions(BuildContext context, AppLocalizations l10n) {
    final s = stall;
    final best = s.best;
    final latest = s.latest;
    final router = GoRouter.maybeOf(context);
    return Wrap(
      spacing: TokenSpace.s4,
      children: [
        if (s.exerciseId != null)
          TextButton.icon(
            onPressed: () => onShowExercise(s.exerciseId!),
            icon: const Icon(LucideIcons.history, size: 16),
            label: Text(l10n.trainSeeHistory),
          ),
        if (router != null)
          TextButton.icon(
            onPressed: () => router.push(
              AppRoutes.coachAsk(
                l10n.trainStallQuestion(
                  s.name ?? '',
                  s.weeks ?? 0,
                  best == null
                      ? '–'
                      : _typedSet(l10n, best.toJson(), best.reps),
                  latest == null
                      ? '–'
                      : _typedSet(l10n, latest.toJson(), latest.reps),
                ),
              ),
            ),
            icon: const Icon(LucideIcons.sparkles, size: 16),
            label: Text(l10n.trainAskCoach),
          ),
      ],
    );
  }
}

/// A set shows as typed, in its own unit (FR-TRN-49).
String _typedSet(AppLocalizations l10n, Map<String, Object?> set, int? reps) {
  final typed = typedOf(set);
  return l10n.trainStallTargetSet(
    TrainFormat.load(typed.amount),
    reps ?? 0,
    typed.unit.symbol(l10n),
  );
}

/// A stall's best or latest set, which opens its editor (FR-TRN-48).
class _StallFact extends ConsumerWidget {
  const _StallFact({
    required this.label,
    required this.set,
    required this.reps,
    required this.e1rm,
    required this.on,
    required this.setId,
    required this.workoutId,
  });

  final String label;
  final Map<String, Object?> set;
  final int? reps;
  final num? e1rm;
  final String? on;
  final String? setId;
  final String? workoutId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final setId = this.setId;
    final workoutId = this.workoutId;
    return Expanded(
      child: InkWell(
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        // Every set shown opens its editor (FR-TRN-48).
        onTap: setId == null || workoutId == null
            ? null
            : () async {
                final changed = await openSetEditor(
                  context,
                  ref,
                  workoutId: workoutId,
                  setId: setId,
                  onOpenSession: () =>
                      context.push(AppRoutes.trainSessionView(workoutId)),
                );
                if (changed) ref.invalidate(_sessionReportProvider);
              },
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(label, style: reportMuted.copyWith(fontSize: 11)),
            const SizedBox(height: 2),
            Text(_typedSet(l10n, set, reps), style: reportFigure),
            Text(
              l10n.trainStallSetDetail(
                WeightFormat.volume(e1rm, typedOf(set).unit),
                _date(on),
                typedOf(set).unit.symbol(l10n),
              ),
              style: reportMuted.copyWith(fontSize: 11),
            ),
          ],
        ),
      ),
    );
  }
}
