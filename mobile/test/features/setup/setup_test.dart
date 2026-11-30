import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coach/interview_screen.dart';
import 'package:relentless/features/health_connect/sync/health_connect_screen.dart';
import 'package:relentless/features/setup/setup_coach_screen.dart';
import 'package:relentless/features/shell/app_shell.dart';
import 'package:relentless/features/today/getting_started_card.dart';

import '../../helpers/app_harness.dart';

void main() {
  /// Signs in someone new and skips the Quick profile.
  Future<void> pastQuickProfile(WidgetTester tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(profileComplete: false);
    await tester.skipSplash();
    await tester.tapText('Skip for now');
  }

  group("onboarding's last steps (SPEC §7.4 steps 6 and 7)", () {
    testWidgets('devices, then Build your coach, then Getting started', (
      tester,
    ) async {
      await pastQuickProfile(tester);

      // Step 6: connect the watch and phone, with no way back.
      expect(find.byType(HealthConnectScreen), findsOneWidget);
      expect(find.text('Connect your watch and phone'), findsOneWidget);
      expect(find.byTooltip('Back'), findsNothing);
      await tester.tap(find.byKey(const ValueKey('setupDevicesNext')));
      await tester.settle();

      // Step 7: one thing to start with.
      expect(find.byType(SetupCoachScreen), findsOneWidget);
      expect(find.text('Start with your goals'), findsOneWidget);
      await tester.tapText("I'll do it later");

      expect(find.byType(AppShell), findsOneWidget);
      expect(find.byType(GettingStartedCard), findsOneWidget);
      expect(find.text('0 of 4 done'), findsOneWidget);
      expect(find.text('Tell your coach your goals'), findsOneWidget);

      await tester.tapText('Hide this');
      expect(find.byType(GettingStartedCard), findsNothing);
    });

    testWidgets('Start with your goals opens the goals interview', (
      tester,
    ) async {
      await pastQuickProfile(tester);
      await tester.tap(find.byKey(const ValueKey('setupDevicesNext')));
      await tester.settle();

      await tester.tapText('Start with your goals');

      expect(find.byType(InterviewScreen), findsOneWidget);
    });

    testWidgets('someone already set up never sees them', (tester) async {
      tester.usePhoneScreen();
      await tester.pumpApp();
      await tester.skipSplash();

      expect(find.byType(AppShell), findsOneWidget);
      expect(find.byType(GettingStartedCard), findsNothing);
    });
  });
}
