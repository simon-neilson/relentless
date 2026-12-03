import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart'
    show Scrollable, Size, Text, ValueKey;
import 'package:relentless/app.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/stats/bmr_working.dart';
import 'package:relentless/features/stats/show_working.dart';
import 'package:relentless/features/stats/stats_format.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/goldens.dart';
import '../../helpers/resting_burn_people.dart';

/// Resting burn's Show the working sheet (FR-TRD-06), drawn for each of the
/// server's made-up people: someone new, steady, back after a gap, an old
/// weigh-in then this week's, a weigh-in typed wrong, and the rest. Each is
/// the server's own answer for that person, so the sheet is read here as they
/// would read it.
void main() {
  // The day the server's made-up people are looking from.
  final today = DateTime(2026, 6, 30, 10);

  Future<FakeBackend> openSheet(
    WidgetTester tester,
    String person, {
    Size? screen,
  }) async {
    if (screen == null) {
      tester.usePhoneScreen();
    } else {
      tester.view.physicalSize = screen;
      tester.view.devicePixelRatio = 2;
      addTearDown(tester.view.reset);
    }
    final backend = await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => today)],
    );
    backend.stats.restingBurnPerson = person;
    await tester.skipSplash();
    await tester.tap(find.text('Resting burn'));
    await tester.settle();
    return backend;
  }

  Finder sheetScroll() => find
      .descendant(
        of: find.byType(WorkingPanel),
        matching: find.byType(Scrollable),
      )
      .first;

  Future<void> openFullWorking(WidgetTester tester) async {
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('workingHow')),
      300,
      scrollable: sheetScroll(),
    );
    await Scrollable.ensureVisible(
      tester.element(find.byKey(const ValueKey('workingHow'))),
      alignment: 0.5,
    );
    await tester.settle();
    await tester.tap(find.text('See the full working'));
    await tester.settle();
  }

  /// Every piece of text on the sheet, top to bottom.
  List<String> sheetText(WidgetTester tester) => [
    for (final text in tester.widgetList<Text>(
      find.descendant(
        of: find.byType(WorkingPanel),
        matching: find.byType(Text),
      ),
    ))
      text.data ?? text.textSpan?.toPlainText() ?? '',
  ];

  group('for every made-up person', () {
    for (final person in RestingBurnPeople.ids) {
      testWidgets(person, (tester) async {
        // Tall, so the whole sheet is built and nothing hides below the fold.
        await openSheet(tester, person, screen: const Size(786, 9000));
        final e = RestingBurnPeople.explanation(person);
        final b = e['bmr'] as Map<String, Object?>?;

        expect(find.byType(WorkingPanel), findsOneWidget);
        expect(find.text('Resting burn'), findsWidgets);
        if (b == null) {
          // Nothing to work from yet: the server's one sentence says why.
          expect(find.text('${e['summary']}'), findsOneWidget);
          return;
        }

        // The answer: the figure, how sure it is, why, and what to do.
        final value = e['value'] as num?;
        if (value == null) {
          expect(find.text('No figure yet'), findsOneWidget);
        } else {
          expect(
            find.text(
              '${StatsFormat.whole(value)} kcal a day',
              findRichText: true,
            ),
            findsOneWidget,
          );
        }
        final flag = b['flag'] as String?;
        final label = b['confidenceLabel'] as String?;
        if (flag != null) {
          expect(find.text(flag), findsOneWidget);
        } else if (label != null) {
          expect(find.text(label), findsOneWidget);
          expect(
            find.text(
              'give or take ${StatsFormat.whole(b['plusMinus'] as num)}',
            ),
            findsOneWidget,
          );
        }
        for (final line in (b['why']! as List<Object?>).cast<String>()) {
          expect(find.text(line), findsOneWidget);
        }
        for (final note
            in (b['weighInNotes']! as List<Object?>).cast<String>()) {
          expect(find.text(note), findsOneWidget);
        }
        expect(find.text('NEXT'), findsOneWidget);
        expect(find.text('${b['next']}'), findsOneWidget);

        // The one equation, with a ? where there's nothing to put in. What's
        // shown adds up: eaten less what was burned is the weight change.
        expect(find.byType(BmrEquation), findsOneWidget);
        if (b['observed'] case final num resting) {
          final eaten = b['meanIntake']! as num;
          final active = b['meanActive']! as num;
          expect(
            find.text('burned ${StatsFormat.whole(resting + active)}'),
            findsOneWidget,
          );
          expect(eaten - (resting + active), b['impliedBalance']);
        }
        for (final term in ['eaten', 'resting', 'active', 'weight change']) {
          expect(find.text(term), findsOneWidget);
        }
        expect(
          find.text('?'),
          findsNWidgets(
            [
              'meanIntake',
              'observed',
              'meanActive',
              'impliedBalance',
            ].where((term) => b[term] == null).length,
          ),
        );

        // Nothing of the engine's own words above the fold.
        final upFront = sheetText(tester).join('\n').toLowerCase();
        for (final word in [
          'window',
          'coverage',
          'trend',
          'prior',
          'stored',
          'sum',
          'lambda',
          'blend',
          'reconstruct',
          'null',
        ]) {
          expect(
            RegExp('\\b$word').hasMatch(upFront),
            isFalse,
            reason: '"$word" shows on the sheet for $person',
          );
        }

        // The full working opens without anything overflowing or throwing.
        await openFullWorking(tester);
        expect(tester.takeException(), isNull);
        for (final note in (e['notes']! as List<Object?>).cast<String>()) {
          expect(find.text(note), findsOneWidget);
        }
        if (b['marginNote'] case final String note) {
          expect(find.text(note), findsOneWidget);
        }
        expect(
          find.textContaining('${e['worked']}'.split('\n').first),
          findsOneWidget,
        );
      });
    }
  });

  testWidgets('an old weigh-in, then this week\'s: the weigh-ins are trusted, '
      'and the smoothed weight is shown to be the one behind', (tester) async {
    await openSheet(tester, "an old weigh-in, then this week's");

    expect(find.text('Early read'), findsOneWidget);
    expect(find.text('give or take 250'), findsOneWidget);
    expect(find.textContaining('which puts it at 1,357'), findsOneWidget);
    // The note on the smoothed weight, with the picture that shows it.
    expect(
      find.textContaining("It's a slow average still catching up"),
      findsOneWidget,
    );
    await tester.scrollUntilVisible(
      find.text('WEIGHT CHANGE · +1.93 KG IN 20 DAYS'),
      200,
      scrollable: sheetScroll(),
    );
    expect(find.text('your smoothed weight'), findsOneWidget);
    expect(find.text('the change read from them'), findsOneWidget);
  });

  testWidgets('someone new sees a starting figure and what would check it', (
    tester,
  ) async {
    await openSheet(tester, 'first weigh-in');

    expect(find.text('Starting figure'), findsOneWidget);
    expect(find.text('?'), findsNWidgets(4));
    expect(
      find.text(
        "Your own numbers go here once there's a weight change to measure.",
      ),
      findsOneWidget,
    );
    expect(find.textContaining('weigh in again in a few days'), findsOneWidget);
  });

  testWidgets('a figure outside the expected range is flagged, with no give '
      'or take', (tester) async {
    await openSheet(tester, 'logs only part of each day');

    expect(find.text('Below the expected range'), findsOneWidget);
    expect(find.textContaining('give or take 1'), findsNothing);
  });

  testWidgets('a weigh-in left out is marked on the chart', (tester) async {
    await openSheet(tester, 'a weigh-in typed wrong');

    await tester.scrollUntilVisible(
      find.text('left out'),
      200,
      scrollable: sheetScroll(),
    );
    expect(find.text('left out'), findsOneWidget);
  });

  testWidgets('a weigh-in worth checking is ringed on the chart, up front', (
    tester,
  ) async {
    await openSheet(tester, "today's weigh-in is 6 kg up");

    expect(
      find.textContaining('Check the weigh-in of 95.6 kg'),
      findsOneWidget,
    );
    // Nothing is said about the weigh-ins but what to do, so the picture comes
    // up beside it without the full working being opened.
    await tester.scrollUntilVisible(
      find.text('worth checking'),
      200,
      scrollable: sheetScroll(),
    );
    expect(find.text('worth checking'), findsOneWidget);
  });

  testWidgets('the days say how many counted, and why the rest did not', (
    tester,
  ) async {
    await openSheet(
      tester,
      "an old weigh-in, then this week's",
      screen: const Size(786, 9000),
    );
    await openFullWorking(tester);

    expect(find.text('EATEN AND ACTIVE · 6 OF 20 DAYS LOGGED'), findsOneWidget);
    expect(find.text('6 logged on the day'), findsOneWidget);
    expect(find.text('14 filled in later, not counted'), findsOneWidget);
    expect(
      find.textContaining("Days filled in later aren't counted"),
      findsOneWidget,
    );
    // Whole numbers in the list of what went in, as the lines above show them.
    expect(find.text('1,357 kcal'), findsOneWidget);
    expect(find.text('20 days'), findsOneWidget);
  });

  group('images', () {
    for (final (person, image) in [
      ("an old weigh-in, then this week's", 'resting_burn_old_weigh_in'),
      ('first weigh-in', 'resting_burn_first_weigh_in'),
      ('back after two months, a week in', 'resting_burn_back_after_a_gap'),
    ]) {
      testWidgets(person, skip: skipGoldens, (tester) async {
        await openSheet(tester, person);

        await expectLater(
          find.byType(RelentlessApp),
          matchesGoldenFile('../../goldens/images/$image.png'),
        );
      });
    }

    testWidgets(
      'the full working, for an old weigh-in then this week\'s',
      skip: skipGoldens,
      (tester) async {
        await openSheet(
          tester,
          "an old weigh-in, then this week's",
          screen: const Size(786, 6400),
        );
        await openFullWorking(tester);

        await expectLater(
          find.byType(RelentlessApp),
          matchesGoldenFile(
            '../../goldens/images/resting_burn_full_working.png',
          ),
        );
      },
    );
  });
}
