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
import '../../ui/sync_pill.dart';
import '../../ui/screen_background.dart';
import '../money/money_check_in.dart';
import 'auto_adjust.dart';
import 'live_overview.dart';
import 'live_session.dart';
import 'rest_alerts.dart';
import 'rest_done_view.dart';
import 'rest_pill.dart';
import 'rest_timer.dart';
import 'session_kinds_providers.dart';
import 'session_notice_controller.dart';
import 'session_prompts.dart';
import 'set_feedback.dart';
import 'set_quantities.dart';
import 'train_format.dart';
import 'training_providers.dart';
import 'weight_units.dart';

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

  /// Finish or Discard was pressed here, so this screen says where to go.
  bool _ending = false;

  @override
  void initState() {
    super.initState();
    // After this build: opening changes the session, which the sync status
    // in the app bar is already watching.
    unawaited(
      Future.microtask(
        () => ref.read(liveSessionProvider.notifier).open(widget.workoutId),
      ),
    );
    unawaited(_alerts.keepAwake(true));
    // The session's running time in the header.
    _clock = Timer.periodic(const Duration(seconds: 1), (_) {
      if (mounted) setState(() {});
    });
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    // The session on the lock screen and a watch, until it's finished or
    // discarded (FR-TRN-10).
    ref.read(sessionNoticeProvider).start(AppLocalizations.of(context));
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

  /// Logs the open set: says how it went against last time, celebrates
  /// passing last time's volume, and starts the rest before the next set.
  void _complete() => _logged(
    ref.read(liveSessionProvider).currentSetNo,
    ref.read(liveSessionProvider.notifier).completeSet,
  );

  /// Logs a set from its row's tick (FR-TRN-08), as Complete set would.
  void _tick(int setNo) => _logged(
    setNo,
    () => ref.read(liveSessionProvider.notifier).tickSet(setNo),
  );

  void _logged(int? setNo, RestCue? Function() log) {
    final before = ref.read(liveSessionProvider).workout?.beatPrevious ?? false;
    final entryId = ref.read(liveSessionProvider).exercise?.id;
    final cue = log();
    if (cue == null) return;
    _showFeedback(entryId, setNo);
    unawaited(ref.read(restAlertsProvider).tick());
    final after = ref.read(liveSessionProvider).workout?.beatPrevious ?? false;
    if (!before && after) _celebratePassing();
    if (cue.nextLabel != null && cue.seconds > 0) _rest(cue);
  }

  /// How the set just logged went against the same set last time, for a few
  /// seconds.
  void _showFeedback(String? entryId, int? setNo) {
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
  }

  /// Passing last time's volume (FR-TRN-11).
  void _celebratePassing() {
    unawaited(HapticFeedback.heavyImpact());
    setState(() => _celebrate = true);
    Future<void>.delayed(const Duration(seconds: 2), () {
      if (mounted) setState(() => _celebrate = false);
    });
  }

  /// Starts the rest before the next set, with its notification.
  void _rest(RestCue cue) => startRest(
    ref.read(restTimerProvider.notifier),
    ref.read(liveSessionProvider.notifier),
    AppLocalizations.of(context),
    cue,
  );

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

  /// Ends the session without keeping it, once asked: nothing of it goes
  /// on the log or the figures (FR-TRN-45), and its prompts and rest timer
  /// stop.
  /// Switches stepping down after a short set (SPEC §5.6), then takes the
  /// session from the server again so the suggestions follow.
  Future<void> _switchAutoAdjust() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await ref
          .read(autoAdjustProvider.notifier)
          .set(on: !ref.read(autoAdjustProvider));
      await ref.read(liveSessionProvider.notifier).reloadForUnit();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  /// The session ended somewhere else while it was on screen: on the
  /// watch, or the server hasn't got it any more (discarded on another
  /// device, say). Nothing is left to show, so back to Train.
  void _leaveIfEnded(LiveSessionState? before, LiveSessionState now) {
    if (_ending || !mounted) return;
    final gone = now.error == LiveSessionController.gone;
    final ended = before?.view?['id'] == widget.workoutId && now.view == null;
    if (gone || ended) _leave(gone: gone);
  }

  void _leave({required bool gone}) {
    _ending = true;
    final l10n = AppLocalizations.of(context);
    ref.read(sessionNoticeProvider).stop();
    ref.read(restTimerProvider.notifier).dismiss();
    if (gone) {
      ref.read(liveSessionProvider.notifier).dismissError();
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(l10n.trainSessionGone)));
    }
    GoRouter.of(context).go(AppRoutes.train);
  }

  Future<void> _discard() async {
    final l10n = AppLocalizations.of(context);
    final router = GoRouter.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.trainDiscardTitle),
        content: Text(l10n.trainDiscardBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            key: const ValueKey('trainConfirmDiscard'),
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(
              l10n.trainDiscard,
              style: const TextStyle(color: TokenColors.statusError),
            ),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    _ending = true;
    try {
      await ref.read(liveSessionProvider.notifier).discard();
      ref.read(sessionNoticeProvider).stop();
      ref.read(restTimerProvider.notifier).dismiss();
      ref.invalidate(nextSessionProvider);
      messenger
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(l10n.trainSessionDiscarded)));
      router.go(AppRoutes.train);
    } on Object catch (error) {
      _ending = false;
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _finish() async {
    final l10n = AppLocalizations.of(context);
    final router = GoRouter.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final workout = ref.read(liveSessionProvider).workout;
    // A money check-in records what it reviewed with the session (FR-MON-13).
    final checkIn = moneyCheckInType(ref, workout?.sessionTypeId);
    final tally = ref.read(checkInTallyProvider.notifier).of(widget.workoutId);
    final choice = await _askFinish(
      l10n,
      _finishBody(l10n, workout, checkIn, tally),
    );
    if (!mounted) return;
    if (choice == _FinishChoice.discard) return _discard();
    if (choice != _FinishChoice.finish) return;
    _ending = true;
    try {
      final finished = await ref
          .read(liveSessionProvider.notifier)
          .finish(
            totals: checkIn == null
                ? null
                : tally.totalsFor([
                    for (final t
                        in checkIn.totals ?? const <SessionTypeTotal>[])
                      ?t.key,
                  ]),
          );
      ref.read(sessionNoticeProvider).stop();
      ref.read(restTimerProvider.notifier).dismiss();
      router.go(AppRoutes.trainSummary(finished.id!));
    } on Object catch (error) {
      _ending = false;
      if (error == LiveSessionController.gone) {
        if (mounted) _leave(gone: true);
        return;
      }
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  /// What finishing says: what a check-in reviewed, the sets left out (only
  /// when some really are), a timed session's minutes, or all done.
  String _finishBody(
    AppLocalizations l10n,
    WorkoutView? workout,
    SessionTypeView? checkIn,
    CheckInTally tally,
  ) {
    final done = workout?.setsDone ?? 0;
    final left = (workout?.setsPlanned ?? 0) - done;
    // A session with no sets, such as study or practice, is its time.
    final started = workout?.startedAt;
    final minutes = started == null
        ? 0
        : ref.read(clockProvider)().difference(started).inMinutes;
    return checkIn != null
        ? l10n.moneyCheckInFinishBody(tally.reviewed.length)
        : left > 0
        ? l10n.trainFinishBody(left)
        : (workout?.setsPlanned ?? 0) == 0
        ? l10n.trainFinishTimedBody(minutes < 0 ? 0 : minutes)
        : l10n.trainFinishAllDone(done);
  }

  /// Finish is where people go to end a session, so it offers to discard it
  /// too, which still asks first.
  Future<_FinishChoice?> _askFinish(AppLocalizations l10n, String body) =>
      showDialog<_FinishChoice>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(l10n.trainFinishTitle),
          content: Text(body),
          actions: [
            TextButton(
              key: const ValueKey('trainFinishDiscard'),
              onPressed: () => Navigator.of(context).pop(_FinishChoice.discard),
              child: Text(
                l10n.trainFinishDiscardInstead,
                style: const TextStyle(color: TokenColors.statusError),
              ),
            ),
            TextButton(
              onPressed: () => Navigator.of(context).pop(_FinishChoice.cancel),
              child: Text(l10n.cancel),
            ),
            TextButton(
              onPressed: () => Navigator.of(context).pop(_FinishChoice.finish),
              child: Text(l10n.trainFinish),
            ),
          ],
        ),
      );

  /// What the dock's button does: logs or saves the set open, then, with
  /// this exercise done, goes to the next set left, and with every set done
  /// finishes the session.
  ///
  /// A session that records no weight ([weights] false) can finish whenever
  /// it's done, with or without sets (FR-TRN-40).
  _DockAction _dockAction(
    AppLocalizations l10n,
    LiveSessionState state, {
    required bool weights,
  }) {
    final workout = state.workout;
    final finish = (
      label: l10n.trainFinish,
      icon: LucideIcons.flag,
      onTap: state.busy ? null : _finish,
    );
    if (moneyCheckInType(ref, workout?.sessionTypeId) != null) return finish;
    if (_setAction(l10n, state) case final action?) return action;
    if ((workout?.setsDone ?? 0) > 0 || (!weights && workout != null)) {
      return finish;
    }
    return (label: l10n.trainAllSetsDone, icon: LucideIcons.check, onTap: null);
  }

  /// Logs or saves the set open, or goes to the next set left; null when
  /// neither applies.
  _DockAction? _setAction(AppLocalizations l10n, LiveSessionState state) {
    final controller = ref.read(liveSessionProvider.notifier);
    if (state.currentSetNo case final setNo?) {
      return (
        label: state.editingDone
            ? l10n.trainSaveSetN(setNo)
            : l10n.trainCompleteSet(setNo),
        icon: LucideIcons.check,
        onTap: !controller.ready
            ? null
            : state.editingDone
            ? _save
            : _complete,
      );
    }
    final workout = state.workout;
    if (workout == null) return null;
    if (controller.nextLeft case final nextLeft?) {
      final name = workout.exercises![nextLeft.exercise].name ?? '';
      return (
        label: l10n.trainGoToExercise(name),
        icon: LucideIcons.arrowRight,
        onTap: () => controller.goTo(nextLeft),
      );
    }
    return null;
  }

  /// Says what went wrong, except offline (the sync pill says that) and a
  /// session that's gone (which leaves).
  void _showError(AppLocalizations l10n, ApiProblem? error) {
    if (error == LiveSessionController.gone) return;
    if (error != null && error.kind != ApiProblemKind.offline) {
      ScaffoldMessenger.of(context)
          .showSnackBar(SnackBar(content: Text(error.message(l10n))));
      ref.read(liveSessionProvider.notifier).dismissError();
    }
  }

  /// The session, a money check-in, or a wait while it loads.
  Widget _body(AppLocalizations l10n, LiveSessionState state) {
    final workout = state.workout;
    return workout == null || workout.id != widget.workoutId
        ? Center(
            child: state.error != null
                ? Text(state.error!.message(l10n))
                : const CircularProgressIndicator(),
          )
        : moneyCheckInType(ref, workout.sessionTypeId) != null
        ? MoneyCheckIn(workoutId: widget.workoutId)
        : LiveOverview(
            state: state,
            celebrate: _celebrate,
            onTimerFinish: _timerFinished,
            onTick: _tick,
          );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final state = ref.watch(liveSessionProvider);
    final workout = state.workout;
    ref.listen(liveSessionProvider, _leaveIfEnded);
    ref.listen(
      liveSessionProvider.select((s) => s.error),
      (_, error) => _showError(l10n, error),
    );

    if (workout != null && workout.id == widget.workoutId) {
      _setPrompts(workout);
    }
    final body = _body(l10n, state);

    final lastWeek = state.currentSet?.last;
    final weights = workout == null
        ? true
        : showsWeights(workout, ref.watch(sessionCategoriesProvider)) ?? true;
    final dock = _dockAction(l10n, state, weights: weights);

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
                    onDiscard: workout == null || state.busy ? null : _discard,
                    autoAdjust: ref.watch(autoAdjustProvider),
                    onAutoAdjust: workout == null || state.busy
                        ? null
                        : _switchAutoAdjust,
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
                  label: dock.label,
                  icon: dock.icon,
                  onComplete: dock.onTap,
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
    this.onDiscard,
    this.autoAdjust = true,
    this.onAutoAdjust,
  });

  final WorkoutView? workout;
  final DateTime now;
  final VoidCallback? onFinish;

  /// Ends it without keeping it, from the menu beside Finish.
  final VoidCallback? onDiscard;

  /// Whether the next set steps down after a short one, switched from the
  /// same menu.
  final bool autoAdjust;
  final VoidCallback? onAutoAdjust;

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
          PopupMenuButton<String>(
            key: const ValueKey('trainSessionMenu'),
            tooltip: l10n.trainSessionMore,
            enabled: onDiscard != null,
            icon: const Icon(LucideIcons.ellipsisVertical, size: 20),
            onSelected: (value) => value == 'autoAdjust'
                ? onAutoAdjust?.call()
                : onDiscard?.call(),
            itemBuilder: (_) => [
              CheckedPopupMenuItem(
                key: const ValueKey('trainAutoAdjust'),
                value: 'autoAdjust',
                checked: autoAdjust,
                enabled: onAutoAdjust != null,
                child: Text(l10n.trainAutoAdjust),
              ),
              PopupMenuItem(
                key: const ValueKey('trainDiscardSession'),
                value: 'discard',
                child: Row(
                  children: [
                    const Icon(
                      LucideIcons.trash2,
                      size: 18,
                      color: TokenColors.statusError,
                    ),
                    const SizedBox(width: TokenSpace.s8),
                    Text(l10n.trainDiscardSession),
                  ],
                ),
              ),
            ],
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
                    '${WeightFormat.volumeChange(f.change!, f.unit)} '
                        '${f.unit.symbol(l10n)}',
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
        color: TokenColors.surfaceBar,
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

/// What the Finish dialog was answered with.
enum _FinishChoice { finish, discard, cancel }

/// The dock button: its words, its icon and what it does.
typedef _DockAction = ({String label, IconData icon, VoidCallback? onTap});
