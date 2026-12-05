import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:health/health.dart';
import 'package:material_ui/material_ui.dart'
    show Offset, Scrollable, Size, ValueKey;
import 'package:relentless/app.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';
import 'package:relentless/routing/app_routes.dart';

import '../features/coaching/coach_fixtures.dart' show coachOutput, sse;
import '../features/log/log_test_helpers.dart';
import '../features/recap/recap_fixture.dart';
import '../helpers/app_harness.dart';
import '../helpers/fake_backend.dart';
import '../helpers/fake_health_connect.dart';
import '../helpers/fake_log_backend.dart';
import '../helpers/goldens.dart';

/// Screens as they look on a phone, rendered on Linux. After an intended
/// change, CI renders new ones: see README.md, "Tests and checks".
void main() {
  testWidgets('splash, fully drawn', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(startup: Completer<String>().future);
    await tester.pump(const Duration(milliseconds: 1750));

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/splash.png'),
    );
  });

  // Today and Trends use FakeStats's made-up figures in the canvas's layout,
  // on Monday 15 June as on the canvas.
  final monday = DateTime(2026, 6, 15, 10);

  testWidgets('today tab', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/today.png'),
    );
  });

  // Your week (FR-COACH-11): Today's card, then the story's first two cards,
  // with a made-up week.
  testWidgets('your week, on Today and as a story', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/recap/week'] = (_) =>
        FakeBackend.json(200, recapWeek);
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/your_week_today.png'),
    );

    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/your_week_verdict.png'),
    );

    await tester.tapAt(const Offset(350, 400));
    await tester.settle();
    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/your_week_goal.png'),
    );

    // Share this card (FR-COACH-12): the preview, names hidden by default.
    await tester.tap(find.byTooltip('Share this card'));
    await tester.settle();
    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/your_week_share.png'),
    );
  });

  testWidgets('trends tab, body and energy chart', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    await tester.goTo(AppRoutes.trends);
    await tester.settle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/trends.png'),
    );
  });

  // Gym attendance (FR-TRN-29) against a made-up "Train 5 days a week" goal.
  Future<void> gymAttendance(WidgetTester tester, String period) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/goals'] = (_) => FakeBackend.json(200, {
      'date': '2026-06-15',
      'goals': [
        {
          'id': 'g1',
          'sectionId': 'sec-goals',
          'name': 'Train 5 days a week',
          'kind': 'MEASURED',
          'metric': 'gym.days',
          'comparator': 'AT_LEAST',
          'target': 5,
          'unit': 'days',
          'cadence': 'WEEKLY',
          'showOnToday': true,
          'value': 1,
          'status': 'ON_TRACK',
          'severity': 0.0,
          'progress': 0.2,
          'periodFrom': '2026-06-15',
          'periodTo': '2026-06-21',
          'history': [
            'DONE',
            'BEHIND',
            'DONE',
            'DONE',
            'BEHIND',
            'DONE',
            'DONE',
          ],
          'summary': 'Train 5 days a week',
          'showsCount': true,
        },
      ],
    });
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    await tester.goTo(AppRoutes.trends);
    await tester.settle();
    await tester.tap(find.text(period));
    await tester.settle();
    final card = find.byKey(const ValueKey('trendsGymAttendance'));
    await tester.scrollUntilVisible(
      card,
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.drag(find.byType(Scrollable).first, const Offset(0, -260));
    await tester.settle();
  }

  testWidgets('trends, gym attendance by week', skip: skipGoldens, (
    tester,
  ) async {
    await gymAttendance(tester, '90D');
    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/gym_attendance_weeks.png'),
    );
  });

  testWidgets('trends, gym attendance this week', skip: skipGoldens, (
    tester,
  ) async {
    await gymAttendance(tester, '7D');
    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/gym_attendance_week.png'),
    );
  });

  testWidgets('show the working, resting burn', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    await tester.tap(find.text('Resting burn'));
    await tester.settle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/show_the_working.png'),
    );
  });

  testWidgets(
    'show the working, resting burn, whole sheet',
    skip: skipGoldens,
    (tester) async {
      // A tall screen, so the whole sheet shows in one image (FR-TRD-06).
      tester.view.physicalSize = const Size(786, 6400);
      tester.view.devicePixelRatio = 2;
      addTearDown(tester.view.reset);
      await tester.pumpApp(
        overrides: [clockProvider.overrideWithValue(() => monday)],
      );
      await tester.skipSplash();
      await tester.tap(find.text('Resting burn'));
      await tester.settle();
      // With the coach's suggestions opened (FR-TRD-10).
      await tester.tap(find.text('See what your coach suggests'));
      await tester.settle();

      await expectLater(
        find.byType(RelentlessApp),
        matchesGoldenFile('images/show_the_working_resting_burn.png'),
      );
    },
  );

  testWidgets(
    'show the working, active burn as pictures, whole sheet',
    skip: skipGoldens,
    (tester) async {
      tester.view.physicalSize = const Size(786, 4000);
      tester.view.devicePixelRatio = 2;
      addTearDown(tester.view.reset);
      await tester.pumpApp(
        overrides: [clockProvider.overrideWithValue(() => monday)],
      );
      await tester.skipSplash();
      await tester.tap(find.text('Active burn'));
      await tester.settle();

      await expectLater(
        find.byType(RelentlessApp),
        matchesGoldenFile('images/show_the_working_active_burn.png'),
      );
    },
  );

  testWidgets(
    'settings preview of a coach suggestion, whole screen',
    skip: skipGoldens,
    (tester) async {
      // Tall, so Today, past days and what moves show in one image (FR-ENG-02).
      tester.view.physicalSize = const Size(786, 3600);
      tester.view.devicePixelRatio = 2;
      addTearDown(tester.view.reset);
      await tester.pumpApp(
        overrides: [clockProvider.overrideWithValue(() => monday)],
      );
      await tester.skipSplash();
      await tester.tap(find.text('Resting burn'));
      await tester.settle();
      for (final text in ['See what your coach suggests', 'Preview']) {
        await tester.scrollUntilVisible(
          find.text(text),
          400,
          scrollable: find.byType(Scrollable).last,
        );
        await Scrollable.ensureVisible(
          tester.element(find.text(text)),
          alignment: 0.5,
        );
        await tester.settle();
        await tester.tap(find.text(text));
        await tester.settle();
      }

      await expectLater(
        find.byType(RelentlessApp),
        matchesGoldenFile('images/settings_preview_suggestion.png'),
      );
    },
  );

  testWidgets(
    'ask about this figure, with an answer and a preview button',
    skip: skipGoldens,
    (tester) async {
      tester.view.physicalSize = const Size(786, 2400);
      tester.view.devicePixelRatio = 2;
      addTearDown(tester.view.reset);
      final backend = await tester.pumpApp(
        overrides: [clockProvider.overrideWithValue(() => monday)],
      );
      backend.handlers['POST /api/v1/stats/working/questions'] = (_) => sse([
        (
          'done',
          coachOutput(
            task: 'working_ask',
            question: 'What would make it steadier?',
            body:
                'Looking back further would. It looks back only 7 days '
                "{{stat:s1}}, and over a week your weigh-ins can't pin a "
                'weight change, so it learns slowly.\n\n'
                '> Set it to look back 28 days, the usual.\n\n'
                '{{preview:bmr.windowDays=28|Days it looks back|7}}',
          ),
        ),
      ]);
      await tester.skipSplash();
      await tester.tap(find.text('Resting burn'));
      await tester.settle();
      await tester.tap(find.text('Ask about this figure'));
      await tester.settle();
      await tester.tap(find.text('What would make it steadier?'));
      await tester.settle();

      await expectLater(
        find.byType(RelentlessApp),
        matchesGoldenFile('images/working_ask.png'),
      );
    },
  );

  testWidgets('quick profile, in onboarding', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    await tester.pumpApp(profileComplete: false);
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/quick_profile.png'),
    );
  });

  testWidgets('data and privacy', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp();
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Privacy & security'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Data & privacy'));
    await tester.pumpAndSettle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/data_privacy.png'),
    );
  });

  testWidgets('your coach, one section written', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.sections[1].addAll({
      'bodyMd': 'Reach 92 kg by the end of June, and keep my strength.',
      'status': 'ACTIVE',
      'updatedAt': '2026-11-20T02:00:00Z',
    });
    final goals = backend.checklists[backend.sections[1]['id']]!;
    goals[0]['status'] = 'COVERED';
    goals[1]['status'] = 'COVERED';
    goals[2]['status'] = 'PARTIAL';
    backend.staleSections.add(backend.sections[1]['id']! as String);
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('About you'));
    await tester.pumpAndSettle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/your_coach.png'),
    );
  });

  testWidgets('a section, formatted', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.sections[1].addAll({
      'bodyMd':
          '## Targets\n\n'
          '- Reach **92 kg** by the end of June\n'
          '- Keep my squat at 140 kg\n\n'
          '| Phase | Until | Focus |\n|---|---|---|\n'
          '| Cut | 30 Jun | Fat loss |\n| Hold | 30 Sep | Maintenance |',
      'status': 'ACTIVE',
      'validFrom': '2026-12-01',
      'validTo': '2027-06-30',
      'updatedAt': '2026-11-20T02:00:00Z',
    });
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('About you'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Goals & phases'));
    await tester.pumpAndSettle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/section_reading.png'),
    );
  });

  testWidgets("a section's checklist", skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    final goals = backend.checklists[backend.sections[1]['id']]!;
    goals[0].addAll({
      'status': 'COVERED',
      'note': 'Lose fat while keeping strength.',
    });
    goals[1]['status'] = 'COVERED';
    goals[2]['status'] = 'PARTIAL';
    goals[4]['status'] = 'SKIPPED';
    goals[5]['status'] = 'NOT_RELEVANT';
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('About you'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Goals & phases'));
    await tester.pumpAndSettle();
    // The whole checklist, down to its last item.
    await tester.scrollUntilVisible(
      find.text("Non-negotiables: things you won't give up"),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    await tester.pumpAndSettle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/section_checklist.png'),
    );
  });

  testWidgets('section editor, with a draft', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    await tester.pumpApp();
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('About you'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Health & medical'));
    await tester.pumpAndSettle();
    // An empty section leads with the interview; writing is the quieter link.
    await tester.tap(find.text('Write it yourself'));
    await tester.pumpAndSettle();
    await tester.enterText(
      find.bySemanticsLabel('What your coach should know'),
      '## Conditions\n\n- Asthma since childhood\n\n'
      '## Medication\n\n- Salbutamol before hard sessions',
    );
    await tester.settle();
    // Leave and come back, so the draft notice shows.
    await tester.tap(find.byTooltip('Back'));
    await tester.settle();
    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/section_editor.png'),
    );
  });

  testWidgets('section history, with changes', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()
      ..saveSection(1, 'Reach 95 kg\nKeep my strength')
      ..saveSection(1, 'Reach 92 kg\nKeep my strength\nSleep 8 hours');
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('About you'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Goals & phases'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('History'));
    await tester.pumpAndSettle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/section_history.png'),
    );
  });

  testWidgets('welcome tour, first step', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(tourSeen: false, signedIn: false);
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/tour_welcome.png'),
    );
  });

  testWidgets('welcome tour, last step', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(tourSeen: false, signedIn: false);
    await tester.skipSplash();
    for (var i = 0; i < 7; i++) {
      await tester.tap(find.text('Next'));
      await tester.settle();
    }

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/tour_privacy.png'),
    );
  });

  testWidgets('welcome tour, the interview step', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    await tester.pumpApp(tourSeen: false, signedIn: false);
    await tester.skipSplash();
    for (var i = 0; i < 6; i++) {
      await tester.tap(find.text('Next'));
      await tester.settle();
    }

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/tour_interview.png'),
    );
  });

  for (final (steps, name) in [(2, 'tour_goals'), (3, 'tour_getting_there')]) {
    testWidgets('welcome tour, $name', skip: skipGoldens, (tester) async {
      tester.usePhoneScreen();
      // Reduced motion, so the step shows its finished picture.
      tester.platformDispatcher.accessibilityFeaturesTestValue =
          const FakeAccessibilityFeatures(disableAnimations: true);
      addTearDown(
        tester.platformDispatcher.clearAccessibilityFeaturesTestValue,
      );
      await tester.pumpApp(tourSeen: false, signedIn: false);
      await tester.skipSplash();
      for (var i = 0; i < steps; i++) {
        await tester.tap(find.text('Next'));
        await tester.settle();
      }

      await expectLater(
        find.byType(RelentlessApp),
        matchesGoldenFile('images/$name.png'),
      );
    });
  }

  testWidgets('sign-in', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(signedIn: false);
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/sign_in.png'),
    );
  });

  testWidgets('consent', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(consentsComplete: false);
    await tester.skipSplash();
    await tester.tap(find.text('Terms of use'));
    await tester.settle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/consent.png'),
    );
  });

  testWidgets('Health Connect probe results', skip: skipGoldens, (
    tester,
  ) async {
    tester.usePhoneScreen();
    final now = DateTime(2026, 11, 29, 17);
    RecordStamp at(Duration ago) => RecordStamp(
      start: now.subtract(ago),
      end: now.subtract(ago),
      source: 'com.sec.android.app.shealth',
    );
    final health = FakeHealthConnect(
      granted: false,
      readable: {
        HealthDataType.STEPS,
        HealthDataType.WORKOUT,
        HealthDataType.HEART_RATE,
        HealthDataType.HEART_RATE_VARIABILITY_RMSSD,
      },
      records: {
        HealthDataType.STEPS: [
          at(const Duration(days: 700)),
          at(const Duration(hours: 1)),
        ],
        HealthDataType.WORKOUT: [
          at(const Duration(days: 90)),
          at(const Duration(days: 2)),
        ],
        HealthDataType.HEART_RATE: [
          at(const Duration(days: 400)),
          at(const Duration(minutes: 20)),
        ],
      },
    );
    await tester.pumpApp(
      advancedTools: true,
      overrides: [
        healthConnectGatewayProvider.overrideWithValue(health),
        clockProvider.overrideWithValue(() => now),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tapText('Help & advanced');
    await tester.tapText('Health Connect probe');
    await tester.tap(find.text('Ask for access and run'));
    await tester.pumpAndSettle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/health_connect_probe.png'),
    );
  });

  // A warning sign written in Log (FR-COACH-09): the message is still
  // logged, and the prompt to seek care follows it, in the words the default
  // list gives a knock to the head with a symptom.
  testWidgets('log, a prompt to seek care', skip: skipGoldens, (tester) async {
    await openLog(
      tester,
      prepare: (log) => log.messages.addAll([
        {
          'from': 'person',
          'text':
              'A banana after soccer. Copped an elbow in the game and '
              "I've had a headache since",
          'events': [
            FakeLogBackend.alert(
              'a knock to the head with symptoms',
              careLine:
                  'Go to the emergency department or call 000 if you were '
                  "knocked out, you've vomited, the headache is getting "
                  "worse, you're confused or very drowsy, you're seeing "
                  'double, or you have a seizure, neck pain, or weak or '
                  'tingling arms or legs. Otherwise see a doctor before you '
                  'train or play again.',
            ),
          ],
        },
        {
          'from': 'coach',
          'text': 'Logged the banana. A headache after a knock needs checking.',
          'events': [
            log.logged([log.food('Banana', kcal: 105, protein: 1.3)]),
          ],
        },
      ]),
    );

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/log_care_prompt.png'),
    );
  });
}
