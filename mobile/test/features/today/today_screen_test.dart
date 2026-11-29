import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/coaching/coach_screen.dart';
import 'package:relentless/features/stats/show_working.dart';
import 'package:relentless/features/today/today_cards.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';
import '../coaching/coach_fixtures.dart';

/// Today (FR-TRD-01), laid out like the design canvas, with made-up figures.
void main() {
  final monday = DateTime(2026, 6, 15, 10);

  Future<void> pumpToday(WidgetTester tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
  }

  testWidgets('shows energy in, active burn, Estimated BMR and the balance', (
    tester,
  ) async {
    await pumpToday(tester);

    expect(find.text('TODAY'), findsOneWidget);
    expect(find.text('15 June'), findsOneWidget);
    expect(find.text('−1,052'), findsOneWidget);
    expect(find.text('kcal so far'), findsOneWidget);
    expect(find.text('1,954 kcal', findRichText: true), findsOneWidget);
    expect(find.text('1,155 kcal', findRichText: true), findsOneWidget);
    expect(find.text('1,851 kcal', findRichText: true), findsOneWidget);
    expect(find.text('14-day average: −780 kcal a day'), findsOneWidget);
  });

  testWidgets('shows macros against targets, measurements and the timeline', (
    tester,
  ) async {
    await pumpToday(tester);

    expect(find.text('190 g of 160 g', findRichText: true), findsOneWidget);
    expect(find.text('114 g'), findsOneWidget);
    expect(find.text('84.4 kg', findRichText: true), findsOneWidget);
    expect(find.text('trend 84.6'), findsOneWidget);
    expect(find.text('11,000'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Kangaroo fillet, sweet potato mash'),
      120,
    );
    expect(find.text('Estimated'), findsOneWidget);
    expect(find.text('−455 kcal'), findsOneWidget);
  });

  testWidgets('Estimated BMR shows its working', (tester) async {
    await pumpToday(tester);

    await tester.tap(find.text('Est. BMR'));
    await tester.settle();

    expect(find.byType(WorkingPanel), findsOneWidget);
    expect(find.text('SHOW THE WORKING'), findsOneWidget);
    expect(
      find.textContaining('Leaning on your starting estimate'),
      findsOneWidget,
    );
    expect(find.textContaining('B_raw = 0.34 × 1,030'), findsOneWidget);
  });

  testWidgets('the arrows change day, but not past today', (tester) async {
    await pumpToday(tester);
    await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();

    await tester.tap(find.bySemanticsLabel('Next day'));
    await tester.settle();
    expect(find.text('15 June'), findsOneWidget);

    await tester.tap(find.bySemanticsLabel('Previous day'));
    await tester.settle();
    expect(find.text('14 June'), findsOneWidget);
    expect(find.text('SUNDAY'), findsOneWidget);
  });

  testWidgets('before the cut-off hour it is still yesterday', (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(
      overrides: [
        clockProvider.overrideWithValue(() => DateTime(2026, 6, 16, 1, 30)),
      ],
    );
    await tester.skipSplash();

    expect(find.text('15 June'), findsOneWidget);
  });

  group('the next session and the coach card', () {
    Future<void> pumpWith(WidgetTester tester, FakeBackend backend) async {
      tester.usePhoneScreen();
      await tester.pumpApp(
        backend: backend,
        overrides: [clockProvider.overrideWithValue(() => monday)],
      );
      await tester.skipSplash();
    }

    testWidgets('today shows the next session and the briefing\'s opening', (
      tester,
    ) async {
      final backend = FakeBackend()..serveTraining();
      serveCoach(backend, today: todayBriefing(briefing: coachOutput()));
      await pumpWith(tester, backend);

      await tester.scrollUntilVisible(find.text('Read the briefing'), 120);
      expect(find.text('Push · Week 3'), findsOneWidget);
      expect(find.text('Block 4 · 5 exercises · 18 sets'), findsOneWidget);
      expect(
        find.text('Trend weight is down 0.6 kg this week.'),
        findsOneWidget,
      );

      // Clear of the type-or-talk button.
      await tester.drag(find.byType(Scrollable).first, const Offset(0, -150));
      await tester.settle();
      await tester.tap(find.text('Read the briefing'));
      await tester.settle();
      expect(find.byType(BriefingCard), findsOneWidget);
    });

    testWidgets('before the briefing is written, it points to Coach', (
      tester,
    ) async {
      final backend = FakeBackend()..serveTraining();
      serveCoach(backend);
      await pumpWith(tester, backend);

      await tester.scrollUntilVisible(find.text('Open Coach'), 120);
      expect(
        find.text("Your coach writes today's briefing when you open Coach."),
        findsOneWidget,
      );
      expect(backend.sentTo('POST /api/v1/briefings/today'), isEmpty);
    });

    testWidgets(
      'neither shows without a block, consent, or on an earlier day',
      (tester) async {
        final backend = FakeBackend();
        serveCoach(
          backend,
          today: todayBriefing(availability: 'AI_CONSENT_NEEDED'),
        );
        await pumpWith(tester, backend);
        expect(find.byType(TodayCoachCard), findsOneWidget);
        expect(find.text('Open Coach'), findsNothing);
        expect(find.text('Next session'.toUpperCase()), findsNothing);

        backend.serveTraining();
        await tester.tap(find.bySemanticsLabel('Previous day'));
        await tester.settle();
        expect(find.byType(TodayNextSessionCard), findsNothing);
        expect(find.byType(TodayCoachCard), findsNothing);
      },
    );

    test('the opening line skips headings and charts, and drops markers', () {
      expect(
        openingLine(
          '## Headline\n\n{{chart:body-energy from=a to=b}}\n'
          '- Trend weight is down 0.6 kg {{stat:s1}}, on plan {{ctx:goals}}.',
        ),
        'Trend weight is down 0.6 kg, on plan.',
      );
      expect(openingLine('## Only a heading'), isNull);
      expect(openingLine(null), isNull);
    });
  });
}
