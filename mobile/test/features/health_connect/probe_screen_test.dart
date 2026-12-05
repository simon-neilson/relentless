import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:health/health.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';
import 'package:relentless/features/health_connect/probe_screen.dart';
import 'package:relentless/features/health_connect/probe_types.dart';
import 'package:relentless/features/profile/profile_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_health_connect.dart';

void main() {
  Future<void> openProbe(WidgetTester tester, FakeHealthConnect health) async {
    await tester.pumpApp(
      advancedTools: true,
      overrides: [healthConnectGatewayProvider.overrideWithValue(health)],
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tapText('Help & advanced');
    await tester.tapText('Health Connect probe');
    expect(find.byType(ProbeScreen), findsOneWidget);
  }

  testWidgets('opens from Profile', (tester) async {
    await openProbe(tester, FakeHealthConnect());
    expect(find.byType(ProfileScreen), findsNothing);
  });

  testWidgets('offers Health Connect when the phone does not have it', (
    tester,
  ) async {
    await openProbe(
      tester,
      FakeHealthConnect(available: HealthConnectAvailability.notInstalled),
    );

    expect(find.text('Get Health Connect'), findsOneWidget);
    expect(find.text('Ask for access and run'), findsNothing);
  });

  testWidgets('says when access was already given, and offers Run again', (
    tester,
  ) async {
    await openProbe(
      tester,
      FakeHealthConnect(
        readable: {HealthDataType.STEPS, HealthDataType.WEIGHT},
        granted: true,
      ),
    );

    expect(find.textContaining('Already connected'), findsOneWidget);
    expect(find.text('Run again'), findsOneWidget);
    expect(find.text('Ask for access and run'), findsNothing);
  });

  testWidgets('asks for every type and the history, then lists what each has', (
    tester,
  ) async {
    final health = FakeHealthConnect(
      granted: false,
      readable: {HealthDataType.STEPS, HealthDataType.WEIGHT},
      records: {
        HealthDataType.STEPS: [
          RecordStamp(
            start: DateTime.now().subtract(const Duration(days: 3)),
            end: DateTime.now().subtract(const Duration(days: 3)),
            source: 'com.sec.android.app.shealth',
          ),
        ],
      },
    );
    await openProbe(tester, health);

    await tester.tap(find.text('Ask for access and run'));
    await tester.pumpAndSettle();

    expect(health.asked, [
      for (final type in ProbeType.values) type.healthType,
    ]);
    expect(health.historyAsked, isTrue);
    expect(
      find.text(
        '1 of ${ProbeType.values.length} types have data'.toUpperCase(),
      ),
      findsOneWidget,
    );
    expect(find.textContaining('com.sec.android.app.shealth'), findsOneWidget);
    expect(find.text('Shared, but no records'), findsOneWidget);
  });

  testWidgets('copies the results as text', (tester) async {
    String? copied;
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
      SystemChannels.platform,
      (call) async {
        if (call.method == 'Clipboard.setData') {
          copied = (call.arguments as Map)['text'] as String;
        }
        return null;
      },
    );
    await openProbe(
      tester,
      FakeHealthConnect(readable: {HealthDataType.STEPS}, granted: false),
    );

    await tester.tap(find.text('Ask for access and run'));
    await tester.pumpAndSettle();
    await tester.tapText('Copy results');

    expect(copied, contains('steps (default on): shared, no records'));
  });
}
