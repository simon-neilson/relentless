import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/app.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/settings/watch_settings_screen.dart';
import 'package:relentless/features/train/rest_alerts.dart';
import 'package:relentless/features/train/watch_link.dart';
import 'package:relentless/features/train/watch_settings.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_rest_alerts.dart';
import '../../helpers/goldens.dart';

import 'package:shared_preferences/shared_preferences.dart';

/// The watch link on, as when `watch.enabled` is (FR-WATCH-12).
class _LinkOn extends WatchEnabledController {
  @override
  bool build() => true;

  @override
  Future<void> sync() async {}
}

/// Settings → Watch (FR-WATCH-11): shown while the watch link is on, its
/// settings kept on the phone, and the steps to put the app on the watch.
void main() {
  Future<void> openWatch(
    WidgetTester tester, {
    WatchStatus status = const WatchStatus(
      paired: true,
      installed: true,
      reachable: true,
      watchVersion: 12,
      phoneVersion: 12,
    ),
    bool linkOn = true,
    SharedPreferencesWithCache? store,
  }) async {
    tester.usePhoneScreen();
    await tester.pumpApp(
      store: store,
      // A new account has the link on (watch.enabled); off is the person's
      // choice.
      backend: linkOn ? null : FakeBackend(settings: {'watch.enabled': false}),
      overrides: [
        restAlertsProvider.overrideWithValue(FakeRestAlerts()),
        if (linkOn) watchEnabledProvider.overrideWith(_LinkOn.new),
        watchStatusProvider.overrideWith((ref) async => status),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Apps & devices'));
    await tester.pumpAndSettle();
  }

  Future<void> tapWatch(WidgetTester tester) async {
    await tester.scrollUntilVisible(find.text('Log sets from your watch'), 300);
    await tester.tap(find.text('Log sets from your watch'));
    await tester.pumpAndSettle();
    expect(find.byType(WatchSettingsScreen), findsOneWidget);
  }

  testWidgets('it isn\'t offered with the watch link off', (tester) async {
    await openWatch(tester, linkOn: false);
    expect(find.text('Log sets from your watch'), findsNothing);
  });

  testWidgets('with no watch connected it\'s still there, and says so', (
    tester,
  ) async {
    await openWatch(tester, status: const WatchStatus());
    await tapWatch(tester);
    expect(find.text('No watch is connected to this phone'), findsOneWidget);
    expect(find.text('Put Relentless on your watch'), findsOneWidget);
  });

  testWidgets('its settings are kept on the phone', (tester) async {
    final store = await phoneStorage();
    await openWatch(tester, store: store);
    await tapWatch(tester);
    expect(find.text('Connected and up to date'), findsOneWidget);

    await tester.tap(find.text('Ask how hard each set was'));
    await tester.pumpAndSettle();
    expect(store.getBool(DeviceKeys.watchAskEffort), true);
  });

  testWidgets('a watch without the app shows the steps to put it on', (
    tester,
  ) async {
    await openWatch(tester, status: const WatchStatus(paired: true));
    await tapWatch(tester);
    expect(find.text('Relentless isn’t on your watch yet'), findsOneWidget);

    await tester.tap(find.text('Put Relentless on your watch'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Developer options'), findsOneWidget);

    String? copied;
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
      SystemChannels.platform,
      (call) async {
        if (call.method == 'Clipboard.setData') {
          copied = (call.arguments as Map)['text'] as String?;
        }
        return null;
      },
    );
    await tester.ensureVisible(find.text('Copy the download link'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Copy the download link'));
    await tester.pumpAndSettle();
    expect(copied, watchApkUrl);
    expect(find.text('Link copied'), findsOneWidget);
  });

  testWidgets('a watch app older than the phone\'s asks for an update', (
    tester,
  ) async {
    await openWatch(
      tester,
      status: const WatchStatus(
        paired: true,
        installed: true,
        reachable: true,
        watchVersion: 11,
        phoneVersion: 12,
      ),
    );
    await tapWatch(tester);
    expect(
      find.textContaining('Put the latest watch app on it'),
      findsOneWidget,
    );
  });

  testWidgets('Settings → Watch', skip: skipGoldens, (tester) async {
    await openWatch(tester);
    await tapWatch(tester);
    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('../../goldens/images/watch_settings.png'),
    );
  });

  testWidgets('Put Relentless on your watch', skip: skipGoldens, (
    tester,
  ) async {
    await openWatch(tester, status: const WatchStatus(paired: true));
    await tapWatch(tester);
    await tester.tap(find.text('Put Relentless on your watch'));
    await tester.pumpAndSettle();
    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('../../goldens/images/watch_install_guide.png'),
    );
  });
}
