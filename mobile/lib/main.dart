import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import 'app.dart';
import 'core/device_store.dart';
import 'features/reminders/reminders_background.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // Draw behind the status and navigation bars, with light icons on the dark theme.
  await SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
  SystemChrome.setSystemUIOverlayStyle(
    const SystemUiOverlayStyle(
      statusBarColor: Colors.transparent,
      systemNavigationBarColor: Colors.transparent,
      statusBarIconBrightness: Brightness.light,
      systemNavigationBarIconBrightness: Brightness.light,
    ),
  );

  // A few small flags, read before the first frame so routing never waits.
  final deviceStore = await openDeviceStore();

  runApp(
    ProviderScope(
      overrides: [deviceStoreProvider.overrideWithValue(deviceStore)],
      child: const RelentlessApp(),
    ),
  );
}

/// Run by Android when the phone's timezone changes and the app isn't open
/// (TimezoneChangedReceiver.kt). Named there, so it can't be renamed or
/// tree-shaken away.
@pragma('vm:entry-point')
Future<void> remindersBackground() => rescheduleRemindersInBackground();
