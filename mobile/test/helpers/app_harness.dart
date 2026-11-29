import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/app.dart';
import 'package:relentless/features/startup/app_startup.dart';

extension AppHarness on WidgetTester {
  /// A 393 × 851 point phone screen at 2×, about the size of a Galaxy S phone.
  void usePhoneScreen() {
    view.physicalSize = const Size(786, 1702);
    view.devicePixelRatio = 2;
    addTearDown(view.reset);
  }

  /// Starts the whole app at the splash. Start-up finishes with [startup], or
  /// goes to the destination it gives straight away.
  Future<void> pumpApp({Future<String>? startup, String? destination}) async {
    await pumpWidget(
      ProviderScope(
        overrides: [
          if (startup != null)
            appStartupProvider.overrideWith((ref) => startup)
          else if (destination != null)
            appStartupProvider.overrideWith((ref) async => destination),
        ],
        child: const RelentlessApp(),
      ),
    );
  }

  /// Taps the splash to skip it and waits for the app to appear.
  Future<void> skipSplash() async {
    await tapAt(view.physicalSize.center(Offset.zero) / view.devicePixelRatio);
    await pumpAndSettle();
  }
}
