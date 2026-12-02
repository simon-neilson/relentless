import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/gradient_text.dart';
import '../../ui/sync_pill.dart';
import '../../ui/screen_background.dart';
import 'beat_last_time.dart';
import 'exercise_picker.dart';
import 'live_session.dart';
import 'rest_alerts.dart';
import 'rest_done_view.dart';
import 'rest_pill.dart';
import 'rest_timer.dart';
import 'session_prompts.dart';
import 'set_feedback.dart';
import 'quantity_controls.dart';
import 'set_flow.dart';
import 'set_quantities.dart';
import 'stepper_field.dart';
import 'train_format.dart';
import 'weight_rules.dart';

/// The one screen while training (FR-TRN-08, FR-TRN-11, SPEC §7.4): the
/// volume to beat and pace, the exercise chips, every set of the current
/// exercise beside last week's, the current set with large steppers, the next
/// exercise, and the dock with the rest timer and Complete set.
class LiveSessionScreen extends ConsumerStatefulWidget {
  const LiveSessionScreen({super.key, required this.workoutId});

  final String workoutId;

  @override
  ConsumerState<LiveSessionScreen> createState() => _LiveSessionScreenState();
}

class _LiveSessionScreenState extends ConsumerState<LiveSessionScreen> {
  Timer? _clock;
  bool _celebrate = false;

  /// How the set just logged compares with last time, shown for a few
  /// seconds.
  SetFeedback? _feedback;
  Timer? _feedbackTimer;
  late final RestAlerts _alerts = ref.read(restAlertsProvider);

  /// The session whose prompts are set, so they're set once (FR-NOT-05).
  String? _promptsSetFor;

  @override
  void initState() {
    super.initState();
    unawaited(ref.read(liveSessionProvider.notifier).open(widget.workoutId));
    unawaited(_alerts.keepAwake(true));
    // The session's running time in the header.
    _clock = Timer.periodic(const Duration(seconds: 1), (_) {
      if (mounted) setState(() {});
    });
  }

  @override
  void dispose() {
    _clock?.cancel();
    _feedbackTimer?.cancel();
    unawaited(_alerts.keepAwake(false));
    super.dispose();
  }

  /// Finish pressed on a timed set's notification: logs the set, or saves
  /// it when it was logged already, as the dock's button would.
  void _timerFinished() {
    final controller = ref.read(liveSessionProvider.notifier);
    if (!controller.ready) return;
    if (ref.read(liveSessionProvider).editingDone) {
      _save();
    } else {
      _complete();
    }
  }

  void _complete() {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final before = ref.read(liveSessionProvider).workout?.beatPrevious ?? false;
    final entryId = ref.read(liveSessionProvider).exercise?.id;
    final setNo = ref.read(liveSessionProvider).currentSetNo;
    final cue = controller.completeSet();
    if (cue == null) return;
    // How it went against the same set last time.
    final logged = ref
        .read(liveSessionProvider)
        .workout
        ?.exercises
        ?.where((e) => e.id == entryId)
        .firstOrNull;
    final feedback = logged == null || setNo == null
        ? null
        : SetFeedback.of(logged, setNo);
    _feedbackTimer?.cancel();
    setState(() => _feedback = feedback);
    if (feedback != null) {
      _feedbackTimer = Timer(const Duration(seconds: 6), () {
        if (mounted) setState(() => _feedback = null);
      });
    }
    unawaited(ref.read(restAlertsProvider).tick());
    final after = ref.read(liveSessionProvider).workout?.beatPrevious ?? false;
    if (!before && after) {
      // Passing last time's volume (FR-TRN-11).
      unawaited(HapticFeedback.heavyImpact());
      setState(() => _celebrate = true);
      Future<void>.delayed(const Duration(seconds: 2), () {
        if (mounted) setState(() => _celebrate = false);
      });
    }
    if (cue.nextLabel != null && cue.seconds > 0) {
      ref
          .read(restTimerProvider.notifier)
          .start(
            seconds: cue.seconds,
            exerciseName: cue.exerciseName,
            nextLabel: cue.nextLabel,
            notificationTitle: l10n.trainNotificationTitle,
            notificationBody: l10n.trainNotificationBody(
              cue.nextLabel!,
              cue.exerciseName,
            ),
            onLengthChanged: cue.setId == null
                ? null
                : (seconds) => controller.recordRest(cue.setId!, seconds),
          );
    }
  }

  /// Sets the prompts its type shows while it runs, as notifications that
  /// come with the app closed too (FR-NOT-05). Once per session.
  void _setPrompts(WorkoutView workout) {
    final id = workout.id;
    final start = workout.startedAt;
    if (id == null || start == null || _promptsSetFor == id) return;
    _promptsSetFor = id;
    final prompts = workout.prompts ?? const <SessionCategoryPrompt>[];
    if (prompts.isEmpty) return;
    final now = ref.read(clockProvider)();
    unawaited(
      ref
          .read(sessionPromptsProvider)
          .schedule(
            duePrompts(prompts, start: start, now: now),
            title: workout.name ?? '',
          ),
    );
  }

  /// Saves a correction to a set already logged: no rest timer.
  void _save() {
    final l10n = AppLocalizations.of(context);
    if (ref.read(liveSessionProvider.notifier).saveSet()) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(l10n.trainSetSaved)));
    }
  }

  Future<void> _finish() async {
    final l10n = AppLocalizations.of(context);
    final router = GoRouter.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final workout = ref.read(liveSessionProvider).workout;
    final done = workout?.setsDone ?? 0;
    final left = (workout?.setsPlanned ?? 0) - done;
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.trainFinishTitle),
        // Only warn about sets left out when some really are.
        content: Text(
          left > 0 ? l10n.trainFinishBody(left) : l10n.trainFinishAllDone(done),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.trainFinish),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    try {
      final finished = await ref.read(liveSessionProvider.notifier).finish();
      ref.read(restTimerProvider.notifier).dismiss();
      router.go(AppRoutes.trainSummary(finished.id!));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final state = ref.watch(liveSessionProvider);
    final workout = state.workout;
    ref.listen(liveSessionProvider.select((s) => s.error), (_, error) {
      if (error != null && error.kind != ApiProblemKind.offline) {
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(error.message(l10n))));
        ref.read(liveSessionProvider.notifier).dismissError();
      }
    });

    if (workout != null && workout.id == widget.workoutId) {
      _setPrompts(workout);
    }
    final body = workout == null || workout.id != widget.workoutId
        ? Center(
            child: state.error != null
                ? Text(state.error!.message(l10n))
                : const CircularProgressIndicator(),
          )
        : _Overview(
            state: state,
            celebrate: _celebrate,
            onTimerFinish: _timerFinished,
          );

    final controller = ref.read(liveSessionProvider.notifier);
    final setNo = state.currentSetNo;
    final lastWeek = state.currentSet?.last;
    // With this exercise done, the dock offers the next set left.
    final nextLeft = setNo == null && workout != null
        ? controller.nextLeft
        : null;
    // Every set done: the dock finishes the session.
    final allDone =
        setNo == null && nextLeft == null && (workout?.setsDone ?? 0) > 0;
    final nextName = nextLeft == null
        ? null
        : workout!.exercises![nextLeft.exercise].name ?? '';

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: Stack(
          children: [
            SafeArea(
              bottom: false,
              child: Column(
                children: [
                  _Header(
                    workout: workout,
                    now: ref.read(clockProvider)(),
                    onFinish: workout == null || state.busy ? null : _finish,
                  ),
                  AnimatedSize(
                    duration: TokenMotion.slow,
                    curve: TokenMotion.ease,
                    child: _feedback == null
                        ? const SizedBox(width: double.infinity)
                        : _SetFeedbackBanner(feedback: _feedback!),
                  ),
                  Expanded(child: body),
                ],
              ),
            ),
            Positioned(
              left: 12,
              right: 12,
              bottom: 16,
              child: SafeArea(
                top: false,
                child: _Dock(
                  label: setNo == null
                      ? nextName != null
                            ? l10n.trainGoToExercise(nextName)
                            : allDone
                            ? l10n.trainFinish
                            : l10n.trainAllSetsDone
                      : state.editingDone
                      ? l10n.trainSaveSetN(setNo)
                      : l10n.trainCompleteSet(setNo),
                  icon: setNo == null && nextLeft != null
                      ? LucideIcons.arrowRight
                      : setNo == null && allDone
                      ? LucideIcons.flag
                      : LucideIcons.check,
                  onComplete: setNo == null
                      ? nextLeft != null
                            ? () => controller.goTo(nextLeft)
                            : allDone && !state.busy
                            ? _finish
                            : null
                      : !controller.ready
                      ? null
                      : state.editingDone
                      ? _save
                      : _complete,
                ),
              ),
            ),
            RestDoneOverlay(
              lastWeek: lastWeek == null
                  ? null
                  : figuresOf(l10n, state.exercise, lastWeek.toJson()),
            ),
          ],
        ),
      ),
    );
  }
}

class _Header extends StatelessWidget {
  const _Header({
    required this.workout,
    required this.now,
    required this.onFinish,
  });

  final WorkoutView? workout;
  final DateTime now;
  final VoidCallback? onFinish;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final started = workout?.startedAt?.toLocal();
    final elapsed = started == null ? Duration.zero : now.difference(started);
    final title = workout == null
        ? ''
        : workout!.weekNo == null
        ? workout!.name ?? ''
        : l10n.trainSessionTitle(workout!.name ?? '', workout!.weekNo!);
    final subtitle = started == null
        ? ''
        : '${DateFormat('EEE d MMM · h:mm a').format(started).replaceAll('AM', 'am').replaceAll('PM', 'pm')} · '
              '${elapsed.inHours > 0 ? '${elapsed.inHours}:' : ''}${TrainFormat.clock(Duration(seconds: elapsed.inSeconds % 3600))}';
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 12, 12, 0),
      child: Row(
        children: [
          _RoundButton(
            icon: LucideIcons.chevronDown,
            label: l10n.trainMinimise,
            onTap: () => context.go(AppRoutes.train),
          ),
          Expanded(
            child: Column(
              children: [
                Text(
                  title,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TokenText.title,
                ),
                Text(
                  subtitle,
                  style: TokenText.caption.copyWith(
                    fontSize: 12,
                    color: TokenColors.textMuted,
                  ),
                ),
                // Sets kept on the phone: a quiet pill, never a warning
                // (NFR-UX-06).
                const SyncPill(padding: EdgeInsets.only(top: 4)),
              ],
            ),
          ),
          SizedBox(
            height: 40,
            child: FilledButton(
              style: FilledButton.styleFrom(
                backgroundColor: TokenColors.accentLight,
                foregroundColor: TokenColors.textOnGradient,
                minimumSize: const Size(64, 44),
                textStyle: TokenText.bodyS.copyWith(
                  fontWeight: FontWeight.w700,
                ),
              ),
              onPressed: onFinish,
              child: Text(l10n.trainFinish),
            ),
          ),
        ],
      ),
    );
  }
}

class _Overview extends ConsumerWidget {
  const _Overview({
    required this.state,
    required this.celebrate,
    required this.onTimerFinish,
  });

  final LiveSessionState state;
  final bool celebrate;

  /// Logs the open set, when its timer is finished from the notification.
  final VoidCallback onTimerFinish;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final workout = state.workout!;
    final exercises = workout.exercises ?? const [];
    final index = state.exerciseIndex.clamp(
      0,
      exercises.isEmpty ? 0 : exercises.length - 1,
    );
    final next = index + 1 < exercises.length ? exercises[index + 1] : null;
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        12,
        10,
        12,
        120,
      ).clearSystemBar(context),
      children: [
        _VolumeCard(workout: workout, celebrate: celebrate),
        const SizedBox(height: 10),
        _ExerciseChips(exercises: exercises, selected: index),
        const SizedBox(height: 10),
        if (exercises.isNotEmpty)
          _ExerciseCard(
            state: state,
            exercise: exercises[index],
            onTimerFinish: onTimerFinish,
          )
        else
          const _FirstExercise(),
        if (next != null) ...[
          const SizedBox(height: 10),
          _UpNext(exercise: next),
        ],
      ],
    );
  }
}

/// Live volume against the previous same session, and the pace (FR-TRN-11).
class _VolumeCard extends StatelessWidget {
  const _VolumeCard({required this.workout, required this.celebrate});

  final WorkoutView workout;
  final bool celebrate;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final volume = workout.volume ?? 0;
    final previous = workout.previousVolume;
    final pace = workout.pace;
    final share = previous == null || previous == 0
        ? 0.0
        : (volume / previous).clamp(0, 1).toDouble();
    final lastShare = previous == null || previous == 0 || pace?.last == null
        ? 0.0
        : (pace!.last! / previous).clamp(0, 1).toDouble();
    return AnimatedContainer(
      duration: TokenMotion.slow,
      curve: TokenMotion.ease,
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: TokenColors.borderGlass),
        boxShadow: [
          celebrate
              ? const BoxShadow(
                  color: Color(0xAA7FB2FF),
                  blurRadius: 48,
                  spreadRadius: 4,
                )
              : TokenGlow.card,
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              GradientText(
                TrainFormat.volume(volume),
                style: TokenText.displayL.copyWith(
                  fontSize: 26,
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  previous == null
                      ? l10n.trainKg
                      : l10n.trainOfLast(
                          TrainFormat.volume(previous),
                          workout.name ?? '',
                        ),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ),
              Text(
                l10n.trainSetsOf(
                  workout.setsDone ?? 0,
                  workout.setsPlanned ?? 0,
                ),
                style: TokenText.caption.copyWith(
                  fontSize: 12,
                  color: TokenColors.textMuted,
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Semantics(
            label: l10n.trainProgressSemantics((share * 100).round()),
            child: SizedBox(
              height: 8,
              child: Stack(
                children: [
                  Container(
                    decoration: BoxDecoration(
                      color: TokenColors.surfaceTrack,
                      borderRadius: BorderRadius.circular(4),
                    ),
                  ),
                  FractionallySizedBox(
                    widthFactor: lastShare,
                    child: Container(
                      decoration: BoxDecoration(
                        color: const Color(0x73A3AFCC),
                        borderRadius: BorderRadius.circular(4),
                      ),
                    ),
                  ),
                  AnimatedFractionallySizedBox(
                    duration: TokenMotion.slow,
                    curve: TokenMotion.ease,
                    widthFactor: share,
                    child: Container(
                      decoration: BoxDecoration(
                        gradient: TokenGradients.brand,
                        borderRadius: BorderRadius.circular(4),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
          if (pace?.percent != null) ...[
            const SizedBox(height: 8),
            Row(
              children: [
                _Badge(TrainFormat.percent(pace!.percent)),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    (pace.percent ?? 0) >= 0
                        ? l10n.trainAheadOfLast(
                            workout.name ?? '',
                            TrainFormat.volume(pace.last),
                          )
                        : l10n.trainBehindLast(
                            workout.name ?? '',
                            TrainFormat.volume(pace.last),
                          ),
                    style: TokenText.caption.copyWith(
                      fontSize: 12,
                      color: TokenColors.textMuted,
                    ),
                  ),
                ),
              ],
            ),
          ],
          if (workout.beatPrevious == true) ...[
            const SizedBox(height: 6),
            GradientText(
              l10n.trainBeatLastVolume,
              style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
            ),
          ],
        ],
      ),
    );
  }
}

/// "Set 3 · 80 × 8 vs 78.2 × 6 last time  +172 kg · +36.7%", for a few
/// seconds after a set is logged.
class _SetFeedbackBanner extends StatelessWidget {
  const _SetFeedbackBanner({required this.feedback});

  final SetFeedback feedback;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final f = feedback;
    final today = TrainFormat.set(f.load, f.reps);
    final colour = f.up ? TokenColors.accentLight : TokenColors.statusWarning;
    return Semantics(
      liveRegion: true,
      container: true,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 8, 12, 0),
        child: Container(
          width: double.infinity,
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
          decoration: BoxDecoration(
            color: TokenColors.surfaceGlass,
            borderRadius: BorderRadius.circular(14),
            border: Border.all(
              color: f.hasLast ? colour : TokenColors.borderGlass,
            ),
          ),
          child: Row(
            children: [
              Icon(
                !f.hasLast
                    ? LucideIcons.check
                    : f.up
                    ? LucideIcons.trendingUp
                    : LucideIcons.trendingDown,
                size: 16,
                color: f.hasLast ? colour : TokenColors.textMuted,
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  f.hasLast
                      ? l10n.trainSetFeedback(
                          f.setNo,
                          today,
                          TrainFormat.set(f.lastLoad, f.lastReps),
                        )
                      : l10n.trainSetFeedbackFirst(f.setNo, today),
                  style: TokenText.bodyS.copyWith(fontSize: 13),
                ),
              ),
              if (f.change != null) ...[
                const SizedBox(width: 8),
                Text(
                  [
                    '${TrainFormat.volumeChange(f.change!)} ${l10n.trainKg}',
                    if (f.percent != null) TrainFormat.percent(f.percent),
                  ].join(' · '),
                  style: TokenText.caption.copyWith(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                    color: colour,
                  ),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

class _Badge extends StatelessWidget {
  const _Badge(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: TokenColors.accentLight,
        borderRadius: BorderRadius.circular(10),
      ),
      child: Text(
        text,
        style: TokenText.caption.copyWith(
          fontSize: 12,
          fontWeight: FontWeight.w700,
          color: TokenColors.textOnGradient,
        ),
      ),
    );
  }
}

/// One chip per exercise, "Bench 2/4", to jump between them (FR-TRN-08).
class _ExerciseChips extends ConsumerWidget {
  const _ExerciseChips({required this.exercises, required this.selected});

  final List<ExerciseView> exercises;
  final int selected;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return SizedBox(
      height: TokenLayout.minTouchTarget,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        // The last chip adds an exercise to this session (FR-TRN-28).
        itemCount: exercises.length + 1,
        separatorBuilder: (_, _) => const SizedBox(width: 6),
        itemBuilder: (context, i) {
          if (i == exercises.length) return const _AddExerciseChip();
          final e = exercises[i];
          final active = i == selected;
          // A finished exercise shows how it went against last time.
          final change = SetFeedback.exercisePercent(e);
          return Semantics(
            selected: active,
            button: true,
            label: change == null
                ? l10n.trainChipSemantics(
                    e.name ?? '',
                    e.setsDone ?? 0,
                    e.plannedSets ?? 0,
                  )
                : l10n.trainChipDoneSemantics(
                    e.name ?? '',
                    e.setsDone ?? 0,
                    TrainFormat.percent(change),
                  ),
            excludeSemantics: true,
            child: InkWell(
              borderRadius: BorderRadius.circular(22),
              onTap: () =>
                  ref.read(liveSessionProvider.notifier).selectExercise(i),
              child: Container(
                constraints: const BoxConstraints(maxWidth: 170),
                padding: const EdgeInsets.symmetric(horizontal: 12),
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(22),
                  color: active
                      ? const Color(0x382E6BFF)
                      : const Color(0x0FFFFFFF),
                  border: Border.all(
                    color: active
                        ? const Color(0x997FB2FF)
                        : TokenColors.borderGlass,
                  ),
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Flexible(
                      child: Text(
                        e.name ?? '',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TokenText.caption.copyWith(
                          fontSize: 12,
                          fontWeight: active
                              ? FontWeight.w600
                              : FontWeight.w400,
                          color: TokenColors.textPrimary,
                        ),
                      ),
                    ),
                    const SizedBox(width: 6),
                    Text(
                      '${e.setsDone ?? 0}/${e.plannedSets ?? 0}',
                      style: TokenText.caption.copyWith(
                        fontSize: 12,
                        color: active
                            ? TokenColors.accentLight
                            : TokenColors.textMuted,
                      ),
                    ),
                    if (change != null) ...[
                      const SizedBox(width: 6),
                      Text(
                        TrainFormat.percent(change),
                        style: TokenText.caption.copyWith(
                          fontSize: 12,
                          fontWeight: FontWeight.w700,
                          color: change >= 0
                              ? TokenColors.accentLight
                              : TokenColors.statusWarning,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ),
          );
        },
      ),
    );
  }
}

/// Picks an exercise from the library and adds it to this session only
/// (FR-TRN-28).
Future<void> addExerciseToSession(BuildContext context, WidgetRef ref) async {
  final picked = await showAppSheet<ExerciseItem>(
    context: context,
    isScrollControlled: true,
    backgroundColor: TokenColors.bgBase,
    builder: (_) => const ExercisePicker(),
  );
  if (picked == null) return;
  ref.read(liveSessionProvider.notifier).addExercise(picked);
}

class _AddExerciseChip extends ConsumerWidget {
  const _AddExerciseChip();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      label: l10n.trainAddToSession,
      excludeSemantics: true,
      child: InkWell(
        key: const ValueKey('trainAddToSession'),
        borderRadius: BorderRadius.circular(22),
        onTap: () => addExerciseToSession(context, ref),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(22),
            border: Border.all(color: TokenColors.borderGlass),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(
                LucideIcons.plus,
                size: 14,
                color: TokenColors.accentLight,
              ),
              const SizedBox(width: 4),
              Text(
                l10n.trainAddToSessionShort,
                style: TokenText.caption.copyWith(
                  fontSize: 12,
                  color: TokenColors.accentLight,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// A session with nothing in it yet, such as a quick workout (FR-TRN-28).
class _FirstExercise extends ConsumerWidget {
  const _FirstExercise();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.trainFirstExerciseTitle, style: TokenText.displayM),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.trainFirstExerciseBody,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.trainAddToSession,
            onPressed: () => addExerciseToSession(context, ref),
          ),
        ],
      ),
    );
  }
}

/// The current exercise: every set beside last week's, the current one
/// expanded with steppers (FR-TRN-08).
class _ExerciseCard extends ConsumerWidget {
  const _ExerciseCard({
    required this.state,
    required this.exercise,
    required this.onTimerFinish,
  });

  final LiveSessionState state;
  final ExerciseView exercise;
  final VoidCallback onTimerFinish;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final rule = WeightRule.parse(exercise.weightRule?.value);
    final current = state.currentSetNo;
    final sets = exercise.sets ?? const <SetView>[];
    final previous = controller.stepTarget(-1);
    final next = controller.stepTarget(1);
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    // Rest is per set now (FR-TRN-27), so it sits on the current set.
    final subtitle = [
      ...?exercise.muscles,
      l10n.trainRepRange(exercise.repMin ?? 0, exercise.repMax ?? 0),
    ].join(' · ');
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
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      exercise.name ?? '',
                      style: TokenText.title.copyWith(fontSize: 16),
                    ),
                    const SizedBox(height: 2),
                    Text(subtitle, style: muted),
                  ],
                ),
              ),
              Column(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  Text.rich(
                    TextSpan(
                      text: TrainFormat.volume(exercise.volume),
                      style: TokenText.bodyS.copyWith(
                        fontWeight: FontWeight.w600,
                        fontSize: 13,
                      ),
                      children: [
                        if (exercise.previousVolume != null)
                          TextSpan(
                            text:
                                ' / ${TrainFormat.volume(exercise.previousVolume)}',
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
                      l10n.trainSameSets(
                        TrainFormat.percent(exercise.pace!.percent),
                      ),
                      style: TokenText.caption.copyWith(
                        fontSize: 11,
                        fontWeight: FontWeight.w700,
                        color: TokenColors.accentLight,
                      ),
                    ),
                ],
              ),
            ],
          ),
          const SizedBox(height: 6),
          ExcludeSemantics(
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 8),
              child: Row(
                children: [
                  SizedBox(
                    width: 26,
                    child: Text(
                      l10n.trainColumnSet.toUpperCase(),
                      style: _columnStyle,
                    ),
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
                      l10n.trainColumnChange.toUpperCase(),
                      textAlign: TextAlign.right,
                      style: _columnStyle,
                    ),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 4),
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
              ),
            const SizedBox(height: 6),
          ],
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              _PillButton(
                key: const ValueKey('trainPreviousSet'),
                icon: LucideIcons.chevronLeft,
                label: _stepLabel(l10n, previous, l10n.trainPrevious),
                onTap: previous == null
                    ? null
                    : () => controller.goTo(previous),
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
          ),
        ],
      ),
    );
  }

  /// "Set 3" within the exercise; "Previous" or "Next" into another one.
  String _stepLabel(AppLocalizations l10n, SetPlace? to, String other) =>
      to != null && to.exercise == state.exerciseIndex
      ? l10n.trainSetN(to.setNo)
      : other;

  static final _columnStyle = TokenText.label.copyWith(
    fontSize: 10.5,
    color: TokenColors.textMuted,
  );
}

class _SetRow extends StatelessWidget {
  const _SetRow({
    required this.exercise,
    required this.set,
    required this.onTap,
  });

  final ExerciseView exercise;
  final SetView set;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final done = set.done == true;
    final warm = set.kind?.value == 'WARMUP';
    final last = set.last;
    final suggestion = set.suggestion;
    final today = done
        ? figuresOf(l10n, exercise, set.toJson())
        : suggestion?.load == null
        ? '–'
        : TrainFormat.set(suggestion!.load, suggestion.reps);
    return Semantics(
      button: true,
      label: done
          ? l10n.trainSetDoneSemantics(
              set.setNo ?? 0,
              today,
              last == null ? '' : figuresOf(l10n, exercise, last.toJson()),
            )
          : l10n.trainSetToDoSemantics(set.setNo ?? 0, today),
      excludeSemantics: true,
      child: InkWell(
        borderRadius: BorderRadius.circular(10),
        onTap: onTap,
        child: Container(
          height: TokenLayout.minTouchTarget,
          padding: const EdgeInsets.symmetric(horizontal: 8),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(10),
            // Completed sets fill with the brand gradient (FR-TRN-08), kept faint.
            gradient: done
                ? LinearGradient(
                    colors: [
                      for (final c in TokenGradients.brandColors)
                        c.withValues(alpha: 0.16),
                    ],
                    stops: TokenGradients.brandStops,
                  )
                : null,
            color: done ? null : const Color(0x0AFFFFFF),
          ),
          child: Row(
            children: [
              SizedBox(
                width: 26,
                child: Text(
                  done ? '✓${set.setNo}' : '${set.setNo}',
                  style: TokenText.bodyS.copyWith(
                    fontSize: 13,
                    fontWeight: FontWeight.w700,
                    color: done
                        ? TokenColors.accentLight
                        : TokenColors.textMuted,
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
                child: Text.rich(
                  TextSpan(
                    text: today,
                    // A target has its own colour, so it's never taken for
                    // a logged set.
                    style: TokenText.bodyS.copyWith(
                      fontWeight: done ? FontWeight.w600 : FontWeight.w400,
                      color: done
                          ? TokenColors.textPrimary
                          : suggestion?.load == null
                          ? TokenColors.textMuted
                          : TokenColors.textTarget,
                    ),
                    children: [
                      if (warm)
                        TextSpan(
                          text: '  ${l10n.trainWarmUp}',
                          style: const TextStyle(fontSize: 11),
                        ),
                      if (!done && suggestion?.load != null)
                        TextSpan(
                          text: '  ${l10n.trainSuggested}',
                          style: const TextStyle(fontSize: 11),
                        ),
                    ],
                  ),
                ),
              ),
              SizedBox(
                width: 50,
                child: Text(
                  set.volumeChange == null
                      ? ''
                      : TrainFormat.volumeChange(set.volumeChange!),
                  textAlign: TextAlign.right,
                  style: TokenText.caption.copyWith(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                    color: (set.volumeChange ?? 0) >= 0
                        ? TokenColors.accentLight
                        : TokenColors.statusWarning,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _CurrentSet extends ConsumerWidget {
  const _CurrentSet({
    required this.state,
    required this.exercise,
    required this.set,
    required this.rule,
    required this.onTimerFinish,
  });

  final LiveSessionState state;
  final ExerciseView exercise;
  final SetView set;
  final WeightRule rule;
  final VoidCallback onTimerFinish;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final last = set.last;
    final suggestion = set.suggestion;
    final step = TrainFormat.load(exercise.weightStep);
    final load = state.draftLoad;
    final counted = load == null
        ? null
        : rule.counted(
            load,
            bodyweight: _bodyweight(),
            base: exercise.baseLoad,
          );
    final unit = rule.countsDifferently && counted != null
        ? l10n.trainCounts(rule.unit(l10n), TrainFormat.load(counted))
        : rule.unit(l10n);
    // What the exercise's sets record (FR-TRN-40): weight and reps get the
    // steppers, anything else its own control.
    final quantities = quantitiesOf(exercise);
    final weight = quantities.contains(SetQuantity.weight);
    final reps = quantities.contains(SetQuantity.reps);
    final suggested = !state.touched && set.done != true;
    return Container(
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: const Color(0x8C7FB2FF)),
        color: const Color(0x1A2E6BFF),
      ),
      child: Column(
        children: [
          Row(
            children: [
              SizedBox(
                width: 26,
                child: Text(
                  '${set.setNo}',
                  style: TokenText.bodyS.copyWith(
                    fontSize: 13,
                    fontWeight: FontWeight.w700,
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
                child: Text(
                  suggestion?.load == null
                      ? l10n.trainNow
                      : l10n.trainNowSuggested(
                          TrainFormat.set(suggestion!.load, suggestion.reps),
                        ),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TokenText.caption.copyWith(
                    fontSize: 12,
                    fontWeight: FontWeight.w600,
                    color: suggestion?.load == null
                        ? TokenColors.accentLight
                        : TokenColors.textTarget,
                  ),
                ),
              ),
            ],
          ),
          if (weight || reps) const SizedBox(height: 8),
          if (weight || reps)
            Row(
              children: [
                if (weight)
                  Expanded(
                    child: StepperField(
                      value: TrainFormat.load(load),
                      unit: unit,
                      suggested: suggested,
                      semanticsLabel: l10n.trainWeight,
                      decreaseLabel: l10n.trainDecreaseWeight(step),
                      increaseLabel: l10n.trainIncreaseWeight(step),
                      onStep: controller.stepLoad,
                      onTyped: controller.setLoad,
                    ),
                  ),
                if (weight && reps) const SizedBox(width: 8),
                if (reps)
                  Expanded(
                    child: StepperField(
                      value: '${state.draftReps ?? '–'}',
                      unit: l10n.trainReps,
                      decimal: false,
                      suggested: suggested,
                      semanticsLabel: l10n.trainReps,
                      decreaseLabel: l10n.trainDecreaseReps,
                      increaseLabel: l10n.trainIncreaseReps,
                      onStep: controller.stepReps,
                      onTyped: (n) => controller.setReps(n.round()),
                    ),
                  ),
              ],
            ),
          QuantityControls(
            // A fresh timer for each set.
            key: ValueKey(('timer', exercise.id, set.setNo)),
            quantities: quantities,
            seconds: state.draftSeconds,
            meters: state.draftMeters,
            count: state.draftCount,
            value: state.draftValue,
            unit: exercise.unit,
            targetSeconds: exercise.targetSeconds,
            suggested: suggested,
            onSeconds: controller.setSeconds,
            onMeters: controller.setMeters,
            onCount: controller.setCount,
            onValue: controller.setValue,
            timerWords: (
              title: exercise.name ?? l10n.trainTime,
              body: l10n.trainSetN(set.setNo ?? 1),
              pause: l10n.trainTimerPauseShort,
              resume: l10n.trainTimerResume,
              finish: l10n.trainTimerFinish,
              timeUp: l10n.trainTimerTimeUp,
            ),
            onTimerFinish: onTimerFinish,
          ),
          if (BeatLastTime.forSet(
                exercise: exercise,
                set: set,
                counted: counted,
                kind: state.draftKind,
              )
              case final beat?)
            _BeatLastTimeHint(beat: beat),
          const SizedBox(height: 6),
          Row(
            children: [
              for (final (kind, label) in [
                ('WORKING', l10n.trainWorkingSet),
                ('WARMUP', l10n.trainWarmUp),
                ('DROP', l10n.trainDropSet),
              ]) ...[
                ChoiceChip(
                  label: Text(label),
                  selected: state.draftKind == kind,
                  onSelected: (_) => controller.setKind(kind),
                  visualDensity: VisualDensity.compact,
                ),
                const SizedBox(width: 6),
              ],
            ],
          ),
          _RestAfter(seconds: state.draftRest ?? exercise.restSeconds ?? 90),
          // A set already logged: Save set in the dock puts changes right,
          // and Do again adds another like it (FR-TRN-12).
          if (set.done == true)
            Align(
              alignment: Alignment.centerRight,
              child: TextButton.icon(
                key: const ValueKey('trainDoAgain'),
                icon: const Icon(LucideIcons.repeat, size: 14),
                label: Text(l10n.trainDoAgain),
                onPressed: (exercise.sets?.length ?? 0) >= 12
                    ? null
                    : controller.repeatSet,
              ),
            ),
        ],
      ),
    );
  }

  num? _bodyweight() {
    for (final e in state.workout?.exercises ?? const <ExerciseView>[]) {
      for (final s in e.sets ?? const <SetView>[]) {
        if (s.bodyweightUsed != null) return s.bodyweightUsed;
      }
    }
    return null;
  }
}

/// On the last set to do, the reps at this weight that take the exercise
/// past last time's volume (FR-TRN-30). It follows the weight steppers.
class _BeatLastTimeHint extends StatelessWidget {
  const _BeatLastTimeHint({required this.beat});

  final BeatLastTime beat;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final text = switch (beat) {
      BeatWith(:final reps, :final previous) => l10n.trainBeatLastTimeReps(
        reps,
        TrainFormat.volume(previous),
      ),
      BeatAlready(:final previous) => l10n.trainBeatLastTimeDone(
        TrainFormat.volume(previous),
      ),
    };
    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: Semantics(
        liveRegion: true,
        child: Row(
          children: [
            const Icon(
              LucideIcons.trophy,
              size: 14,
              color: TokenColors.accentLight,
            ),
            const SizedBox(width: 6),
            Expanded(
              child: Text(
                text,
                style: TokenText.caption.copyWith(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: TokenColors.accentLight,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// The rest after the current set, ±15 s (FR-TRN-27). It starts at the rest
/// used after this set last time, and the timer starts from it.
class _RestAfter extends ConsumerWidget {
  const _RestAfter({required this.seconds});

  final int seconds;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final time = TrainFormat.clock(Duration(seconds: seconds));
    return Row(
      children: [
        const Icon(LucideIcons.timer, size: 14, color: TokenColors.textMuted),
        const SizedBox(width: 6),
        Expanded(
          child: Text(
            l10n.trainRestAfterSet,
            style: TokenText.caption.copyWith(
              fontSize: 12,
              color: TokenColors.textMuted,
            ),
          ),
        ),
        IconButton(
          tooltip: l10n.trainLessRest,
          icon: const Icon(LucideIcons.minus, size: 16),
          onPressed: seconds <= 0 ? null : () => controller.stepRest(-1),
        ),
        Semantics(
          label: '${l10n.trainRestAfterSet} $time',
          excludeSemantics: true,
          child: Text(
            time,
            style: TokenText.bodyS.copyWith(
              fontSize: 14,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
        IconButton(
          tooltip: l10n.trainMoreRest,
          icon: const Icon(LucideIcons.plus, size: 16),
          onPressed: seconds >= LiveSessionController.maxRest
              ? null
              : () => controller.stepRest(1),
        ),
      ],
    );
  }
}

class _PillButton extends StatelessWidget {
  const _PillButton({
    super.key,
    required this.icon,
    required this.label,
    required this.onTap,
    this.trailing = false,
  });

  final IconData icon;
  final String label;
  final VoidCallback? onTap;
  final bool trailing;

  @override
  Widget build(BuildContext context) {
    final children = [
      Icon(icon, size: 14),
      const SizedBox(width: 4),
      Text(
        label,
        style: TokenText.bodyS.copyWith(
          fontSize: 13,
          fontWeight: FontWeight.w600,
        ),
      ),
    ];
    return Opacity(
      opacity: onTap == null ? 0.4 : 1,
      child: Material(
        color: const Color(0x0FFFFFFF),
        shape: const StadiumBorder(),
        child: InkWell(
          customBorder: const StadiumBorder(),
          onTap: onTap,
          child: Container(
            height: TokenLayout.minTouchTarget,
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: trailing ? children.reversed.toList() : children,
            ),
          ),
        ),
      ),
    );
  }
}

/// The next exercise with last week's sets (FR-TRN-08).
class _UpNext extends StatelessWidget {
  const _UpNext({required this.exercise});

  final ExerciseView exercise;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final last = exercise.lastTime ?? const [];
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(
        color: const Color(0x08FFFFFF),
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(color: const Color(0x1FA0BEFF)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  l10n.trainUpNext(exercise.name ?? ''),
                  style: TokenText.bodyS.copyWith(
                    fontSize: 13,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              if (exercise.previousVolume != null)
                Text(
                  l10n.trainLastVolume(
                    TrainFormat.volume(exercise.previousVolume),
                  ),
                  style: TokenText.caption.copyWith(
                    fontSize: 12,
                    color: TokenColors.textMuted,
                  ),
                ),
            ],
          ),
          const SizedBox(height: 4),
          Text(
            last.isEmpty
                ? l10n.trainNoHistory
                : l10n.trainLastWeekSets(
                    last
                        .map((s) => figuresOf(l10n, exercise, s.toJson()))
                        .join(' · '),
                  ),
            style: TokenText.caption.copyWith(
              fontSize: 12,
              color: TokenColors.textMuted,
            ),
          ),
        ],
      ),
    );
  }
}

/// Whether the live session shows the mic for logging a set by voice
/// (FR-TRN-10). Off until voice logging of sets works.
const voiceSets = false;

/// The rest timer and Complete set (and later voice logging), within thumb
/// reach.
class _Dock extends StatelessWidget {
  const _Dock({
    required this.label,
    required this.onComplete,
    this.icon = LucideIcons.check,
  });

  final String label;
  final VoidCallback? onComplete;
  final IconData icon;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      children: [
        const RestPill(compact: true),
        const SizedBox(width: 8),
        Expanded(
          child: Semantics(
            button: true,
            enabled: onComplete != null,
            child: Opacity(
              opacity: onComplete == null ? 0.4 : 1,
              child: Material(
                shape: const StadiumBorder(),
                clipBehavior: Clip.antiAlias,
                child: Ink(
                  height: 60,
                  decoration: const ShapeDecoration(
                    shape: StadiumBorder(),
                    gradient: TokenGradients.brand,
                    shadows: [TokenGlow.action],
                  ),
                  child: InkWell(
                    onTap: onComplete,
                    child: Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Icon(icon, size: 18, color: TokenColors.textOnGradient),
                        const SizedBox(width: 8),
                        Text(
                          label,
                          style: TokenText.body.copyWith(
                            fontWeight: FontWeight.w700,
                            color: TokenColors.textOnGradient,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
        // The mic for logging a set by voice (FR-TRN-10) stays hidden until
        // it does more than say it's coming (app review, recommendation 4).
        if (voiceSets) ...[
          const SizedBox(width: 8),
          Tooltip(
            message: l10n.trainVoiceLater,
            child: _RoundButton(
              icon: LucideIcons.mic,
              label: l10n.trainLogByVoice,
              size: 60,
              onTap: () => ScaffoldMessenger.of(context)
                  .showSnackBar(SnackBar(content: Text(l10n.trainVoiceLater))),
            ),
          ),
        ],
      ],
    );
  }
}

class _RoundButton extends StatelessWidget {
  const _RoundButton({
    required this.icon,
    required this.label,
    required this.onTap,
    this.size = TokenLayout.minTouchTarget,
  });

  final IconData icon;
  final String label;
  final VoidCallback onTap;
  final double size;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      label: label,
      excludeSemantics: true,
      child: Material(
        color: const Color(0xEB0C1634),
        shape: CircleBorder(side: BorderSide(color: TokenColors.borderGlass)),
        child: InkWell(
          customBorder: const CircleBorder(),
          onTap: onTap,
          child: SizedBox.square(
            dimension: size,
            child: Icon(icon, size: 20, color: TokenColors.textPrimary),
          ),
        ),
      ),
    );
  }
}
