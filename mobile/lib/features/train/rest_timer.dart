import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/clock.dart';
import 'live_session.dart';
import 'rest_alerts.dart';
import 'rest_buzz.dart';
import 'watch_link.dart';
import 'watch_settings.dart';

/// The rest between sets (FR-TRN-10).
class RestState {
  const RestState({
    required this.endsAt,
    required this.total,
    required this.now,
    required this.exerciseName,
    this.nextLabel,
    this.done = false,
  });

  final DateTime endsAt;
  final Duration total;
  final DateTime now;
  final String exerciseName;

  /// "Set 3 · 78.2 kg × 6"; null after the last set.
  final String? nextLabel;

  /// The rest has ended and the "Go" screen is showing.
  final bool done;

  Duration get remaining {
    final left = endsAt.difference(now);
    return left.isNegative ? Duration.zero : left;
  }

  /// How much of the rest is still to go, 1 to 0, for the ring.
  double get fraction => total.inMilliseconds == 0
      ? 0
      : (remaining.inMilliseconds / total.inMilliseconds).clamp(0, 1);

  RestState copyWith({
    DateTime? endsAt,
    Duration? total,
    DateTime? now,
    bool? done,
  }) => RestState(
    endsAt: endsAt ?? this.endsAt,
    total: total ?? this.total,
    now: now ?? this.now,
    exerciseName: exerciseName,
    nextLabel: nextLabel,
    done: done ?? this.done,
  );
}

/// Whether the rest-done sound plays (`training.timerSound`). The Train
/// screen sets it from the user's settings.
final restSoundProvider = NotifierProvider<RestSound, bool>(RestSound.new);

class RestSound extends Notifier<bool> {
  @override
  bool build() => true;

  void set(bool on) => state = on;
}

final restTimerProvider = NotifierProvider<RestTimerController, RestState?>(
  RestTimerController.new,
);

/// Starts when a set is ticked, counts down on every screen, and at the end
/// vibrates, sounds and shows "Go" (FR-TRN-10).
class RestTimerController extends Notifier<RestState?> {
  Timer? _ticker;

  @override
  RestState? build() {
    ref.onDispose(() => _ticker?.cancel());
    return null;
  }

  DateTime _now() => ref.read(clockProvider)();

  /// The phone's buzz, unless the watch is being used and buzzes instead
  /// (FR-WATCH-11).
  RestBuzz? _buzz() => phoneRestBuzz(
    buzz: ref.read(restBuzzProvider),
    watch: ref.read(watchSettingsProvider),
    linkOn: ref.read(watchEnabledProvider),
    watchInUse: ref.read(watchInUseProvider),
    workoutId: ref.read(liveSessionProvider).workout?.id,
  );

  void start({
    required int seconds,
    required String exerciseName,
    String? nextLabel,
    required String notificationTitle,
    required String notificationBody,
    void Function(int seconds)? onLengthChanged,
  }) {
    final now = _now();
    _onLengthChanged = onLengthChanged;
    state = RestState(
      endsAt: now.add(Duration(seconds: seconds)),
      total: Duration(seconds: seconds),
      now: now,
      exerciseName: exerciseName,
      nextLabel: nextLabel,
    );
    _title = notificationTitle;
    _body = notificationBody;
    _reschedule();
    _ticker?.cancel();
    _ticker = Timer.periodic(const Duration(seconds: 1), (_) => _tick());
  }

  String _title = '';
  String _body = '';
  void Function(int seconds)? _onLengthChanged;

  /// −15 s or +15 s (or the "+30 s" on the Go screen).
  void adjust(int seconds) {
    final current = state;
    if (current == null) return;
    final endsAt = current.endsAt.add(Duration(seconds: seconds));
    final total = current.total + Duration(seconds: seconds);
    final length = total.isNegative ? Duration.zero : total;
    state = current.copyWith(
      endsAt: endsAt,
      total: length,
      now: _now(),
      done: false,
    );
    // The set's rest is the length you leave the timer at (FR-TRN-27).
    _onLengthChanged?.call(length.inSeconds);
    if (current.done && seconds > 0) {
      _ticker?.cancel();
      _ticker = Timer.periodic(const Duration(seconds: 1), (_) => _tick());
    }
    _reschedule();
    _tick();
  }

  /// Skipping with more than this left saves the rest actually taken.
  static const skipLearnsAfter = Duration(seconds: 30);

  /// Skips the rest (FR-TRN-27). Skipped with more than [skipLearnsAfter]
  /// still to go, the set's rest becomes the time actually rested, to the
  /// nearest 15 s, so next time starts from it. Skipped near the end, or
  /// within the first 15 s, it keeps the length set.
  void skip() {
    final current = state;
    if (current != null && !current.done) {
      final left = current.endsAt.difference(_now());
      final rested = current.total - left;
      if (left > skipLearnsAfter && rested >= const Duration(seconds: 15)) {
        _onLengthChanged?.call((rested.inSeconds / 15).round() * 15);
      }
    }
    dismiss();
  }

  /// Puts away the timer or the Go screen.
  void dismiss() {
    _ticker?.cancel();
    _onLengthChanged = null;
    unawaited(ref.read(restAlertsProvider).cancel());
    state = null;
  }

  void _tick() {
    final current = state;
    if (current == null || current.done) return;
    final now = _now();
    if (!now.isBefore(current.endsAt)) {
      _ticker?.cancel();
      state = current.copyWith(now: now, done: true);
      unawaited(
        ref
            .read(restAlertsProvider)
            .finished(sound: ref.read(restSoundProvider), buzz: _buzz()),
      );
    } else {
      state = current.copyWith(now: now);
    }
  }

  void _reschedule() {
    final current = state;
    if (current == null) return;
    unawaited(
      ref
          .read(restAlertsProvider)
          .schedule(
            current.endsAt,
            title: _title,
            body: _body,
            buzz: _buzz(),
            sound: ref.read(restSoundProvider),
          ),
    );
  }
}
