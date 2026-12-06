import 'package:dio/dio.dart' show ListParam;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart'
    show AppLifecycleState, Scrollable, ValueKey;
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/health_connect/sync/background_sync.dart';
import 'package:relentless/features/health_connect/sync/hc_records.dart';
import 'package:relentless/features/health_connect/sync/health_connect_screen.dart';
import 'package:relentless/features/health_connect/sync/sync_types.dart';
import 'package:relentless/features/health_connect/sync/health_sync_source.dart';
import 'package:relentless/features/log/day_data.dart';
import 'package:relentless/features/log/day_history_screen.dart';
import 'package:relentless/features/today/goals_data.dart';
import 'package:relentless/features/today/today_data.dart';
import 'package:relentless/features/today/today_more_cards.dart';
import 'package:relentless/features/today/today_screen.dart';
import 'package:relentless/features/stats/show_working.dart';

import '../../helpers/fake_stats.dart';
import '../../helpers/app_harness.dart';
import '../coaching/coach_fixtures.dart' show coachOutput, sse;
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_health_sync.dart';

/// Scrolls the steps tile to the middle of the screen, clear of the bars.
Future<void> showSteps(WidgetTester tester) async {
  await tester.scrollUntilVisible(
    find.text('Steps'),
    200,
    scrollable: find.byType(Scrollable).last,
  );
  await Scrollable.ensureVisible(
    tester.element(find.text('Steps')),
    alignment: 0.5,
  );
  await tester.pump();
}

/// Scrolls the protein bar into view, under the cards above it.
Future<void> showProtein(WidgetTester tester) async {
  await tester.scrollUntilVisible(
    find.byKey(const ValueKey('proteinBar')),
    200,
    scrollable: find.byType(Scrollable).last,
  );
  await tester.pump();
}

/// Today (FR-TRD-01), laid out like the design canvas, with made-up figures.
void main() {
  final monday = DateTime(2026, 6, 15, 10);

  Future<FakeBackend> pumpToday(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    return backend;
  }

  testWidgets("leads with what's left, then the coach, sleep and the next "
      'session (§7.4)', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/briefings/today'] = (_) =>
        FakeBackend.json(200, {
          'date': '2026-06-15',
          'availability': 'AVAILABLE',
          'briefing': {
            'id': 'b1',
            'status': 'READY',
            'finishedAt': '2026-06-15T00:00:00Z',
            // The coach's usual shape: a goals table first (FR-COACH-06).
            'bodyMd':
                '## 🎯 Goals\n\n| Goal | Now | Status |\n|---|---|---|\n'
                '| Train 4 days | 2 of 4 {{stat:s1}} | 🟡 Close |\n\n'
                '**Good start.** Keep protein high tonight.\n\n'
                '## 🏋️ Training\n\nPush day.',
          },
        });
    backend.handlers['GET /api/v1/training/next'] = (_) =>
        FakeBackend.json(200, {'name': 'Push', 'volumeToBeat': 12340});
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();

    // Calories left is the first card, then the coach's line.
    final left = tester.getTopLeft(find.byKey(const ValueKey('budgetCard')));
    final coach = tester.getTopLeft(find.byType(CoachLineCard));
    final ring = tester.getTopLeft(find.text('kcal surplus so far'));
    expect(left.dy, lessThan(coach.dy));
    expect(coach.dy, lessThan(ring.dy));
    // It leads with words, never the table's header row or a marker.
    expect(
      find.textContaining('Good start. Keep protein high tonight.'),
      findsOneWidget,
    );
    expect(find.textContaining('| Goal'), findsNothing);
    expect(find.textContaining('{{'), findsNothing);
    // The coach's heading, and the bar's Goals.
    expect(find.text('Goals'), findsNWidgets(2));
    expect(find.text('Training'), findsOneWidget);
    expect(find.text("Read today's briefing"), findsOneWidget);

    await tester.scrollUntilVisible(
      find.byType(NextSessionCard),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.text('Resting heart rate'), findsOneWidget);
    expect(find.text('Push'), findsOneWidget);
    expect(find.text('12,340 kg to beat'), findsOneWidget);
    await tester.settle();
  });

  test('hours and minutes', () {
    expect(hoursAndMinutes(7.25), '7 h 15 m');
  });

  testWidgets('reloads when an entry is logged anywhere in the app', (
    tester,
  ) async {
    final backend = await pumpToday(tester);
    const stats = 'GET /api/v1/stats/days/2026-06-15';
    const day = 'GET /api/v1/days/2026-06-15';
    final statsBefore = backend.sentTo(stats).length;
    final dayBefore = backend.sentTo(day).length;
    expect(statsBefore, greaterThan(0));

    ProviderScope.containerOf(tester.element(find.byType(TodayScreen)))
        .read(entriesChangedProvider.notifier)
        .changed();
    await tester.settle();

    expect(backend.sentTo(stats).length, greaterThan(statsBefore));
    expect(backend.sentTo(day).length, greaterThan(dayBefore));
  });

  testWidgets("reloads the day's targets when a goal changes", (tester) async {
    // Confirming or editing a goal changes the macro bars and the budget,
    // which come with the day's figures.
    final backend = await pumpToday(tester);
    const stats = 'GET /api/v1/stats/days/2026-06-15';
    final before = backend.sentTo(stats).length;

    ProviderScope.containerOf(tester.element(find.byType(TodayScreen)))
        .read(goalsChangedProvider.notifier)
        .changed();
    await tester.settle();

    expect(backend.sentTo(stats).length, greaterThan(before));
  });

  testWidgets("opens the day's history and undo straight from Today", (
    tester,
  ) async {
    await pumpToday(tester);

    final button = find.byKey(const ValueKey('todayHistory'));
    await tester.scrollUntilVisible(
      button,
      200,
      scrollable: find.byType(Scrollable).last,
    );
    await tester.pump();
    await tester.tap(button);
    await tester.settle();

    expect(find.byType(DayHistoryScreen), findsOneWidget);
  });

  testWidgets('shows energy in, active burn, Estimated BMR and the balance', (
    tester,
  ) async {
    await pumpToday(tester);

    expect(find.text('TODAY'), findsOneWidget);
    expect(find.text('15 June'), findsOneWidget);
    // At 10 am, 10 of the day's 24 hours of Estimated BMR are burnt:
    // 1,851 × 10/24 = 771, so the balance is 1,954 − (1,155 + 771) = +28.
    expect(find.text('28'), findsOneWidget);
    // No sign on the ring's number: the caption says which way it goes.
    expect(find.text('kcal surplus so far'), findsOneWidget);
    expect(find.text('1,954 kcal', findRichText: true), findsOneWidget);
    // Active burn shows in its parts (the energy card's categories test).
    expect(find.text('771 kcal', findRichText: true), findsOneWidget);
    expect(find.text('Resting burn: so far, of 1,851 today'), findsOneWidget);
    expect(find.text('14-day average: 780 kcal deficit a day'), findsOneWidget);
  });

  testWidgets('shows the calories left against the target deficit', (
    tester,
  ) async {
    await pumpToday(tester);

    // Budget = 3,006 burn (all of today's BMR + active so far) − 500 target
    // deficit = 2,506; eaten 1,954, so 552 left, on track.
    expect(find.byKey(const ValueKey('budgetLeft')), findsOneWidget);
    expect(find.text('552'), findsOneWidget);
    expect(find.text('kcal left'), findsOneWidget);
    expect(find.text('On track'), findsOneWidget);
    expect(find.text('Budget 2,506 kcal · eaten 1,954 kcal'), findsOneWidget);
    expect(
      find.text('Target deficit 500 kcal · on course for a 1,052 kcal deficit'),
      findsOneWidget,
    );

    await tester.tap(find.byKey(const ValueKey('budgetCard')));
    await tester.settle();
    expect(
      find.text('Burn: today\'s resting burn + active so far'),
      findsOneWidget,
    );
    expect(find.text('3,006 kcal'), findsOneWidget);
    expect(find.text('− 500 kcal'), findsOneWidget);
  });

  testWidgets('says holding steady for a target deficit of zero (NFR-UX-12)', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    final stats = backend.stats;
    final days = backend.prefixHandlers['GET /api/v1/stats/days/']!;
    backend.prefixHandlers['GET /api/v1/stats/days/'] = (request) {
      if (request.options.path.endsWith('/tiles')) return days(request);
      final day = stats.day(request.options.path.split('/').last);
      day['targets'] = [
        {
          'name': 'Daily deficit',
          'metric': 'energy.balance',
          'comparator': 'about',
          'value': 0,
          'unit': 'kcal',
        },
      ];
      day['budget'] = FakeStats.holdingBudget;
      return FakeBackend.json(200, day);
    };
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();

    // Budget = the whole 3,006 burn; eaten 1,954, so 1,052 left.
    expect(find.text('1,052'), findsOneWidget);
    expect(
      find.text('Holding steady · on course to finish 1,052 kcal under level'),
      findsOneWidget,
    );
    expect(find.textContaining('Target deficit'), findsNothing);
    expect(find.text('kcal over level so far'), findsOneWidget);
    expect(
      find.text('14-day average: 780 kcal under level a day'),
      findsOneWidget,
    );
    expect(find.textContaining('deficit'), findsNothing);

    await tester.tap(find.byKey(const ValueKey('budgetCard')));
    await tester.settle();
    expect(find.text('− 0 kcal'), findsNothing);
    expect(
      find.text(
        "You're holding steady, so your budget is the day's whole burn.",
      ),
      findsOneWidget,
    );
  });

  testWidgets('shows macros against targets, measurements and the timeline', (
    tester,
  ) async {
    await pumpToday(tester);
    await showProtein(tester);

    expect(find.text('190 g of 160 g', findRichText: true), findsOneWidget);
    expect(find.text('114 g'), findsOneWidget);
    // Carbs has no target of its own, so it shows the budget's default.
    expect(find.text('of 240 g, default'), findsOneWidget);
    await showSteps(tester);
    await tester.scrollUntilVisible(
      find.text('84.4 kg', findRichText: true),
      120,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.text('84.4 kg', findRichText: true), findsOneWidget);
    expect(find.text('trend 84.6'), findsOneWidget);
    expect(find.text('11,000'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Kangaroo fillet, sweet potato mash'),
      120,
    );
    expect(find.text('Estimated'), findsOneWidget);
    expect(find.text('−455 kcal'), findsOneWidget);
    // Timed entries sit under By time (FR-TRD-18).
    expect(find.text('By time'), findsOneWidget);
    await tester.settle();
  });

  testWidgets('tapping the protein bar shows so far, the target and what is '
      'left', (tester) async {
    final semantics = tester.ensureSemantics();
    await pumpToday(tester);
    await showProtein(tester);

    expect(find.text('So far'), findsNothing);
    expect(
      find.bySemanticsLabel('Protein: 190 g of 160 g target'),
      findsOneWidget,
    );

    await Scrollable.ensureVisible(
      tester.element(find.byKey(const ValueKey('proteinBar'))),
      alignment: 0.5,
    );
    await tester.pump();
    await tester.tap(find.byKey(const ValueKey('proteinBar')));
    await tester.settle();

    expect(find.text('So far'), findsOneWidget);
    expect(find.text('190 g'), findsOneWidget);
    expect(find.text("Day's target"), findsOneWidget);
    expect(find.text('160 g'), findsOneWidget);
    // 190 g against an at-least target of 160 g: 30 g over, 119%.
    expect(find.text('Over by'), findsOneWidget);
    expect(find.text('30 g'), findsOneWidget);
    expect(find.text("119% of the day's target"), findsOneWidget);

    await tester.tap(find.byKey(const ValueKey('proteinBar')));
    await tester.settle();
    expect(find.text('So far'), findsNothing);
    semantics.dispose();
  });

  testWidgets('Estimated BMR keeps building up as the day goes on', (
    tester,
  ) async {
    var now = monday;
    tester.usePhoneScreen();
    await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => now)],
    );
    await tester.skipSplash();
    expect(find.text('771 kcal', findRichText: true), findsOneWidget);

    now = DateTime(2026, 6, 15, 12);
    await tester.pump(const Duration(minutes: 1));
    await tester.pump();

    expect(find.text('926 kcal', findRichText: true), findsOneWidget);
  });

  testWidgets('the words under resting burn are the ones its working sheet '
      'says beside the figure', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    final stats = backend.stats;
    final days = backend.prefixHandlers['GET /api/v1/stats/days/']!;
    backend.prefixHandlers['GET /api/v1/stats/days/'] = (request) {
      if (request.options.path.endsWith('/tiles')) return days(request);
      final day = stats.day(request.options.path.split('/').last);
      // The server writes them, so Today and the sheet never differ.
      day['estimatedBmr'] = {
        ...(day['estimatedBmr']! as Map<String, Object?>),
        'note': 'Last checked 21 April',
      };
      return FakeBackend.json(200, day);
    };
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();

    expect(
      find.text('Resting burn: so far, of 1,851 today · Last checked 21 April'),
      findsOneWidget,
    );
  });

  test('half the BMR is burnt by midday, none before, all after', () {
    final day = DateTime(2026, 6, 15);
    expect(bmrShareAt(day, DateTime(2026, 6, 15, 12)), 0.5);
    expect(bmrShareAt(day, DateTime(2026, 6, 14, 23)), 0);
    expect(bmrShareAt(day, DateTime(2026, 6, 16, 1)), 1);
  });

  testWidgets('resting burn opens its working: the answer first, the sums a '
      'tap away', (tester) async {
    await pumpToday(tester);

    await tester.tapCentred(find.text('Resting burn'));
    await tester.settle();

    expect(find.byType(WorkingPanel), findsOneWidget);
    expect(find.text('SHOW THE WORKING'), findsOneWidget);
    // The answer first (FR-TRD-06): the figure, how sure it is, and why.
    expect(find.text('1,902 kcal a day', findRichText: true), findsOneWidget);
    expect(find.text('Early read'), findsOneWidget);
    expect(find.text('give or take 220'), findsOneWidget);
    expect(find.textContaining('put it at 2,193 on their own'), findsOneWidget);
    // No engine words, and the formula is a layer down.
    expect(find.textContaining('window'), findsNothing);
    expect(find.text('FORMULA'), findsNothing);
    final sheet = find
        .descendant(
          of: find.byType(WorkingPanel),
          matching: find.byType(Scrollable),
        )
        .first;
    await tester.scrollUntilVisible(
      find.text('See the full working'),
      300,
      scrollable: sheet,
    );
    await centre(tester, find.text('See the full working'));
    await tester.tap(find.text('See the full working'));
    await tester.settle();
    await tester.scrollUntilVisible(
      find.text('FORMULA'),
      300,
      scrollable: sheet,
    );
    expect(
      find.textContaining(
        'these 6 days on their own = 2,400 − 400 − (−193) = 2,193',
      ),
      findsOneWidget,
    );
  });

  testWidgets(
    'the coach suggests a change, previews it with past days, and applies it',
    (tester) async {
      final backend = await pumpToday(tester);
      await tester.tapCentred(find.text('Resting burn'));
      await tester.settle();
      final sheet = find
          .descendant(
            of: find.byType(WorkingPanel),
            matching: find.byType(Scrollable),
          )
          .first;

      // Nothing is asked for until the card is opened (FR-TRD-10).
      await tester.scrollUntilVisible(
        find.text('See what your coach suggests'),
        300,
        scrollable: sheet,
      );
      expect(backend.sentTo('GET /api/v1/stats/working/suggestions'), isEmpty);
      await centre(tester, find.text('See what your coach suggests'));
      await tester.tap(find.text('See what your coach suggests'));
      await tester.settle();
      expect(find.text('Days it looks back'), findsOneWidget);
      expect(find.text('7 days → 28 days'), findsOneWidget);
      expect(find.text("Today's figure: 1,902 → 1,998"), findsOneWidget);
      expect(
        find.text(
          'Two of the days it looks back over were logged only in part.',
        ),
        findsOneWidget,
      );

      await centre(tester, find.text('Preview'));
      await tester.tap(find.text('Preview'));
      await tester.settle();
      expect(find.text('PREVIEW'), findsOneWidget);
      expect(
        find.text('7 days → 28 days · suggested by your coach'),
        findsOneWidget,
      );
      expect(find.text('Calories left today: 96 kcal more'), findsOneWidget);
      expect(find.text('PAST DAYS, RECALCULATED'), findsOneWidget);
      final preview = backend.sentTo('POST /api/v1/calc-profiles/preview').last;
      expect((preview.body! as Map)['figure'], 'bmr.estimate');
      expect((preview.body! as Map)['changes'], {'bmr.windowDays': 28});
      // Nothing is saved until Apply.
      expect(backend.sentTo('POST /api/v1/calc-profiles'), isEmpty);

      await tester.tap(find.text('1 year'));
      await tester.settle();
      expect(
        (backend.sentTo('POST /api/v1/calc-profiles/preview').last.body!
            as Map)['window'],
        'last:365',
      );
      await tester.scrollUntilVisible(find.text('Days on budget'), 200);
      expect(find.text('Days on budget'), findsOneWidget);

      await tester.tap(find.text('Apply'));
      await tester.settle();
      final saved = backend.sentTo('POST /api/v1/calc-profiles').single;
      expect((saved.body! as Map)['changes'], {'bmr.windowDays': 28});
      expect(find.text('PREVIEW'), findsNothing);
    },
  );

  testWidgets(
    'asking about a figure answers within its bounds and offers a preview',
    (tester) async {
      final backend = await pumpToday(tester);
      backend.handlers['POST /api/v1/stats/working/questions'] = (_) => sse([
        (
          'done',
          coachOutput(
            task: 'working_ask',
            question: 'What would make it steadier?',
            body:
                'It looks back only a week, so one jump moves it a lot.\n\n'
                "> It can't tell water from fat.\n\n"
                '{{preview:bmr.windowDays=28|Days it looks back|7}}',
          ),
        ),
      ]);
      await tester.tapCentred(find.text('Resting burn'));
      await tester.settle();

      // Pinned at the bottom of the sheet (FR-TRD-11).
      await tester.tap(find.text('Ask about this figure'));
      await tester.settle();
      expect(find.text("What can't this figure tell me?"), findsOneWidget);
      // A change is the person's to make: previewed first, applied by them.
      expect(
        find.textContaining('nothing changes unless you apply it'),
        findsOneWidget,
      );

      await tester.tap(find.text('What would make it steadier?'));
      await tester.settle();
      final asked = backend.sentTo('POST /api/v1/stats/working/questions');
      expect(asked.single.options.data, {
        'figure': 'bmr.estimate',
        'date': '2026-06-30',
        'question': 'What would make it steadier?',
        'followUpOf': null,
      });
      expect(
        find.text('It looks back only a week, so one jump moves it a lot.'),
        findsOneWidget,
      );
      expect(find.text("It can't tell water from fat."), findsOneWidget);

      await centre(tester, find.text('Preview: Days it looks back 28 days'));
      await tester.tap(find.text('Preview: Days it looks back 28 days'));
      await tester.settle();
      expect(find.text('PREVIEW'), findsOneWidget);
      expect(
        find.text('7 days → 28 days · suggested by your coach'),
        findsOneWidget,
      );
      // Nothing is saved until Apply.
      expect(backend.sentTo('POST /api/v1/calc-profiles'), isEmpty);
    },
  );

  testWidgets('Not now hides a suggestion', (tester) async {
    final backend = await pumpToday(tester);
    await tester.tapCentred(find.text('Resting burn'));
    await tester.settle();
    final sheet = find
        .descendant(
          of: find.byType(WorkingPanel),
          matching: find.byType(Scrollable),
        )
        .first;
    await tester.scrollUntilVisible(
      find.text('See what your coach suggests'),
      300,
      scrollable: sheet,
    );
    await centre(tester, find.text('See what your coach suggests'));
    await tester.tap(find.text('See what your coach suggests'));
    await tester.settle();
    await centre(tester, find.text('Not now'));
    await tester.tap(find.text('Not now'));
    await tester.settle();

    expect(
      backend.sentTo('POST /api/v1/stats/working/suggestions/dismiss'),
      hasLength(1),
    );
    expect(find.text('7 days → 28 days'), findsNothing);
  });

  testWidgets('Active burn shows what it is made of', (tester) async {
    await pumpToday(tester);

    await tester.tapCentred(find.text('Steps burn'));
    await tester.settle();

    expect(find.byType(WorkingPanel), findsOneWidget);
    // As pictures first (FR-TRD-06): the sum and the last four weeks.
    expect(find.text('THE SUM'), findsOneWidget);
    expect(find.text('workouts'), findsOneWidget);
    expect(find.text('720'), findsOneWidget);
    final sheet = find
        .descendant(
          of: find.byType(WorkingPanel),
          matching: find.byType(Scrollable),
        )
        .first;
    await tester.scrollUntilVisible(
      find.text('25 of 28 days logged.'),
      200,
      scrollable: sheet,
    );
    expect(find.text('LAST 4 WEEKS'), findsOneWidget);
    // Then what it's made of, with the sources and which counted.
    await tester.scrollUntilVisible(find.text('Push'), 200, scrollable: sheet);
    expect(find.text("WHAT IT'S MADE OF"), findsOneWidget);
    expect(find.text('Steps'), findsWidgets);
    expect(find.text('Not counted'), findsOneWidget);
    expect(
      find.text("Coach's estimate 300, watch 250: the larger counts"),
      findsOneWidget,
    );
    // The sources take the place of the bare numbers.
    expect(find.text('Your numbers'.toUpperCase()), findsNothing);
  });

  testWidgets('the energy card shows active burn in its categories', (
    tester,
  ) async {
    await pumpToday(tester);

    // With resting burn, the four a day's burn is shared out between.
    expect(find.text('Resting burn'), findsOneWidget);
    expect(find.text('Steps burn'), findsOneWidget);
    expect(find.text('Workouts'), findsOneWidget);
    expect(find.text('Other'), findsOneWidget);
    expect(find.text('610 kcal', findRichText: true), findsOneWidget);

    await Scrollable.ensureVisible(
      tester.element(find.text('Workouts')),
      alignment: 0.5,
    );
    await tester.pump();
    await tester.tap(find.text('Workouts'));
    await tester.settle();
    await tester.scrollUntilVisible(
      find.text("WHAT IT'S MADE OF"),
      200,
      scrollable: find
          .descendant(
            of: find.byType(WorkingPanel),
            matching: find.byType(Scrollable),
          )
          .first,
    );
    expect(find.text("WHAT IT'S MADE OF"), findsOneWidget);
  });

  testWidgets('Eaten opens its breakdown too', (tester) async {
    final backend = await pumpToday(tester);

    await tester.tap(find.text('Eaten'));
    await tester.settle();

    expect(find.byType(WorkingPanel), findsOneWidget);
    expect(
      backend
          .sentTo('GET /api/v1/stats/explain')
          .any((r) => r.options.queryParameters['figure'] == 'energy.intake'),
      isTrue,
    );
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

  group('left open overnight', () {
    late DateTime now;

    Future<FakeBackend> pumpAt(WidgetTester tester, DateTime at) async {
      now = at;
      tester.usePhoneScreen();
      final backend = await tester.pumpApp(
        overrides: [clockProvider.overrideWithValue(() => now)],
      );
      await tester.skipSplash();
      return backend;
    }

    testWidgets('shows the new day when the app comes back to the front', (
      tester,
    ) async {
      final backend = await pumpAt(tester, DateTime(2026, 6, 15, 22));
      expect(find.text('15 June'), findsOneWidget);

      void become(AppLifecycleState state) =>
          tester.binding.handleAppLifecycleStateChanged(state);
      become(AppLifecycleState.inactive);
      become(AppLifecycleState.hidden);
      become(AppLifecycleState.paused);
      // Overnight, with the phone asleep, nothing ticks.
      now = DateTime(2026, 6, 16, 6, 56);
      become(AppLifecycleState.hidden);
      become(AppLifecycleState.inactive);
      become(AppLifecycleState.resumed);
      await tester.settle();

      expect(find.text('16 June'), findsOneWidget);
      expect(backend.sentTo('GET /api/v1/days/2026-06-16'), isNotEmpty);
    });

    testWidgets('moves on to the new day while it is on screen', (
      tester,
    ) async {
      await pumpAt(tester, DateTime(2026, 6, 15, 23, 59));
      expect(find.text('15 June'), findsOneWidget);

      // Midnight isn't the end of the day: the cut-off hour is.
      now = DateTime(2026, 6, 16, 0, 1);
      await tester.pump(const Duration(minutes: 1));
      await tester.settle();
      expect(find.text('15 June'), findsOneWidget);

      now = DateTime(2026, 6, 16, 3, 1);
      await tester.pump(const Duration(minutes: 1));
      await tester.settle();
      expect(find.text('16 June'), findsOneWidget);
    });
  });

  group('long-pressing steps', () {
    const stats = 'GET /api/v1/stats/days/2026-06-15';
    const sync = 'POST /api/v1/sync/health-connect';

    /// A backend whose step count goes up once the phone has synced, so a
    /// fresh figure shows. [syncFails] answers the sync with an error.
    FakeBackend withSync({bool syncFails = false}) {
      final backend = FakeBackend();
      var steps = 11000;
      final day = backend.handlers;
      day.addAll({
        'GET /api/v1/sync/status': (_) => FakeBackend.json(200, {
          'lastSyncedAt': null,
          'registryVersion': 1,
          'types': [
            {
              'key': 'steps',
              'record': 'StepsRecord',
              'storedAs': 'DAILY_ACTIVITY',
              'aggregation': 'SUM',
              'defaultState': 'ENABLED',
              'enabled': true,
              'importable': true,
              'claudeSees': true,
              'retentionDays': null,
              'unit': null,
              'measurementType': null,
              'health': 'OK',
              'lastSyncedAt': null,
              'lastArrivedAt': null,
              'count': 0,
              'countLast7Days': 0,
              'lastError': null,
              'lastErrorAt': null,
              'changeToken': 'steps-token-0',
            },
          ],
          'syncedMeasurementTypes': <String>[],
          'backgroundIntervalMinutes': 60,
          'historyDays': 365,
          'hrRawRetentionDays': 30,
        }),
        sync: (_) {
          if (syncFails) return FakeBackend.problem(503, 'Unavailable.');
          steps = 12345;
          return FakeBackend.json(200, {
            'created': 0,
            'updated': 1,
            'unchanged': 0,
            'deleted': 0,
            'merged': 0,
            'attached': 0,
            'skipped': 0,
          });
        },
      });
      day[stats] = (_) => FakeBackend.json(200, {
        ...backend.stats.day('2026-06-15'),
        'steps': steps,
      });
      // The steps tile reads the same count (FR-TRD-09).
      day['$stats/tiles'] = (request) {
        final asked = request.options.queryParameters['metrics'];
        final metrics = asked is ListParam ? asked.value : asked as List;
        final tiles = backend.stats.tiles('2026-06-15', metrics);
        return FakeBackend.json(200, {
          ...tiles,
          'tiles': [
            for (final tile in tiles['tiles']! as List)
              (tile as Map)['metric'] == 'activity.steps'
                  ? {...tile, 'value': steps}
                  : tile,
          ],
        });
      };
      return backend;
    }

    Future<FakeBackend> open(
      WidgetTester tester, {
      bool connected = true,
      bool syncFails = false,
      FakeHealthSyncSource? health,
    }) async {
      tester.usePhoneScreen();
      final backend = withSync(syncFails: syncFails);
      health ??= FakeHealthSyncSource();
      health.hourly[SyncType.steps] = [HcTotal(DateTime(2026, 6, 15, 8), 500)];
      await tester.pumpApp(
        backend: backend,
        healthConnected: connected,
        overrides: [
          clockProvider.overrideWithValue(() => monday),
          healthSyncSourceProvider.overrideWithValue(health),
          backgroundSyncSchedulerProvider.overrideWithValue(
            FakeSyncScheduler(),
          ),
        ],
      );
      await tester.skipSplash();
      return backend;
    }

    testWidgets('reads Health Connect again and shows the new count', (
      tester,
    ) async {
      final backend = await open(tester);
      final syncsBefore = backend.sentTo(sync).length;
      final statsBefore = backend.sentTo(stats).length;

      await showSteps(tester);
      await tester.longPress(find.text('Steps'));
      await tester.pump();
      await tester.settle();

      expect(backend.sentTo(sync).length, greaterThan(syncsBefore));
      expect(backend.sentTo(stats).length, greaterThan(statsBefore));
      expect(find.text('12,345'), findsOneWidget);
      expect(find.text('Refreshing…'), findsNothing);
    });

    testWidgets('says so when the sync fails', (tester) async {
      await open(tester, syncFails: true);

      await showSteps(tester);
      await tester.longPress(find.text('Steps'));
      await tester.pump();
      await tester.settle();

      expect(
        find.text(
          'The last sync stopped while sending to Relentless: the server '
          'turned it down. Tap Sync now to try again.',
        ),
        findsOneWidget,
      );
      expect(find.text('Details'), findsOneWidget);
      expect(find.text('11,000'), findsOneWidget);
    });

    testWidgets('points to Settings when Health Connect is not connected', (
      tester,
    ) async {
      final backend = await open(tester, connected: false);

      await showSteps(tester);
      await tester.longPress(find.text('Steps'));
      await tester.pump();
      await tester.settle();

      expect(backend.sentTo(sync), isEmpty);
      expect(
        find.text(
          "Health Connect isn't set up yet, so steps can't be refreshed.",
        ),
        findsOneWidget,
      );

      await tester.tap(find.text('Set up'));
      await tester.settle();
      expect(find.byType(HealthConnectScreen), findsOneWidget);
    });

    testWidgets('says when steps permission is missing', (tester) async {
      await open(
        tester,
        health: FakeHealthSyncSource(
          readable: SyncType.values.toSet()..remove(SyncType.steps),
        ),
      );

      await showSteps(tester);
      await tester.longPress(find.text('Steps'));
      await tester.pump();
      await tester.settle();

      expect(
        find.text(
          "Relentless doesn't have permission to read steps in Health Connect.",
        ),
        findsOneWidget,
      );
    });

    testWidgets('says when a sync is already running', (tester) async {
      final health = FakeHealthSyncSource();
      await open(tester, health: health);
      health.hanging.add(SyncType.steps);

      await showSteps(tester);
      await tester.longPress(find.text('Steps'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 500));
      expect(find.text('Refreshing…'), findsOneWidget);

      await showSteps(tester);
      await tester.longPress(find.text('Steps'));
      await tester.pump();

      expect(
        find.text(
          'A sync is already running. Steps will update when it finishes.',
        ),
        findsOneWidget,
      );
      // Let the stuck read time out, so the test ends cleanly.
      await tester.pump(const Duration(minutes: 11));
      await tester.pump(const Duration(seconds: 10));
    });
  });
}

/// Scrolls [finder] to the middle of its scroll view, clear of the sheet's
/// edge, before a tap.
Future<void> centre(WidgetTester tester, Finder finder) async {
  await Scrollable.ensureVisible(tester.element(finder), alignment: 0.5);
  await tester.pumpAndSettle();
}
