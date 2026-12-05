import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import 'beat_last_time.dart';
import 'effort.dart';
import 'exercise_note.dart';
import 'live_session.dart';
import 'quantity_controls.dart';
import 'set_flow.dart';
import 'plates_sheet.dart';
import 'set_quantities.dart';
import 'stepper_field.dart';
import 'train_format.dart';
import 'unit_sheet.dart';
import 'weight_rules.dart';
import 'weight_units.dart';

part 'live_current_set.dart';
part 'live_exercise_controls.dart';

/// The current exercise: every set beside last week's, the current one
/// expanded with steppers (FR-TRN-08).
class LiveExerciseCard extends ConsumerWidget {
  const LiveExerciseCard({
    super.key,
    required this.state,
    required this.exercise,
    required this.onTimerFinish,
    this.onTick,
  });

  final LiveSessionState state;
  final ExerciseView exercise;
  final VoidCallback onTimerFinish;

  /// Logs a set from its row's tick (FR-TRN-08); the screen says how it
  /// went and starts its rest.
  final void Function(int setNo)? onTick;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final sets = exercise.sets ?? const <SetView>[];
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _header(context, l10n),
          if ((exercise.notes?.trim() ?? '').isNotEmpty) ...[
            const SizedBox(height: 8),
            ExerciseNote(exercise: exercise),
          ],
          const SizedBox(height: 6),
          _columns(l10n),
          const SizedBox(height: 4),
          ..._setRows(controller, sets),
          _steps(l10n, controller, sets),
        ],
      ),
    );
  }

  /// The name, which opens the exercise's page, its muscles and rep range,
  /// and the volume against last time for weighted exercises.
  Widget _header(BuildContext context, AppLocalizations l10n) {
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    // Rest is per set now (FR-TRN-27), so it sits on the current set. Rep
    // ranges and volume are for exercises that record them (FR-TRN-40).
    final quantities = quantitiesOf(exercise);
    final subtitle = [
      ...?exercise.muscles,
      if (quantities.contains(SetQuantity.reps))
        l10n.trainRepRange(exercise.repMin ?? 0, exercise.repMax ?? 0),
    ].join(' · ');
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(
          // The name opens the exercise's page (FR-TRN-47).
          child: InkWell(
            borderRadius: BorderRadius.circular(TokenRadius.chip),
            onTap: exercise.exerciseId == null
                ? null
                : () => context.push(
                    AppRoutes.trainExercise(exercise.exerciseId!),
                  ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  exercise.name ?? '',
                  style: TokenText.title.copyWith(fontSize: 16),
                ),
                const SizedBox(height: 2),
                // The pin that adds a note sits at the end of this
                // line, so the name keeps its width (FR-TRN-08).
                Row(
                  children: [
                    if (subtitle.isNotEmpty)
                      Flexible(child: Text(subtitle, style: muted)),
                    AddExerciseNoteButton(exercise: exercise),
                  ],
                ),
              ],
            ),
          ),
        ),
        if (isWeightAndReps(quantities)) _volume(l10n),
      ],
    );
  }

  /// Today's volume over last time's, and the pace against the same sets.
  Widget _volume(AppLocalizations l10n) => Column(
    crossAxisAlignment: CrossAxisAlignment.end,
    children: [
      Text.rich(
        TextSpan(
          text: WeightFormat.volume(exercise.volume, unitOf(exercise)),
          style: TokenText.bodyS.copyWith(
            fontWeight: FontWeight.w600,
            fontSize: 13,
          ),
          children: [
            if (exercise.previousVolume != null)
              TextSpan(
                text:
                    ' / ${WeightFormat.volume(exercise.previousVolume, unitOf(exercise))}',
                style: const TextStyle(
                  fontWeight: FontWeight.w400,
                  color: TokenColors.textMuted,
                ),
              ),
          ],
        ),
      ),
      if (exercise.pace?.percent != null)
        Text(
          l10n.trainSameSets(TrainFormat.percent(exercise.pace!.percent)),
          style: TokenText.caption.copyWith(
            fontSize: 11,
            fontWeight: FontWeight.w700,
            color: TokenColors.accentLight,
          ),
        ),
    ],
  );

  /// The column headings over the sets.
  Widget _columns(AppLocalizations l10n) => ExcludeSemantics(
    child: Padding(
      padding: const EdgeInsets.symmetric(horizontal: 8),
      child: Row(
        children: [
          SizedBox(
            width: 26,
            child: Text(l10n.trainColumnSet.toUpperCase(), style: _columnStyle),
          ),
          SizedBox(
            width: 92,
            child: Text(
              l10n.trainColumnLastWeek.toUpperCase(),
              style: _columnStyle,
            ),
          ),
          Expanded(
            child: Text(
              l10n.trainColumnToday.toUpperCase(),
              style: _columnStyle,
            ),
          ),
          SizedBox(
            width: 50,
            child: Text(
              l10n
                  .trainColumnChange(unitOf(exercise).symbol(l10n))
                  .toUpperCase(),
              textAlign: TextAlign.right,
              style: _columnStyle,
            ),
          ),
          const SizedBox(width: _tickWidth),
        ],
      ),
    ),
  );

  /// Every set: the current one expanded, the rest as rows to tap.
  List<Widget> _setRows(LiveSessionController controller, List<SetView> sets) {
    final rule = WeightRule.parse(exercise.weightRule?.value);
    final current = state.currentSetNo;
    return [
      for (final s in sets) ...[
        if (s.setNo == current)
          _CurrentSet(
            state: state,
            exercise: exercise,
            set: s,
            rule: rule,
            onTimerFinish: onTimerFinish,
          )
        else
          _SetRow(
            exercise: exercise,
            set: s,
            onTap: () => controller.selectSet(s.setNo!),
            onTick: onTick == null || !controller.canTick(exercise, s)
                ? null
                : () => onTick!(s.setNo!),
          ),
        const SizedBox(height: 6),
      ],
    ];
  }

  /// Previous, add a set, and next.
  Widget _steps(
    AppLocalizations l10n,
    LiveSessionController controller,
    List<SetView> sets,
  ) {
    final previous = controller.stepTarget(-1);
    final next = controller.stepTarget(1);
    return Row(
      mainAxisAlignment: MainAxisAlignment.spaceBetween,
      children: [
        _PillButton(
          key: const ValueKey('trainPreviousSet'),
          icon: LucideIcons.chevronLeft,
          label: _stepLabel(l10n, previous, l10n.trainPrevious),
          onTap: previous == null ? null : () => controller.goTo(previous),
        ),
        TextButton.icon(
          icon: const Icon(LucideIcons.plus, size: 14),
          label: Text(l10n.trainAddSet),
          onPressed: sets.length >= 12 ? null : controller.addSet,
        ),
        _PillButton(
          key: const ValueKey('trainNextSet'),
          trailing: true,
          icon: LucideIcons.chevronRight,
          label: _stepLabel(l10n, next, l10n.trainNext),
          onTap: next == null ? null : () => controller.goTo(next),
        ),
      ],
    );
  }

  /// "Set 3" within the exercise; "Previous" or "Next" into another one.
  String _stepLabel(AppLocalizations l10n, SetPlace? to, String other) =>
      to != null && to.exercise == state.exerciseIndex
      ? l10n.trainSetN(to.setNo)
      : other;

  static const _tickWidth = 44.0;

  static final _columnStyle = TokenText.label.copyWith(
    fontSize: 10.5,
    color: TokenColors.textMuted,
  );
}

class _SetRow extends ConsumerWidget {
  const _SetRow({
    required this.exercise,
    required this.set,
    required this.onTap,
    this.onTick,
  });

  final ExerciseView exercise;
  final SetView set;
  final VoidCallback onTap;

  /// Logs this set as its row shows it; null when it can't be (FR-TRN-08).
  final VoidCallback? onTick;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final scale = ref.watch(effortScaleProvider);
    final l10n = AppLocalizations.of(context);
    final done = set.done == true;
    final last = set.last;
    final today = _today(l10n, scale, done);
    return Semantics(
      button: true,
      label: done
          ? l10n.trainSetDoneSemantics(
              set.setNo ?? 0,
              today,
              last == null ? '' : figuresOf(l10n, exercise, last.toJson()),
            )
          : l10n.trainSetToDoSemantics(set.setNo ?? 0, today),
      // The tick is a button of its own, so only the figures are left out.
      container: true,
      child: InkWell(
        borderRadius: BorderRadius.circular(10),
        onTap: onTap,
        child: Container(
          height: TokenLayout.minTouchTarget,
          padding: const EdgeInsets.symmetric(horizontal: 8),
          decoration: _decoration(done),
          child: Row(
            children: [
              Expanded(child: _figures(l10n, today, done)),
              _Tick(
                done: done,
                label: l10n.trainTickSet(set.setNo ?? 0, today),
                onTap: onTick,
              ),
            ],
          ),
        ),
      ),
    );
  }

  /// Today's figures: as logged, or the suggestion, or a dash.
  String _today(AppLocalizations l10n, EffortScale scale, bool done) {
    final suggestion = set.suggestion;
    return done
        ? Effort.withFigures(
            l10n,
            scale,
            figuresOf(l10n, exercise, set.toJson()),
            set.rpe,
          )
        : suggestion?.load == null
        ? '–'
        : TrainFormat.set(
            suggestion!.amount ?? unitOf(exercise).fromKg(suggestion.load!),
            suggestion.reps,
          );
  }

  /// Completed sets fill with the brand gradient (FR-TRN-08), kept faint.
  static BoxDecoration _decoration(bool done) => BoxDecoration(
    borderRadius: BorderRadius.circular(10),
    gradient: done
        ? LinearGradient(
            colors: [
              for (final c in TokenGradients.brandColors)
                c.withValues(alpha: 0.16),
            ],
            stops: TokenGradients.brandStops,
          )
        : null,
    color: done ? null : TokenColors.surfaceFaint,
  );

  /// The set's number, last week's figures, today's, and the change.
  Widget _figures(AppLocalizations l10n, String today, bool done) {
    final last = set.last;
    return ExcludeSemantics(
      child: Row(
        children: [
          SizedBox(
            width: 26,
            child: Text(
              '${set.setNo}',
              style: TokenText.bodyS.copyWith(
                fontSize: 13,
                fontWeight: FontWeight.w700,
                color: done ? TokenColors.accentLight : TokenColors.textMuted,
              ),
            ),
          ),
          SizedBox(
            width: 92,
            child: Text(
              last == null ? '–' : figuresOf(l10n, exercise, last.toJson()),
              style: TokenText.bodyS.copyWith(
                fontSize: 13,
                color: TokenColors.textMuted,
              ),
            ),
          ),
          Expanded(
            child: _Today(
              today,
              done: done,
              warm: set.kind?.value == 'WARMUP',
              target: set.suggestion?.load != null,
            ),
          ),
          SizedBox(
            width: 50,
            child: _VolumeChange(set.volumeChange, unitOf(exercise)),
          ),
        ],
      ),
    );
  }
}

/// A set's figures today: as logged, or its target, in its own colour so
/// it's never taken for a logged set.
class _Today extends StatelessWidget {
  const _Today(
    this.figures, {
    required this.done,
    required this.warm,
    required this.target,
  });

  final String figures;
  final bool done;
  final bool warm;

  /// It has a suggested target.
  final bool target;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Text.rich(
      TextSpan(
        text: figures,
        style: TokenText.bodyS.copyWith(
          fontWeight: done ? FontWeight.w600 : FontWeight.w400,
          color: done
              ? TokenColors.textPrimary
              : !target
              ? TokenColors.textMuted
              : TokenColors.textTarget,
        ),
        children: [
          if (warm)
            TextSpan(
              text: '  ${l10n.trainWarmUp}',
              style: const TextStyle(fontSize: 11),
            ),
          if (!done && target)
            TextSpan(
              text: '  ${l10n.trainSuggested}',
              style: const TextStyle(fontSize: 11),
            ),
        ],
      ),
    );
  }
}

/// A logged set's volume against the same set last time.
class _VolumeChange extends StatelessWidget {
  const _VolumeChange(this.change, this.unit);

  final num? change;

  /// The exercise's unit; the change comes in kg.
  final WeightUnit unit;

  @override
  Widget build(BuildContext context) => Text(
    change == null ? '' : WeightFormat.volumeChange(change!, unit),
    textAlign: TextAlign.right,
    style: TokenText.caption.copyWith(
      fontSize: 12,
      fontWeight: FontWeight.w700,
      color: (change ?? 0) >= 0
          ? TokenColors.accentLight
          : TokenColors.statusWarning,
    ),
  );
}
