import 'dart:async';

/// Buttons pressed on this app's notifications, by action id, for whatever
/// showed them to listen for. A tap on the notification itself isn't here:
/// that opens where its payload says.
final notificationActions = StreamController<String>.broadcast();
