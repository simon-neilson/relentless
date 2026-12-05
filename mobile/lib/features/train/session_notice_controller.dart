import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_router.dart';
import '../../routing/app_routes.dart';
import '../reminders/notification_actions.dart';
import 'live_session.dart';
import 'rest_alerts.dart';
import 'rest_timer.dart';
import 'session_notice.dart';
import 'set_quantities.dart';
import 'train_format.dart';
import 'weight_units.dart';

final sessionNoticeProvider = Provider<SessionNoticeController>((ref) {
  final controller = SessionNoticeController(ref);
  ref.onDispose(controller._close);
  return controller;
});

/// Keeps the session's notification in step with the session and its rest,
/// and does what its buttons ask (FR-TRN-10, D65). It runs from when the
/// session screen opens until the session is finished or discarded, so the
/// buttons work wherever the app is.
class SessionNoticeController {
  SessionNoticeController(this._ref);

  final Ref _ref;
  AppLocalizations? _l10n;
  ProviderSubscription<LiveSessionState>? _session;
  ProviderSubscription<RestState?>? _rest;
  StreamSubscription<String>? _actions;
  SessionNotice? _shown;
  bool _keptTaken = false;

  /// Shows the session, in [l10n]'s words. The session screen calls it.
  void start(AppLocalizations l10n) {
    _l10n = l10n;
    _session ??= _ref.listen(liveSessionProvider, (_, _) => _update());
    _rest ??= _ref.listen(restTimerProvider, (_, _) => _update());
    _actions ??= notificationActions.stream.listen(press);
    _update();
  }

  /// Takes the notification away: the session is over.
  void stop() {
    _close();
    if (_shown == null) return;
    _shown = null;
    unawaited(_ref.read(restAlertsProvider).showSession(null));
  }

  void _close() {
    _session?.close();
    _rest?.close();
    unawaited(_actions?.cancel());
    _session = null;
    _rest = null;
    _actions = null;
    _keptTaken = false;
  }

  void _update() {
    final l10n = _l10n;
    if (l10n == null) return;
    _takeKept();
    final notice = noticeFor(
      l10n,
      _ref.read(liveSessionProvider),
      _ref.read(restTimerProvider),
      canTick: _ref.read(liveSessionProvider.notifier).canTick,
    );
    if (notice == _shown) return;
    _shown = notice;
    unawaited(_ref.read(restAlertsProvider).showSession(notice));
  }

  /// Done pressed with the app closed, once the session is open again.
  void _takeKept() {
    if (_keptTaken || !_ref.read(liveSessionProvider.notifier).ready) return;
    _keptTaken = true;
    final kept = takeDonePresses(_ref.read(deviceStoreProvider));
    // Logging a set changes the session, which comes back here: after this.
    if (kept.isNotEmpty) scheduleMicrotask(() => kept.forEach(press));
  }

  /// Does what the button with action id [id] asks, if it's the session's.
  void press(String id) {
    final p = SessionPress.parse(id);
    if (p == null) return;
    final timer = _ref.read(restTimerProvider.notifier);
    switch (p.action) {
      case SessionAction.less:
        timer.adjust(-15);
      case SessionAction.more:
        timer.adjust(15);
      case SessionAction.skip:
        timer.skip();
      case SessionAction.done:
        _done(p);
      case SessionAction.open:
        final id = _ref.read(liveSessionProvider).workout?.id;
        if (id != null) {
          _ref.read(routerProvider).go(AppRoutes.trainSession(id));
        }
    }
  }

  /// Logs the set the notification showed, if it's still the one up next.
  void _done(SessionPress p) {
    final l10n = _l10n;
    final session = _ref.read(liveSessionProvider.notifier);
    final state = _ref.read(liveSessionProvider);
    final e = state.exercise;
    if (l10n == null || !session.ready || e?.id != p.entryId) return;
    final cue = session.tickSet(p.setNo!);
    if (cue == null) return;
    unawaited(_ref.read(restAlertsProvider).tick());
    if (cue.nextLabel != null && cue.seconds > 0) {
      startRest(_ref.read(restTimerProvider.notifier), session, l10n, cue);
    }
  }
}

/// Starts the rest before the next set, with its notification (FR-TRN-10).
void startRest(
  RestTimerController timer,
  LiveSessionController session,
  AppLocalizations l10n,
  RestCue cue,
) {
  timer.start(
    seconds: cue.seconds,
    exerciseName: cue.exerciseName,
    nextLabel: cue.nextLabel,
    nextSetNo: cue.nextSetNo,
    nextFigures: cue.nextFigures,
    notificationTitle: l10n.trainNotificationTitle,
    notificationBody: l10n.trainNotificationBody(
      cue.nextLabel!,
      cue.exerciseName,
    ),
    onLengthChanged: cue.setId == null
        ? null
        : (seconds) => session.recordRest(cue.setId!, seconds),
  );
}

/// What the session's notification shows for [state] and [rest], or null
/// when there's no session (D65).
SessionNotice? noticeFor(
  AppLocalizations l10n,
  LiveSessionState state,
  RestState? rest, {
  required bool Function(ExerciseView exercise, SetView row) canTick,
}) {
  final workout = state.workout;
  final id = workout?.id;
  if (workout == null || id == null) return null;
  final session = workout.name ?? '';
  final route = AppRoutes.trainSession(id);
  final next = _upNext(l10n, state, session, route, workout.startedAt, canTick);
  if (rest == null || rest.done) return next;
  final total = rest.total.inSeconds;
  final left = ((rest.remaining.inSeconds / 15).ceil() * 15).clamp(0, total);
  return SessionNotice(
    title: l10n.trainRestLabel,
    body: rest.nextLabel == null
        ? session
        : l10n.trainNotificationBody(rest.nextLabel!, rest.exerciseName),
    session: session,
    route: route,
    restEnds: rest.endsAt,
    restLeft: left,
    restTotal: total,
    buttons: [
      (id: SessionAction.less.id, label: l10n.trainRestMinus15),
      (id: SessionAction.more.id, label: l10n.trainRestPlus15),
      (id: SessionAction.skip.id, label: l10n.trainRestSkip),
    ],
    afterRest: next,
  );
}

/// The set up next: its exercise and number, its target and last time, with
/// Done when it can be logged as its target, and Open.
SessionNotice _upNext(
  AppLocalizations l10n,
  LiveSessionState state,
  String session,
  String route,
  DateTime? since,
  bool Function(ExerciseView exercise, SetView row) canTick,
) {
  final open = (id: SessionAction.open.id, label: l10n.trainNoticeOpen);
  final e = state.exercise;
  final setNo = state.currentSetNo;
  final row = state.currentSet;
  if (e == null ||
      e.id == null ||
      setNo == null ||
      row == null ||
      row.done == true) {
    return SessionNotice(
      title: session,
      body: l10n.trainNoticeCarryOn,
      session: session,
      route: route,
      since: since,
      buttons: [open],
    );
  }
  final target = canTick(e, row)
      ? TrainFormat.set(
          row.suggestion?.amount ?? unitOf(e).fromKg(row.suggestion!.load!),
          row.suggestion?.reps,
        )
      : null;
  final last = row.last == null ? null : figuresOf(l10n, e, row.last!.toJson());
  return SessionNotice(
    title: l10n.trainNoticeSet(e.name ?? '', setNo),
    body: [
      if (target != null) l10n.trainNoticeTarget(target),
      if (last != null) l10n.trainNoticeLast(last),
    ].join(' · '),
    session: session,
    route: route,
    since: since,
    buttons: [
      if (target != null)
        (
          id: SessionPress.doneId(e.id!, setNo),
          label: l10n.trainNoticeDone(target),
        ),
      open,
    ],
  );
}
