import 'dart:ui' show PlatformDispatcher;

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import 'app.dart';
import 'core/device_store.dart';
import 'core/secure_storage.dart';
import 'core/problems/problem_reporter.dart';
import 'features/auth/account_scope.dart';
import 'features/reminders/reminders_background.dart';
import 'features/train/session_notice.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // Every error the app meets is reported, stripped of health data, so the
  // owner sees a failure without being told (FR-ADM-15).
  final presentError = FlutterError.onError;
  FlutterError.onError = (details) {
    presentError?.call(details);
    ProblemReporter.reportUncaught(details.exception, details.stack);
  };
  PlatformDispatcher.instance.onError = (error, stack) {
    ProblemReporter.reportUncaught(error, stack);
    return false;
  };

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
  // A reinstall on iPhone starts signed out (FR-IOS-09).
  await clearKeychainOnFirstStart(deviceStore);

  // Buttons pressed on the session's notification with the app in the
  // background, from the lock screen or a watch (FR-TRN-10).
  listenForNotificationActions();

  runApp(
    // Built again from nothing whenever a session ends, so nothing of one
    // account's outlives it (FR-ACC-02).
    AccountScope(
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
