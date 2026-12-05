import 'dart:convert';
import 'dart:isolate';
import 'dart:ui';

import 'package:flutter/foundation.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../core/device_store.dart';
import '../reminders/notification_actions.dart';

/// A button on the session's notification (FR-TRN-10, D65).
enum SessionAction {
  less('session_less'),
  more('session_more'),
  skip('session_skip'),
  done('session_done'),
  open('session_open');

  const SessionAction(this.id);

  /// The notification's id for the button. Done's carries its set too.
  final String id;
}

/// A press of a button on the session's notification. Done names the set it
/// logs, so a press on a notification that's out of date logs nothing.
@immutable
class SessionPress {
  const SessionPress(this.action, {this.entryId, this.setNo});

  final SessionAction action;
  final String? entryId;
  final int? setNo;

  /// The id for Done on set [setNo] of exercise entry [entryId].
  static String doneId(String entryId, int setNo) =>
      '${SessionAction.done.id}:$entryId:$setNo';

  /// The press an action id stands for, or null if it isn't the session's.
  static SessionPress? parse(String id) {
    final parts = id.split(':');
    for (final action in SessionAction.values) {
      if (parts.first != action.id) continue;
      if (action != SessionAction.done) {
        return parts.length == 1 ? SessionPress(action) : null;
      }
      final setNo = parts.length == 3 ? int.tryParse(parts[2]) : null;
      if (setNo == null || parts[1].isEmpty) return null;
      return SessionPress(action, entryId: parts[1], setNo: setNo);
    }
    return null;
  }
}

/// A button to show: its action id and its words.
typedef SessionButton = ({String id, String label});

/// What the session's one notification shows (FR-TRN-10, D65): the rest
/// counting down with −15 s, +15 s and Skip, or the set up next with Done
/// and Open. It's on the lock screen, and a watch paired to the phone shows
/// it with its buttons.
@immutable
class SessionNotice {
  const SessionNotice({
    required this.title,
    required this.body,
    required this.session,
    this.since,
    this.restEnds,
    this.restLeft,
    this.restTotal,
    this.route,
    this.buttons = const [],
    this.afterRest,
  });

  final String title;
  final String body;

  /// The session's name, shown small above the title.
  final String session;

  /// When the session started, for its running time while not resting.
  final DateTime? since;

  /// While resting: when the rest ends, counted down to.
  final DateTime? restEnds;

  /// While resting: the time left, in 15 s steps, and the rest's length,
  /// for the bar. Steps, so the bar moves without a change every second.
  final int? restLeft;
  final int? restTotal;

  /// Where a tap on it opens: the session.
  final String? route;

  final List<SessionButton> buttons;

  /// While resting: what shows when the rest ends, with the phone locked.
  final SessionNotice? afterRest;

  bool get resting => restEnds != null;

  @override
  bool operator ==(Object other) =>
      other is SessionNotice &&
      other.title == title &&
      other.body == body &&
      other.session == session &&
      other.since == since &&
      other.restEnds == restEnds &&
      other.restLeft == restLeft &&
      other.restTotal == restTotal &&
      other.route == route &&
      listEquals(other.buttons, buttons) &&
      other.afterRest == afterRest;

  @override
  int get hashCode => Object.hash(
    title,
    body,
    session,
    since,
    restEnds,
    restLeft,
    restTotal,
    route,
    Object.hashAll(buttons),
    afterRest,
  );
}

/// The port the app listens on for buttons pressed on its notifications in
/// the background (those that don't open the app).
const _actionsPort = 'app.relentless/notification_actions';

ReceivePort? _port;

/// Passes buttons pressed with the app in the background to
/// [notificationActions], as if pressed with it open. Called once, from
/// `main()`.
void listenForNotificationActions() {
  if (_port != null) return;
  final port = ReceivePort();
  IsolateNameServer.removePortNameMapping(_actionsPort);
  IsolateNameServer.registerPortWithName(port.sendPort, _actionsPort);
  port.listen((message) {
    if (message is String) notificationActions.add(message);
  });
  _port = port;
}

/// Run by the notifications plugin, in an isolate of its own, when a button
/// that doesn't open the app is pressed: the session's −15 s, +15 s, Skip and
/// Done, from the lock screen or a watch. It hands the press to the app. With
/// the app not running, Done is kept for when the session opens again, and
/// the others, which only matter during a rest, are dropped.
@pragma('vm:entry-point')
Future<void> notificationActionInBackground(
  NotificationResponse response,
) async {
  final id = response.actionId;
  if (id == null) return;
  final port = IsolateNameServer.lookupPortByName(_actionsPort);
  if (port != null) {
    port.send(id);
    return;
  }
  final press = SessionPress.parse(id);
  if (press?.action != SessionAction.done) return;
  try {
    DartPluginRegistrant.ensureInitialized();
    final store = await openDeviceStore();
    await keepDonePress(store, id);
  } on Object {
    // Nothing kept: the set is still there to log in the app.
  }
}

/// Keeps a Done press made with the app closed.
Future<void> keepDonePress(SharedPreferencesWithCache store, String id) async {
  final kept = takeDonePresses(store, clear: false);
  await store.setString(
    DeviceKeys.trainingNoticeDone,
    jsonEncode([...kept, id]),
  );
}

/// The Done presses kept while the app was closed, oldest first, and with
/// [clear] they're forgotten.
List<String> takeDonePresses(
  SharedPreferencesWithCache store, {
  bool clear = true,
}) {
  final raw = store.getString(DeviceKeys.trainingNoticeDone);
  if (clear && raw != null) {
    store.remove(DeviceKeys.trainingNoticeDone).ignore();
  }
  if (raw == null) return const [];
  try {
    return (jsonDecode(raw) as List).whereType<String>().toList();
  } on Object {
    return const [];
  }
}
