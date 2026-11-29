import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_timezone/flutter_timezone.dart';

import '../../core/device_store.dart';
import 'notification_gateway.dart';
import 'reminder_scheduler.dart';

/// Tells TimezoneChangedReceiver.kt that the work is finished, so it can shut
/// this engine down.
const _channel = MethodChannel('app.relentless/reminders_background');

/// Sets the reminders again after the phone changes timezone, when the app
/// isn't open. Android runs this on its own, with no screens, no session and
/// no network: everything it needs is what [ReminderScheduler] keeps on the
/// phone.
Future<void> rescheduleRemindersInBackground() async {
  WidgetsFlutterBinding.ensureInitialized();
  try {
    final gateway = LocalNotificationGateway();
    await gateway.initialize(onOpened: (_) {});
    await ReminderScheduler(
      gateway: gateway,
      store: await openDeviceStore(),
      timezone: () async =>
          (await FlutterTimezone.getLocalTimezone()).identifier,
      clock: DateTime.now,
    ).rescheduleIfStale();
  } on Object {
    // The app sets them again the next time it's opened.
  } finally {
    await _channel.invokeMethod<void>('done');
  }
}
