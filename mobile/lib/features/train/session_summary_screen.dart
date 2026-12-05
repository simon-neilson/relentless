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

part 'session_summary_figures.dart';
part 'session_summary_exercises.dart';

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
