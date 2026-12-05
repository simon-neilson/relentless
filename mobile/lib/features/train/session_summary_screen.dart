import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:share_plus/share_plus.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/gradient_text.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../log/day_data.dart';
import '../log/entry_sheet.dart';
import '../log/log_settings.dart';
import '../log/undo.dart';
import 'effort.dart';
import 'session_edit_sheet.dart';
import 'session_kinds_providers.dart';
import 'session_review.dart';
import 'set_edit_sheet.dart';
import 'set_quantities.dart';
import 'train_features.dart';
import 'train_format.dart';
import 'weight_units.dart';
import 'training_providers.dart';

/// The finished session (FR-TRN-13, FR-TRN-14): volume against last time,
/// duration, sets and calories, the coach's review (FR-COACH-03), each
/// exercise against last time, and the personal records.
///
/// Opened from Sessions ([fromList], FR-TRN-25), it's where a past session is
/// looked at and fixed: its sets, and through its log entry its date, time or
/// the session itself. It closes with [SessionDeleted] when the session goes.
///
/// A session whose type has a headline total (FR-TRN-40) leads with it, and
/// is compared with last time on it, instead of on volume. One whose type
/// records no weight and has no headline, such as study, leads with its
/// minutes, with no comparison, and shows no volume or kg.
class SessionSummaryScreen extends ConsumerWidget {
  const SessionSummaryScreen({
    super.key,
    required this.workoutId,
    this.fromList = false,
  });

  final String workoutId;
  final bool fromList;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final workout = ref.watch(workoutProvider(workoutId));
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          child: switch (workout) {
            AsyncData(:final value) when value.summary != null => _Summary(
              workout: value,
              fromList: fromList,
            ),
            AsyncError(:final error) => Padding(
              padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
              child: Column(
                children: [
                  ErrorMessage(ApiProblem.from(error).message(l10n)),
                  TextButton(
                    onPressed: () => ref.invalidate(workoutProvider(workoutId)),
                    child: Text(l10n.tryAgain),
                  ),
                ],
              ),
            ),
            _ => const Center(child: CircularProgressIndicator()),
          },
        ),
      ),
    );
  }
}

/// What closing a session opened from Sessions did: it deleted the session,
/// through its log entry when [edit] is set, so the list can offer Undo.
class SessionDeleted {
  const SessionDeleted(this.edit);

  final EntryEdit? edit;
}

class _Summary extends ConsumerWidget {
  const _Summary({required this.workout, required this.fromList});

  final WorkoutView workout;
  final bool fromList;

  /// Fixes a set (FR-TRN-25); the server works the session out again.
  Future<void> _editSet(
    BuildContext context,
    WidgetRef ref,
    ExerciseView exercise,
    SetView set,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final changed = await editSet(
      context,
      workoutId: workout.id!,
      exercise: exercise,
      set: set,
      where: whereSetWasDone(context, workout),
    );
    if (changed is! SetChanged) return;
    ref.invalidate(workoutProvider(workout.id!));
    showSetUndo(
      messenger,
      l10n,
      changed,
      onUndone: () => ref.invalidate(workoutProvider(workout.id!)),
    );
  }

  /// Opens the session to change or delete it (FR-TRN-25): its name, type,
  /// times and notes, and Delete, which asks first. From Sessions, a delete
  /// closes the summary so the list offers Undo; just finished, it goes to
  /// the category's screen and offers Undo there.
  Future<void> _editSession(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final navigator = Navigator.of(context);
    final router = GoRouter.of(context);
    final result = await editSession(context, workout);
    if (result == null || !context.mounted) return;
    ref.read(entriesChangedProvider.notifier).changed();
    if (result is SessionDeleted) {
      if (fromList) {
        navigator.pop(result);
        return;
      }
      showUndoToast(
        context,
        ref,
        message: l10n.trainSessionDeleted,
        changesetId: result.edit?.result.changesetId,
        seconds:
            result.edit?.result.undoSeconds ??
            (ref.read(logSettingsProvider).value ?? const LogSettings())
                .undoSeconds,
      );
      router.go(AppRoutes.train);
      return;
    }
    ref.invalidate(workoutProvider(workout.id!));
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(l10n.logEntrySaved)));
  }

  String _shareText(AppLocalizations l10n, _Comparison comparison) {
    final s = workout.summary!;
    final percent = comparison.percent;
    final lines = [
      _title(l10n),
      '${comparison.value} ${comparison.unit(l10n)}'
          '${percent == null ? '' : ' (${TrainFormat.percent(percent)})'}',
      for (final e in s.byExercise ?? const <ExerciseTotal>[])
        '${e.name}: '
            '${WeightFormat.volume(e.volume, exerciseUnit(workout, e.exerciseId, comparison.weightUnit))}'
            '${e.percentChange == null ? '' : ' ${TrainFormat.percent(e.percentChange)}'}',
    ];
    return lines.join('\n');
  }

  String _title(AppLocalizations l10n) => workout.weekNo == null
      ? workout.name ?? ''
      : l10n.trainWeekSession(workout.weekNo!, workout.name ?? '');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final s = workout.summary!;
    // Finished offline: worked out on the phone until the server has it.
    final onPhone = ref.watch(finishedOnPhoneProvider(workout.id!));
    final categories = ref.watch(sessionCategoriesProvider);
    final weights = showsWeights(workout, categories) ?? true;
    final kind = kindOf(categories.value ?? const [], workout.sessionTypeId);
    // The session's totals show in the gym-weights default, an exercise's
    // in its own unit (FR-TRN-49).
    final gymUnit = ref.watch(gymWeightUnitProvider);
    final comparison = _Comparison(
      workout,
      weights: weights,
      weightUnit: gymUnit,
    );
    final byExercise = s.byExercise ?? const <ExerciseTotal>[];
    return Column(
      children: [
        Expanded(
          child: ListView(
            padding: EdgeInsets.fromLTRB(16, fromList ? 4 : 20, 16, 16),
            children: [
              _Heading(
                title: _title(l10n),
                start: workout.startedAt!.toLocal(),
                end: (workout.endedAt ?? workout.startedAt!).toLocal(),
                fromList: fromList,
              ),
              const SizedBox(height: 12),
              _AgainstLastTime(comparison),
              const SizedBox(height: 12),
              _Tiles(
                summary: s,
                onPhone: onPhone,
                weights: weights,
                // The hero has the minutes when there's no other figure.
                duration: weights || comparison.headline != null,
                // A session whose type burns nothing has no burn to show.
                burns: s.activeKcal != null || kind?.type.burnsEnergy != false,
              ),
              if (workout.notes case final notes? when notes.isNotEmpty) ...[
                const SizedBox(height: 12),
                _Card(
                  label: l10n.trainNotes,
                  children: [
                    const SizedBox(height: 6),
                    Text(notes, style: TokenText.bodyS),
                  ],
                ),
              ],
              if (onPhone) ...[
                const SizedBox(height: 10),
                const _OnPhoneNote(),
              ],
              const SizedBox(height: 12),
              _Card(
                label: l10n.trainCoachReview,
                children: [
                  const SizedBox(height: 8),
                  SessionReview(
                    sessionId: workout.id!,
                    justFinished: !fromList,
                    onPhone: onPhone,
                  ),
                ],
              ),
              if (weights || byExercise.isNotEmpty) ...[
                const SizedBox(height: 12),
                _byExercise(context, ref, byExercise, gymUnit),
              ],
              ..._closing(l10n, s, gymUnit),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 20),
          child: _actions(context, ref, comparison),
        ),
      ],
    );
  }

  /// Records, the burn just added to today, and a finished block.
  List<Widget> _closing(
    AppLocalizations l10n,
    WorkoutViewSummary s,
    WeightUnit gymUnit,
  ) => [
    if ((s.records ?? const []).isNotEmpty) ...[
      const SizedBox(height: 12),
      _Card(
        label: l10n.trainRecords(s.records!.length),
        children: [
          for (final r in s.records!)
            _RecordLine(recordText(l10n, r, workout, gymUnit)),
        ],
      ),
    ],
    // The tile has the figure; "added to today's" is for just now.
    if (s.activeKcal case final kcal? when !fromList) ...[
      const SizedBox(height: 12),
      _KcalAdded(kcal: kcal, source: s.kcalSource?.value),
    ],
    if (s.blockComplete == true) ...[
      const SizedBox(height: 12),
      Text(
        l10n.trainBlockComplete,
        style: TokenText.bodyS.copyWith(color: TokenColors.accentLight),
      ),
    ],
  ];

  /// The exercises done, each with its sets to fix.
  Widget _byExercise(
    BuildContext context,
    WidgetRef ref,
    List<ExerciseTotal> byExercise,
    WeightUnit gymUnit,
  ) {
    final l10n = AppLocalizations.of(context);
    return _Card(
      label: l10n.trainByExercise,
      children: [
        for (final e in byExercise) ...[
          _ExerciseLine(
            e,
            unit: exerciseUnit(workout, e.exerciseId, gymUnit),
            onTap: e.exerciseId == null
                ? null
                : () => context.push(AppRoutes.trainExercise(e.exerciseId!)),
          ),
          _SetPills(
            exercises: [
              for (final x in workout.exercises ?? const <ExerciseView>[])
                if (x.exerciseId == e.exerciseId) x,
            ],
            onTap: (exercise, set) => _editSet(context, ref, exercise, set),
          ),
        ],
      ],
    );
  }

  /// Share, and edit or done.
  Widget _actions(BuildContext context, WidgetRef ref, _Comparison comparison) {
    final l10n = AppLocalizations.of(context);
    return Row(
      children: [
        SizedBox(
          height: 52,
          child: OutlinedButton.icon(
            icon: const Icon(LucideIcons.share, size: 16),
            label: Text(l10n.trainShare),
            onPressed: () => SharePlus.instance.share(
              ShareParams(text: _shareText(l10n, comparison)),
            ),
          ),
        ),
        const SizedBox(width: 10),
        // Just finished, it can be put right or deleted here too.
        if (!fromList) ...[
          SizedBox.square(
            dimension: 52,
            child: IconButton.outlined(
              key: const ValueKey('trainEditJustFinished'),
              tooltip: l10n.trainEditSession,
              icon: const Icon(LucideIcons.pencil, size: 18),
              onPressed: () => _editSession(context, ref),
            ),
          ),
          const SizedBox(width: 10),
        ],
        Expanded(
          child: fromList
              ? GradientButton(
                  label: l10n.trainEditSession,
                  onPressed: () => _editSession(context, ref),
                )
              : GradientButton(
                  label: l10n.trainDone,
                  onPressed: () => context.go(AppRoutes.train),
                ),
        ),
      ],
    );
  }
}

/// The date or "Session complete", the session's name, and when it ran.
class _Heading extends StatelessWidget {
  const _Heading({
    required this.title,
    required this.start,
    required this.end,
    required this.fromList,
  });

  final String title;
  final DateTime start;
  final DateTime end;
  final bool fromList;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final time = DateFormat('h:mm');
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (fromList)
          Align(
            alignment: Alignment.centerLeft,
            child: IconButton(
              icon: const Icon(LucideIcons.chevronLeft),
              tooltip: MaterialLocalizations.of(context).backButtonTooltip,
              onPressed: () => Navigator.of(context).maybePop(),
            ),
          ),
        SectionLabel(
          fromList
              ? DateFormat('EEE d MMM').format(start)
              : l10n.trainSessionComplete,
        ),
        const SizedBox(height: 2),
        Semantics(
          header: true,
          child: Text(title, style: TokenText.displayL.copyWith(fontSize: 26)),
        ),
        Text(
          '${DateFormat('EEE d MMM').format(start)} · ${time.format(start)} – '
          '${time.format(end)} ${DateFormat('a').format(end).toLowerCase()}',
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );
  }
}

/// The session against last time: on its type's headline total when it has
/// one (FR-TRN-40), otherwise on volume.
class _Comparison {
  _Comparison(
    this.workout, {
    this.weights = true,
    this.weightUnit = WeightUnit.kg,
  }) : headline = TrainFeatures.quantities ? workout.summary!.headline : null;

  final WorkoutView workout;

  /// The unit the session's volume shows in.
  final WeightUnit weightUnit;
  final WorkoutViewSummaryHeadline? headline;

  /// Whether the session is weights; one that isn't, with no headline, is
  /// its minutes, with nothing to compare (FR-TRN-40).
  final bool weights;

  bool get _minutes => headline == null && !weights;

  /// Last time's figure, if there was a last time.
  num? get previous => switch (headline) {
    final h? => h.previousValue,
    null when _minutes => null,
    null => workout.previousVolume,
  };

  bool get beat => switch (headline) {
    final h? => _beats(h),
    null => !_minutes && workout.beatPrevious == true,
  };

  /// Against last time, in percent; null with nothing to compare.
  num? get percent => switch (headline) {
    final h? => _change(h),
    null when _minutes => null,
    null => workout.summary!.percentChange,
  };

  String get value => switch (headline) {
    final h? => TrainFormat.load(h.value),
    null when _minutes => '${workout.summary!.durationMinutes ?? 0}',
    null => WeightFormat.volume(workout.volume, weightUnit),
  };

  String unit(AppLocalizations l10n) => switch (headline) {
    final h? => h.unit ?? '',
    null when _minutes => l10n.trainMinutesUnit,
    null => weightUnit.symbol(l10n),
  };

  /// How far toward last time's [previous] figure it got, 1 when it matched.
  double share(num previous) => switch (headline) {
    final h? => _share(h),
    null => ((workout.volume ?? 0) / previous).toDouble(),
  };

  /// Last time's [previous] figure in words.
  String lastTime(AppLocalizations l10n, num previous) => switch (headline) {
    final h? => l10n.trainLastTimeHeadline(
      h.name ?? '',
      TrainFormat.load(previous),
      h.unit ?? '',
    ),
    null when workout.weekNo != null && workout.weekNo! > 1 =>
      l10n.trainLastSessionWeek(
        workout.name ?? '',
        workout.weekNo! - 1,
        WeightFormat.volume(previous, weightUnit),
        weightUnit.symbol(l10n),
      ),
    null => l10n.trainLastSession(
      workout.name ?? '',
      WeightFormat.volume(previous, weightUnit),
      weightUnit.symbol(l10n),
    ),
  };

  /// Whether [h] beat last time, in the direction its type counts as better.
  static bool _beats(WorkoutViewSummaryHeadline h) {
    final value = h.value, previous = h.previousValue;
    if (value == null || previous == null) return false;
    return switch (h.better) {
      'LESS' => value < previous,
      'MORE' => value > previous,
      _ => false,
    };
  }

  /// [h] against last time, in percent; null with nothing to compare.
  static num? _change(WorkoutViewSummaryHeadline h) {
    final value = h.value, previous = h.previousValue;
    if (value == null || previous == null || previous == 0) return null;
    if (h.better != 'MORE' && h.better != 'LESS') return null;
    return (value - previous) / previous * 100;
  }

  /// How far toward last time's figure [h] got, 1 when it matched.
  static double _share(WorkoutViewSummaryHeadline h) {
    final value = h.value ?? 0, previous = h.previousValue ?? 0;
    if (h.better == 'LESS') {
      return value <= 0 ? 0 : (previous / value).toDouble();
    }
    return previous <= 0 ? 0 : (value / previous).toDouble();
  }
}

/// The hero card: whether it beat last time, the figure and the change, and
/// a bar toward last time's figure.
class _AgainstLastTime extends StatelessWidget {
  const _AgainstLastTime(this.comparison);

  final _Comparison comparison;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final previous = comparison.previous;
    final percent = comparison.percent;
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(TokenRadius.card),
        border: Border.all(color: TokenColors.borderGlass),
        boxShadow: const [TokenGlow.card],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (previous != null)
            comparison.beat
                ? GradientText(
                    l10n.trainBeatLastWeek,
                    style: TokenText.bodyS.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  )
                : Text(l10n.trainShortOfLastWeek, style: muted),
          const SizedBox(height: 10),
          Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Expanded(
                child: Text.rich(
                  TextSpan(
                    text: comparison.value,
                    style: TokenText.displayXL.copyWith(fontSize: 40),
                    children: [
                      TextSpan(
                        text: ' ${comparison.unit(l10n)}',
                        style: TokenText.body.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
              if (percent != null) _PercentPill(percent),
            ],
          ),
          if (previous != null && previous > 0) ...[
            const SizedBox(height: 10),
            _TargetBar(share: comparison.share(previous)),
            const SizedBox(height: 8),
            Text(
              comparison.lastTime(l10n, previous),
              style: TokenText.caption.copyWith(
                fontSize: 12,
                color: TokenColors.textMuted,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// The change against last time, in percent, on a pill.
class _PercentPill extends StatelessWidget {
  const _PercentPill(this.percent);

  final num percent;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
    decoration: BoxDecoration(
      color: TokenColors.accentLight,
      borderRadius: BorderRadius.circular(14),
    ),
    child: Text(
      TrainFormat.percent(percent),
      style: TokenText.bodyS.copyWith(
        fontWeight: FontWeight.w700,
        color: TokenColors.textOnGradient,
      ),
    ),
  );
}

/// Duration, sets, distance or count when the session has them, and the
/// active burn, which a session finished offline has once it's back online.
class _Tiles extends StatelessWidget {
  const _Tiles({
    required this.summary,
    required this.onPhone,
    this.weights = true,
    this.duration = true,
    this.burns = true,
  });

  final WorkoutViewSummary summary;
  final bool onPhone;

  /// Whether the session is weights: one that isn't shows sets only when it
  /// has some.
  final bool weights;

  /// Whether to show its length, which the hero shows when it has nothing
  /// else to lead with.
  final bool duration;

  /// Whether its type burns energy, so its active burn has a place.
  final bool burns;

  /// The distance covered, else the count, when the session has one.
  static Widget? _quantityTile(AppLocalizations l10n, SetTotals? totals) {
    if ((totals?.meters ?? 0) > 0) {
      return _Tile(
        label: l10n.trainDistance,
        value: TrainFormat.distance(totals!.meters),
      );
    }
    if ((totals?.count ?? 0) > 0) {
      return _Tile(label: l10n.trainCount, value: '${totals!.count}');
    }
    return null;
  }

  /// The active burn, or when it comes once a session finished offline is
  /// back online.
  String _active(AppLocalizations l10n) {
    if (summary.activeKcal case final kcal?) return l10n.trainKcal(kcal);
    return onPhone ? l10n.trainKcalWhenOnline : '–';
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final s = summary;
    final totals = TrainFeatures.quantities ? s.quantities : null;
    final tiles = <Widget>[
      if (duration)
        _Tile(
          label: l10n.trainDuration,
          value: l10n.trainMinutes(s.durationMinutes ?? 0),
        ),
      if (weights || (s.sets ?? 0) > 0)
        _Tile(label: l10n.trainSets, value: '${s.sets ?? 0}'),
      ?_quantityTile(l10n, totals),
      if (burns) _Tile(label: l10n.trainActive, value: _active(l10n)),
    ];
    if (tiles.isEmpty) return const SizedBox.shrink();
    return Row(
      children: [
        for (final (i, tile) in tiles.indexed) ...[
          if (i > 0) const SizedBox(width: 8),
          tile,
        ],
      ],
    );
  }
}

/// Says a session finished offline is worked out once it's back online.
class _OnPhoneNote extends StatelessWidget {
  const _OnPhoneNote();

  @override
  Widget build(BuildContext context) => _IconLine(
    icon: LucideIcons.cloudOff,
    colour: TokenColors.textMuted,
    text: AppLocalizations.of(context).trainSummaryOnPhone,
  );
}

/// The active burn added to today's, and where it came from.
class _KcalAdded extends StatelessWidget {
  const _KcalAdded({required this.kcal, required this.source});

  final int kcal;
  final String? source;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _IconLine(
      icon: LucideIcons.check,
      colour: TokenColors.accentLight,
      alignment: CrossAxisAlignment.center,
      text: switch (source) {
        'WATCH' => l10n.trainKcalFromWatch(kcal),
        'COACH' => l10n.trainKcalFromCoach(kcal),
        'LEARNED' => l10n.trainKcalLearned(kcal),
        _ => l10n.trainKcalEstimated(kcal),
      },
    );
  }
}

/// A small icon beside a muted caption.
class _IconLine extends StatelessWidget {
  const _IconLine({
    required this.icon,
    required this.colour,
    required this.text,
    this.alignment = CrossAxisAlignment.start,
  });

  final IconData icon;
  final Color colour;
  final String text;

  /// Where the icon sits beside text that wraps.
  final CrossAxisAlignment alignment;

  @override
  Widget build(BuildContext context) => Row(
    crossAxisAlignment: alignment,
    children: [
      Icon(icon, size: 16, color: colour),
      const SizedBox(width: 8),
      Expanded(
        child: Text(
          text,
          style: TokenText.caption.copyWith(
            fontSize: 12,
            color: TokenColors.textMuted,
          ),
        ),
      ),
    ],
  );
}

/// An exercise's volume, and its change against last time.
class _ExerciseLine extends StatelessWidget {
  const _ExerciseLine(this.total, {required this.unit, this.onTap});

  final ExerciseTotal total;

  /// The exercise's unit; its volume comes in kg.
  final WeightUnit unit;

  /// Opens the exercise's page (FR-TRN-47).
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final e = total;
    return Padding(
      padding: const EdgeInsets.only(top: 6),
      child: Row(
        children: [
          Expanded(
            child: InkWell(
              onTap: onTap,
              child: Text.rich(
                TextSpan(
                  text: e.name ?? '',
                  children: [
                    if (onTap != null)
                      const TextSpan(
                        text: ' ›',
                        style: TextStyle(color: TokenColors.accentLight),
                      ),
                  ],
                ),
                style: TokenText.bodyS.copyWith(fontSize: 13),
              ),
            ),
          ),
          Text.rich(
            TextSpan(
              text: WeightFormat.volume(e.volume, unit),
              style: TokenText.bodyS.copyWith(fontSize: 13),
              children: [
                if (e.percentChange case final change?)
                  TextSpan(
                    text: '  ${TrainFormat.percent(change)}',
                    style: TextStyle(
                      fontWeight: FontWeight.w700,
                      color: change >= 0
                          ? TokenColors.accentLight
                          : TokenColors.statusWarning,
                    ),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// A personal record, beside a trophy.
class _RecordLine extends StatelessWidget {
  const _RecordLine(this.text);

  final String text;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.only(top: 8),
    child: Row(
      children: [
        Container(
          width: 28,
          height: 28,
          decoration: const BoxDecoration(
            shape: BoxShape.circle,
            gradient: LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: TokenGradients.brandColors,
              stops: TokenGradients.brandStops,
            ),
          ),
          child: const Icon(
            LucideIcons.trophy,
            size: 14,
            color: TokenColors.textOnGradient,
          ),
        ),
        const SizedBox(width: 10),
        Expanded(
          child: Text(
            text,
            style: TokenText.bodyS.copyWith(fontSize: 13, height: 1.35),
          ),
        ),
      ],
    ),
  );
}

/// A record in words: "Unilateral Bench Machine · 98.2 × 8 · most reps at 98.2 kg".
///
/// An exercise's record shows in its unit, the session's volume in
/// [gymUnit] (FR-TRN-49).
String recordText(
  AppLocalizations l10n,
  RecordView r,
  WorkoutView workout, [
  WeightUnit gymUnit = WeightUnit.kg,
]) {
  final name = r.exerciseName ?? workout.name ?? '';
  final unit = exerciseUnit(workout, r.exerciseId, gymUnit);
  final symbol = unit.symbol(l10n);
  final set = _setOf(r, workout, unit, l10n);
  return switch (r.kind?.value) {
    'HEAVIEST_LOAD' => l10n.trainRecordHeaviest(
      name,
      WeightFormat.load(r.value, unit),
      symbol,
    ),
    'BEST_E1RM' => l10n.trainRecordE1rm(
      name,
      set ?? '',
      WeightFormat.load(r.value, unit),
      symbol,
    ),
    'MOST_REPS_AT_LOAD' => l10n.trainRecordReps(
      name,
      TrainFormat.set(loadIn(r.atLoad, unit), r.value?.round()),
      WeightFormat.load(r.atLoad, unit),
      symbol,
    ),
    'EXERCISE_VOLUME' => l10n.trainRecordExerciseVolume(
      name,
      WeightFormat.volume(r.value, unit),
      symbol,
    ),
    _ => l10n.trainRecordSessionVolume(
      workout.name ?? '',
      WeightFormat.volume(r.value, gymUnit),
      gymUnit.symbol(l10n),
    ),
  };
}

/// The unit [exerciseId]'s weights are in, in [workout]; [fallback] when
/// it isn't there.
WeightUnit exerciseUnit(
  WorkoutView workout,
  String? exerciseId,
  WeightUnit fallback,
) {
  for (final e in workout.exercises ?? const <ExerciseView>[]) {
    if (e.exerciseId == exerciseId && exerciseId != null) {
      return WeightUnit.from(e.weightUnit) ?? fallback;
    }
  }
  return fallback;
}

String? _setOf(
  RecordView r,
  WorkoutView workout,
  WeightUnit unit,
  AppLocalizations l10n,
) {
  for (final e in workout.exercises ?? const <ExerciseView>[]) {
    for (final s in e.sets ?? const <SetView>[]) {
      if (s.id != null && s.id == r.setId) {
        final typed = typedOf(s.toJson());
        return TrainFormat.set(
          typed.amount,
          s.reps,
          unit: typed.unit == unit ? null : typed.unit.symbol(l10n),
        );
      }
    }
  }
  return null;
}

/// An exercise's done sets as pills ("98.2 × 8"), each opening the set to
/// fix it (FR-TRN-25). Warm-ups show muted.
class _SetPills extends ConsumerWidget {
  const _SetPills({required this.exercises, required this.onTap});

  final List<ExerciseView> exercises;
  final void Function(ExerciseView exercise, SetView set) onTap;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final scale = ref.watch(effortScaleProvider);
    String figures(ExerciseView e, SetView set) => Effort.withFigures(
      AppLocalizations.of(context),
      scale,
      figuresOf(AppLocalizations.of(context), e, set.toJson()),
      set.rpe,
    );
    final l10n = AppLocalizations.of(context);
    final pills = [
      for (final e in exercises)
        for (final set in e.sets ?? const <SetView>[])
          if (set.done == true && set.id != null) (e, set),
    ];
    if (pills.isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: 6, bottom: 2),
      child: Wrap(
        spacing: 6,
        runSpacing: 6,
        children: [
          for (final (e, set) in pills)
            Semantics(
              button: true,
              excludeSemantics: true,
              label: l10n.trainEditSetSemantics(
                set.setNo ?? 0,
                e.name ?? '',
                figures(e, set),
              ),
              child: Material(
                color: TokenColors.surfacePill,
                borderRadius: BorderRadius.circular(TokenRadius.chip),
                child: InkWell(
                  borderRadius: BorderRadius.circular(TokenRadius.chip),
                  onTap: () => onTap(e, set),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 12,
                      vertical: 10,
                    ),
                    child: Text(
                      figures(e, set),
                      style: TokenText.caption.copyWith(
                        fontSize: 12,
                        fontFeatures: const [FontFeature.tabularFigures()],
                        color: set.kind?.value == 'WARMUP'
                            ? TokenColors.textMuted
                            : TokenColors.textPrimary,
                      ),
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class _TargetBar extends StatelessWidget {
  const _TargetBar({required this.share});

  final double share;

  @override
  Widget build(BuildContext context) {
    final filled = share.clamp(0.0, 1.0);
    final tick = share <= 0 ? 1.0 : (1 / share).clamp(0.0, 1.0);
    return SizedBox(
      height: 18,
      child: LayoutBuilder(
        builder: (context, box) => Stack(
          alignment: Alignment.centerLeft,
          children: [
            Container(
              height: 10,
              decoration: BoxDecoration(
                color: TokenColors.surfaceTrack,
                borderRadius: BorderRadius.circular(5),
              ),
            ),
            Container(
              height: 10,
              width: box.maxWidth * filled,
              decoration: BoxDecoration(
                gradient: TokenGradients.brand,
                borderRadius: BorderRadius.circular(5),
              ),
            ),
            if (share > 1)
              Positioned(
                left: box.maxWidth * tick - 1,
                child: Container(
                  width: 2,
                  height: 18,
                  color: TokenColors.textOnGradient,
                ),
              ),
          ],
        ),
      ),
    );
  }
}

class _Tile extends StatelessWidget {
  const _Tile({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        decoration: BoxDecoration(
          color: TokenColors.surfaceGlass,
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          border: Border.all(color: TokenColors.borderGlass),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              label,
              style: TokenText.caption.copyWith(
                fontSize: 12,
                color: TokenColors.textMuted,
              ),
            ),
            FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(
                value,
                style: TokenText.displayM.copyWith(fontSize: 19),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.label, required this.children});

  final String label;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(TokenRadius.card),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [SectionLabel(label), ...children],
      ),
    );
  }
}
