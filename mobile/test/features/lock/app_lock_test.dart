import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/lock/lock_screen.dart';
import 'package:relentless/features/shell/app_shell.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_device_auth.dart';

void main() {
  testWidgets('a cold start locks, and asks for biometrics straight away', (
    tester,
  ) async {
    final deviceAuth = FakeDeviceAuth();
    await tester.pumpApp(lockEnabled: true, deviceAuth: deviceAuth);
    await tester.skipSplash();

    expect(deviceAuth.prompts, 1);
    expect(find.byType(LockScreen), findsNothing);
    expect(find.byType(AppShell), findsOneWidget);
  });

  testWidgets('stays locked until the check succeeds', (tester) async {
    final deviceAuth = FakeDeviceAuth(succeeds: false);
    await tester.pumpApp(lockEnabled: true, deviceAuth: deviceAuth);
    await tester.skipSplash();

    expect(find.byType(LockScreen), findsOneWidget);
    expect(find.text("Couldn't confirm it's you. Try again."), findsOneWidget);

    deviceAuth.succeeds = true;
    await tester.tap(find.text('Unlock'));
    await tester.pumpAndSettle();
    expect(find.byType(LockScreen), findsNothing);
  });

  testWidgets('never covers the splash', (tester) async {
    await tester.pumpApp(
      lockEnabled: true,
      deviceAuth: FakeDeviceAuth(succeeds: false),
    );
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 500));

    expect(find.byType(LockScreen), findsNothing);
    await tester.pumpAndSettle();
  });

  testWidgets('locks again after time away', (tester) async {
    final deviceAuth = FakeDeviceAuth();
    await tester.pumpApp(lockEnabled: true, deviceAuth: deviceAuth);
    await tester.skipSplash();
    deviceAuth.succeeds = false;

    // Switch away and back. The timeout is 0: lock every time.
    for (final state in [
      AppLifecycleState.inactive,
      AppLifecycleState.hidden,
      AppLifecycleState.paused,
      AppLifecycleState.hidden,
      AppLifecycleState.inactive,
      AppLifecycleState.resumed,
    ]) {
      tester.binding.handleAppLifecycleStateChanged(state);
    }
    await tester.pumpAndSettle();

    expect(find.byType(LockScreen), findsOneWidget);
  });

  testWidgets("doesn't lock a phone with no fingerprint, face or screen lock", (
    tester,
  ) async {
    await tester.pumpApp(
      lockEnabled: true,
      deviceAuth: FakeDeviceAuth(available: false),
    );
    await tester.skipSplash();

    expect(find.byType(LockScreen), findsNothing);
    expect(find.byType(AppShell), findsOneWidget);
  });
}
