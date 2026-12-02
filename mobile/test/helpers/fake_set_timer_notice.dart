import 'dart:async';

import 'package:relentless/features/train/set_timer_notice.dart';

/// Records what the set timer's notification showed, and presses its
/// buttons (FR-TRN-42).
class FakeSetTimerNotice implements SetTimerNotice {
  final shown = <({int seconds, DateTime? since, int? target, String title})>[];
  var cleared = 0;
  final _actions = StreamController<SetTimerAction>.broadcast();

  /// Presses [action] on the notification.
  void press(SetTimerAction action) => _actions.add(action);

  @override
  Future<void> show({
    required SetTimerWords words,
    required int seconds,
    required DateTime? since,
    int? target,
  }) async => shown.add((
    seconds: seconds,
    since: since,
    target: target,
    title: words.title,
  ));

  @override
  Future<void> clear() async => cleared++;

  @override
  Stream<SetTimerAction> get actions => _actions.stream;
}
