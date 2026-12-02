import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:timezone/data/latest.dart' as tz_data;
import 'package:timezone/timezone.dart' as tz;

import '../../api/generated/relentless_api.dart';
import '../reminders/reminders.dart';

/// A prompt due while a session runs: its line, and when (FR-NOT-05).
typedef DuePrompt = ({DateTime at, String text});

/// How long ahead prompts are set when a session starts. A session that
/// runs longer gets no more; most sessions are shorter.
const promptHorizon = Duration(hours: 4);

/// The most prompts set at once, under Android's limit on alarms.
const maxPrompts = 40;

/// When each of [prompts] comes during a session that started at [start],
/// from [now] until [promptHorizon] after the start, soonest first. A
/// prompt every 20 minutes comes at 20, 40, 60 and so on.
List<DuePrompt> duePrompts(
  List<SessionCategoryPrompt> prompts, {
  required DateTime start,
  required DateTime now,
}) {
  final end = start.add(promptHorizon);
  final due = <DuePrompt>[
    for (final p in prompts)
      if ((p.everyMinutes ?? 0) > 0 && (p.text ?? '').trim().isNotEmpty)
        for (
          var at = start.add(Duration(minutes: p.everyMinutes!));
          !at.isAfter(end);
          at = at.add(Duration(minutes: p.everyMinutes!))
        )
          if (at.isAfter(now)) (at: at, text: p.text!.trim()),
  ]..sort((a, b) => a.at.compareTo(b.at));
  return due.take(maxPrompts).toList();
}

/// Shows a session's prompts as notifications while it runs, with the app
/// open or not (FR-NOT-05). They're for comfort, not treatment. Tests swap
/// in a fake.
abstract class SessionPrompts {
  /// Sets [due], replacing any set before.
  Future<void> schedule(List<DuePrompt> due, {required String title});

  /// Takes them all away, when the session ends.
  Future<void> cancel();
}

final sessionPromptsProvider = Provider<SessionPrompts>(
  (ref) =>
      PlatformSessionPrompts(ready: () => ref.read(remindersProvider).ready),
);

/// [SessionPrompts] on the phone, with flutter_local_notifications, after
/// reminders have set the plugin up.
class PlatformSessionPrompts implements SessionPrompts {
  PlatformSessionPrompts({required this.ready});

  final Future<void> Function() ready;

  /// The first notification id; one after another up to [maxPrompts].
  static const _firstId = 7100;

  static const _details = NotificationDetails(
    android: AndroidNotificationDetails(
      'session_prompts',
      'Session prompts',
      channelDescription: 'Lines your session types show while one runs',
      importance: Importance.defaultImportance,
      priority: Priority.defaultPriority,
      icon: 'ic_notification',
    ),
  );

  final _plugin = FlutterLocalNotificationsPlugin();
  bool _ready = false;

  Future<void> _init() async {
    if (_ready) return;
    tz_data.initializeTimeZones();
    await ready();
    _ready = true;
  }

  @override
  Future<void> schedule(List<DuePrompt> due, {required String title}) async {
    try {
      await cancel();
      final android = _plugin
          .resolvePlatformSpecificImplementation<
            AndroidFlutterLocalNotificationsPlugin
          >();
      final exact = await android?.canScheduleExactNotifications() ?? false;
      for (final (index, prompt) in due.take(maxPrompts).indexed) {
        await _plugin.zonedSchedule(
          id: _firstId + index,
          title: title,
          body: prompt.text,
          scheduledDate: tz.TZDateTime.from(prompt.at, tz.UTC),
          notificationDetails: _details,
          androidScheduleMode: exact
              ? AndroidScheduleMode.exactAllowWhileIdle
              : AndroidScheduleMode.inexactAllowWhileIdle,
        );
      }
    } on Object {
      // Without notifications the session runs as before.
    }
  }

  @override
  Future<void> cancel() async {
    try {
      await _init();
      for (var id = _firstId; id < _firstId + maxPrompts; id++) {
        await _plugin.cancel(id: id);
      }
    } on Object {
      // Nothing was set.
    }
  }
}
