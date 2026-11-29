import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/health_connect/sync/health_connect_screen.dart';
import 'package:relentless/features/log/measurement_types_screen.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coach/section_screen.dart';
import 'package:relentless/features/coach/your_coach_screen.dart';
import 'package:relentless/ui/error_message.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

const _getSections = 'GET /api/v1/context/sections';

void main() {
  Future<FakeBackend> openYourCoach(
    WidgetTester tester, {
    FakeBackend? backend,
  }) async {
    final fake = await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Your coach'));
    await tester.pumpAndSettle();
    expect(find.byType(YourCoachScreen), findsOneWidget);
    return fake;
  }

  /// A backend whose user has written their goals and made them active.
  FakeBackend withGoalsWritten() {
    final backend = FakeBackend();
    backend.sections[1].addAll({
      'bodyMd': 'Reach 92 kg by the end of June, and keep my strength.',
      'status': 'ACTIVE',
      'validFrom': '2026-12-01',
      'validTo': '2027-06-30',
      'taskScope': ['briefing', 'session_review', 'not_known_yet'],
      'version': 3,
      'updatedAt': '2026-11-20T02:00:00Z',
    });
    return backend;
  }

  group('overview (FR-CTX-10)', () {
    testWidgets('shows a card for every section, saying what belongs in it', (
      tester,
    ) async {
      await openYourCoach(tester);

      expect(find.text('Profile'), findsOneWidget);
      expect(
        find.text('Age, build, background, lifestyle, work pattern'),
        findsOneWidget,
      );
      expect(find.text('NOT STARTED'), findsWidgets);
      expect(find.textContaining('Updated'), findsNothing);

      // The last of the ten default sections is further down the list.
      await tester.scrollUntilVisible(
        find.text('Reports'),
        200,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.text('What each briefing and review contains'), findsOne);
    });

    testWidgets('a written section shows its status, text and last change', (
      tester,
    ) async {
      await openYourCoach(tester, backend: withGoalsWritten());

      expect(find.text('ACTIVE'), findsOneWidget);
      expect(
        find.text('Reach 92 kg by the end of June, and keep my strength.'),
        findsOneWidget,
      );
      expect(find.text('Updated 20 Nov 2026'), findsOneWidget);
    });

    testWidgets('says so when sections fail to load, and Try again loads', (
      tester,
    ) async {
      final backend = FakeBackend();
      final working = backend.handlers[_getSections]!;
      backend.handlers[_getSections] = (_) =>
          FakeBackend.problem(503, 'The service is unavailable.');

      await openYourCoach(tester, backend: backend);

      expect(find.byType(ErrorMessage), findsOneWidget);
      expect(find.text('Profile'), findsNothing);
      // One request: the provider doesn't retry by itself.
      expect(backend.sentTo(_getSections), hasLength(1));

      backend.handlers[_getSections] = working;
      await tester.tap(find.widgetWithText(TextButton, 'Try again'));
      await tester.pumpAndSettle();

      expect(find.byType(ErrorMessage), findsNothing);
      expect(find.text('Profile'), findsOneWidget);
    });
  });

  group('reading view (FR-CTX-10, FR-CTX-05)', () {
    testWidgets('an empty section says what goes in it and what it feeds', (
      tester,
    ) async {
      await openYourCoach(tester);

      await tester.tap(find.text('Health & medical'));
      await tester.pumpAndSettle();

      expect(find.byType(SectionScreen), findsOneWidget);
      expect(find.text('NOT STARTED'), findsOneWidget);
      expect(find.text('Nothing here yet'), findsOneWidget);
      expect(
        find.text(
          'Conditions, medications and timing, clearances, injuries, '
          'warning signs',
        ),
        findsOneWidget,
      );
      for (final task in [
        'Daily briefing',
        'Weekly review',
        'Your questions',
      ]) {
        expect(find.text(task), findsOneWidget);
      }
      expect(find.text('Always'), findsOneWidget);
    });

    testWidgets('a written section shows its text, tasks and dates', (
      tester,
    ) async {
      await openYourCoach(tester, backend: withGoalsWritten());

      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();

      expect(find.text('ACTIVE'), findsOneWidget);
      expect(
        find.text('Reach 92 kg by the end of June, and keep my strength.'),
        findsOneWidget,
      );
      expect(find.text('Nothing here yet'), findsNothing);
      expect(find.text('Session reviews'), findsOneWidget);
      // A task this build has no name for is shown by its key.
      expect(find.text('not_known_yet'), findsOneWidget);
      expect(find.text('1 Dec 2026 to 30 Jun 2027'), findsOneWidget);
    });

    testWidgets('back returns to the overview without loading again', (
      tester,
    ) async {
      final backend = await openYourCoach(tester);

      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();
      expect(find.byType(SectionScreen), findsOneWidget);
      await tester.tap(find.byTooltip('Back'));
      await tester.pumpAndSettle();

      expect(find.byType(YourCoachScreen), findsOneWidget);
      expect(backend.sentTo(_getSections), hasLength(1));
    });
  });

  testWidgets('measurement definitions and connected data open from here '
      '(§7.4 Your coach)', (tester) async {
    await openYourCoach(tester);

    await tester.scrollUntilVisible(find.text('Connected data'), 200);
    await tester.tap(find.text('Measurement definitions'));
    await tester.pumpAndSettle();
    expect(find.byType(MeasurementTypesScreen), findsOneWidget);

    await tester.pageBack();
    await tester.pumpAndSettle();
    await tester.tap(find.text('Connected data'));
    // Health Connect's screen keeps a progress spinner going.
    await tester.settle();
    expect(find.byType(HealthConnectScreen), findsOneWidget);
  });
}
