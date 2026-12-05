import 'package:flutter_test/flutter_test.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart'
    show AnimatedRotation, Scrollable, Size, Text, ValueKey;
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
    void Function(Map<String, Object?> explanation)? change,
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
    backend.stats.changeRestingBurn = change;
    await tester.skipSplash();
    await tester.tapCentred(find.text('Resting burn'));
    await tester.settle();
    return backend;
  }

  // Tall, so the whole sheet is built and nothing hides below the fold.
  const tall = Size(786, 12000);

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

  List<String> strings(Object? list) =>
      ((list ?? const <Object?>[]) as List<Object?>).cast<String>();

  List<Map<String, Object?>> maps(Object? list) =>
      ((list ?? const <Object?>[]) as List<Object?>)
          .cast<Map<String, Object?>>();

  group('for every made-up person', () {
    for (final person in RestingBurnPeople.ids) {
      testWidgets(person, (tester) async {
        await openSheet(tester, person, screen: tall);
        final e = RestingBurnPeople.explanation(person);
        final b = e['bmr']! as Map<String, Object?>;

        expect(find.byType(WorkingPanel), findsOneWidget);
        expect(find.text('Resting burn'), findsWidgets);

        // The answer: the figure, what it is, how sure it is, why in two
        // lines, the one thing to do, and anything else to know.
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
        expect(find.text('${b['about']}'), findsOneWidget);
        final flag = b['flag'] as String?;
        final label = b['confidenceLabel'] as String?;
        if (flag != null) {
          expect(find.text(flag), findsOneWidget);
          // A flagged figure has no give or take: not beside the flag, and
          // not on the chart of the weeks behind it.
          expect(b['plusMinus'], isNull);
          expect(
            find.textContaining(RegExp(r'^give or take \d')),
            findsNothing,
          );
          expect(find.text('its give or take'), findsNothing);
        } else if (label != null) {
          expect(find.text(label), findsOneWidget);
          expect(
            find.text(
              'give or take ${StatsFormat.whole(b['plusMinus']! as num)}',
            ),
            findsOneWidget,
          );
        }
        // A figure nothing has checked lately has a clock, not bars that say
        // it's as sure as ever.
        expect(
          find.descendant(
            of: find.byType(BmrConfidenceLine),
            matching: find.byIcon(LucideIcons.clock),
          ),
          b['lastChecked'] == null ? findsNothing : findsOneWidget,
        );
        final why = strings(b['why']);
        expect(why, hasLength(2));
        for (final line in why) {
          expect(find.text(line), findsOneWidget);
        }
        final upFront = strings(b['notes']);
        expect(upFront.length, lessThanOrEqualTo(2));
        for (final note in upFront) {
          expect(find.text(note), findsOneWidget);
        }
        expect(find.text('NEXT'), findsOneWidget);
        expect(find.text('${b['next']}'), findsOneWidget);
        // The next step sits straight under the why, above any note, so it's
        // on the first screen whatever else there is to say.
        final nextAt = tester.getTopLeft(find.text('${b['next']}')).dy;
        expect(nextAt, greaterThan(tester.getTopLeft(find.text(why.last)).dy));
        for (final note in upFront) {
          expect(nextAt, lessThan(tester.getTopLeft(find.text(note)).dy));
        }

        // The one equation. With numbers to put in it, it's drawn as tiles,
        // with a ? where one is missing, and what's shown adds up: eaten less
        // what was burned is the weight change.
        final equation = b['equation']! as Map<String, Object?>;
        final known = equation['known'] == true;
        expect(
          find.text('${equation['heading']}'.toUpperCase()),
          findsOneWidget,
        );
        expect(
          find.byType(BmrEquationRow),
          known ? findsOneWidget : findsNothing,
        );
        expect(find.text('${equation['caption']}'), findsOneWidget);
        if (equation['weightLine'] case final String line) {
          expect(find.text(line), findsOneWidget);
        }
        if (known) {
          final eaten = equation['eaten'] as num?;
          final resting = equation['resting'] as num?;
          final active = equation['active'] as num?;
          final change = equation['weightChange'] as num?;
          // The bracket is named and given no total: what these days put
          // resting at isn't the figure the app goes by, so their sum would be
          // a number of nothing.
          expect(find.text('burned'), findsOneWidget);
          expect(find.textContaining(RegExp(r'^burned \S')), findsNothing);
          if (resting != null) {
            expect(eaten! - (resting + active!), change);
            // Named for the days it's worked out over, so it isn't taken for
            // the figure at the top of the sheet.
            expect(find.text('${equation['restingLabel']}'), findsOneWidget);
          } else {
            expect(find.text('resting'), findsOneWidget);
          }
          for (final term in ['eaten', 'active', 'weight change']) {
            expect(find.text(term), findsOneWidget);
          }
          // The weight change tile is in kcal a day like the rest, with the
          // kilos it stands for under it.
          if (b['weightChange'] case final num kg when change != null) {
            expect(
              find.text('${StatsFormat.change(kg, places: 2)} kg'),
              findsOneWidget,
            );
          }
          expect(
            find.text('?'),
            findsNWidgets(
              [eaten, resting, active, change].where((t) => t == null).length,
            ),
          );
        }

        // The pictures, each with the server's words, and none drawn with
        // nothing to show.
        final daysTitle = b['daysTitle'] as String?;
        if (daysTitle != null) {
          expect(find.text(daysTitle.toUpperCase()), findsOneWidget);
        }
        for (final note in strings(b['dayNotes'])) {
          expect(find.text(note), findsOneWidget);
        }
        final weighIns = [
          'weighIns',
          'weighInsApart',
          'weighInsLeftOut',
        ].fold(0, (sum, key) => sum + maps(b[key]).length);
        expect(
          find.text('YOUR WEIGH-INS'),
          weighIns > 1 ? findsOneWidget : findsNothing,
        );
        if (weighIns > 1) {
          if (b['weighInsNote'] case final String note) {
            expect(find.text(note), findsOneWidget);
          }
          expect(
            find.text('not used'),
            maps(b['weighInsApart']).isEmpty ? findsNothing : findsOneWidget,
          );
          expect(
            find.text('left out'),
            maps(b['weighInsLeftOut']).isEmpty ? findsNothing : findsOneWidget,
          );
          // The weight trend is drawn only where the sheet says it's behind
          // the weigh-ins. Anywhere else it would be a line with no words to
          // go with it.
          expect(
            find.text('your weight trend'),
            b['trendOff'] == true ? findsOneWidget : findsNothing,
          );
        }
        final scale = maps(b['scale']);
        expect(
          find.text(scale.length > 1 ? 'HOW IT MOVED' : 'HOW SURE IT IS'),
          scale.isEmpty ? findsNothing : findsOneWidget,
        );
        for (final key in ['movedNote', 'giveOrTakeNote']) {
          if (b[key] case final String note) {
            expect(find.text(note), findsOneWidget);
          }
        }
        final history = maps(b['history']);
        if (b['historyTitle'] case final String title when history.length > 1) {
          expect(find.text(title.toUpperCase()), findsOneWidget);
          // What the line is, where it shows the figure leaving what it
          // started from.
          if (b['historyNote'] case final String note) {
            expect(find.text(note), findsOneWidget);
          }
        }
        // Suggestions are about a figure's settings: none without a figure.
        // The card comes after the full working, which lists those settings.
        expect(
          find.text('COACH SUGGESTS'),
          value == null ? findsNothing : findsOneWidget,
        );
        if (value != null) {
          expect(
            tester.getTopLeft(find.text('COACH SUGGESTS')).dy,
            greaterThan(
              tester.getTopLeft(find.text('See the full working')).dy,
            ),
          );
        }
        // The range expected is drawn only for a figure flagged against it,
        // where the lines above have just said what it is.
        expect(
          find.textContaining('the range expected, '),
          flag == null ? findsNothing : findsOneWidget,
        );

        // None of the engine's own words before the full working is opened.
        final shown = sheetText(tester).join('\n').toLowerCase();
        for (final word in [
          'window',
          'coverage',
          'smoothed',
          'prior',
          'stored',
          'sum',
          'margin',
          'observed',
          'lambda',
          'blend',
          'reconstruct',
          'backfill',
          'outlier',
          'confidence',
          'null',
        ]) {
          expect(
            RegExp('\\b$word').hasMatch(shown),
            isFalse,
            reason: '"$word" shows on the sheet for $person',
          );
        }

        // The full working opens without anything overflowing or throwing,
        // and everything the server has to say is somewhere on the sheet.
        await openFullWorking(tester);
        expect(tester.takeException(), isNull);
        for (final note in strings(e['notes'])) {
          expect(find.text(note), findsOneWidget);
        }
        final worked = '${e['worked'] ?? ''}'.split('\n');
        if ('${e['formula'] ?? ''}'.isNotEmpty) {
          // One paragraph for each line, so a line that wraps still reads as
          // one.
          for (final line in '${e['formula']}'.split('\n') + worked) {
            expect(find.text(line), findsOneWidget);
          }
        }
      });
    }
  });

  testWidgets('an old weigh-in, then this week\'s: the weigh-ins are trusted, '
      'and the weight trend is said to be the one behind', (tester) async {
    await openSheet(tester, "an old weigh-in, then this week's");

    expect(find.text('Rough estimate'), findsOneWidget);
    expect(find.text('give or take 270'), findsOneWidget);
    expect(find.textContaining('put it at 1,946 on their own'), findsOneWidget);
    expect(
      find.textContaining("It's the trend that's behind, not the weigh-ins"),
      findsOneWidget,
    );
    expect(
      find.textContaining("Your weigh-in of 88.0 kg on 10 June isn't used"),
      findsOneWidget,
    );
    // The picture shows it: the weigh-ins the change is read from, the one
    // that isn't used, and the trend running below them.
    await tester.scrollUntilVisible(
      find.text('your weight trend'),
      200,
      scrollable: sheetScroll(),
    );
    expect(find.text('weigh-ins used'), findsOneWidget);
    expect(find.text('the change read from them'), findsOneWidget);
    expect(find.text('not used'), findsOneWidget);
  });

  testWidgets('someone new sees a rough estimate and what makes it theirs', (
    tester,
  ) async {
    await openSheet(tester, 'first weigh-in', screen: tall);

    expect(find.text('Rough estimate'), findsOneWidget);
    expect(find.text('give or take 260'), findsOneWidget);
    expect(
      find.textContaining('Weigh in again over the next few days'),
      findsOneWidget,
    );
    // Nothing to put in the equation yet, so it's said in words, with no
    // tiles of question marks; and one weigh-in isn't a chart.
    expect(find.text('HOW IT WILL BE WORKED OUT'), findsOneWidget);
    expect(find.byType(BmrEquationRow), findsNothing);
    expect(find.text('?'), findsNothing);
    expect(find.text('YOUR WEIGH-INS'), findsNothing);
    // One figure, with its give or take, and nothing else on the scale.
    expect(find.text('HOW SURE IT IS'), findsOneWidget);
    expect(find.textContaining('the range expected'), findsNothing);
  });

  testWidgets('back after a long gap: when it was last checked, and the days '
      'missed are one row, not seventy', (tester) async {
    await openSheet(
      tester,
      'back after two months, first weigh-in',
      screen: tall,
    );

    expect(find.text('Last checked 21 April'), findsOneWidget);
    expect(find.text('give or take 180'), findsOneWidget);
    expect(find.textContaining('So it stays at 2,124'), findsOneWidget);
    expect(find.textContaining("There's no need to fill in"), findsOneWidget);
    expect(find.text('1 OF THE 70 DAYS IS LOGGED'), findsOneWidget);
    expect(find.text('1 logged'), findsOneWidget);
    expect(find.text('69 not logged'), findsOneWidget);

    await openFullWorking(tester);
    expect(
      find.text(
        '22 Apr to 29 June · 69 days · Nothing logged',
        findRichText: true,
      ),
      findsOneWidget,
    );
    expect(find.text('Nothing logged'), findsNothing);
  });

  testWidgets('a figure outside the range expected is flagged, with no give '
      'or take', (tester) async {
    await openSheet(tester, 'logs only part of each day', screen: tall);

    expect(find.text('Looks too low'), findsOneWidget);
    expect(find.textContaining('give or take'), findsNothing);
    expect(find.textContaining('It\'s the number that makes'), findsOneWidget);
    expect(find.text('the range expected, 1,370 to 2,470'), findsOneWidget);
  });

  testWidgets('a weigh-in left out is marked on the chart', (tester) async {
    await openSheet(tester, 'a weigh-in typed wrong');

    expect(
      find.text('Correct or delete the weigh-in of 8.95 kg on 26 June.'),
      findsOneWidget,
    );
    await tester.scrollUntilVisible(
      find.text('left out'),
      200,
      scrollable: sheetScroll(),
    );
    expect(find.text('left out'), findsOneWidget);
  });

  testWidgets('a weigh-in set aside is drawn as not used', (tester) async {
    await openSheet(tester, "today's weigh-in is 6 kg up");

    expect(
      find.textContaining("It's set aside until your next weigh-in"),
      findsOneWidget,
    );
    expect(find.textContaining('Weigh in again tomorrow'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('not used'),
      200,
      scrollable: sheetScroll(),
    );
    expect(find.text('weigh-ins used'), findsOneWidget);
    expect(find.text('not used'), findsOneWidget);
  });

  testWidgets('a weigh-in worth checking is ringed on the chart', (
    tester,
  ) async {
    await openSheet(
      tester,
      'steady',
      change: (e) {
        final b = e['bmr']! as Map<String, Object?>;
        b['weighInToCheck'] = (b['weighIns']! as List<Object?>)[12];
      },
    );

    await tester.scrollUntilVisible(
      find.text('worth checking'),
      200,
      scrollable: sheetScroll(),
    );
    expect(find.text('worth checking'), findsOneWidget);
  });

  testWidgets('the days say how many are logged, and what the rest do', (
    tester,
  ) async {
    await openSheet(tester, 'one day in three logged', screen: tall);

    expect(find.text('9 OF THE 25 DAYS COUNT'), findsOneWidget);
    expect(find.text('3 June to 27 June'), findsOneWidget);
    expect(find.text('9 counted'), findsOneWidget);
    expect(find.text('16 not logged'), findsOneWidget);
    expect(
      find.textContaining('are taken to be like the ones that are'),
      findsOneWidget,
    );
  });

  testWidgets('days filled in later are shown as not counted', (tester) async {
    await openSheet(tester, 'days filled in later', screen: tall);

    expect(find.text('0 OF THE 12 DAYS ARE LOGGED'), findsOneWidget);
    expect(find.text('12 filled in later, not counted'), findsOneWidget);
    expect(
      find.textContaining("Days filled in later aren't counted"),
      findsOneWidget,
    );
  });

  testWidgets('a step in the weigh-ins: the day across it is left out', (
    tester,
  ) async {
    await openSheet(tester, 'a new scale', screen: tall);

    expect(find.text('26 OF THE 27 DAYS COUNT'), findsOneWidget);
    expect(find.text('26 counted'), findsOneWidget);
    expect(find.text('1 left out'), findsOneWidget);
  });

  testWidgets('the full working gives each line of arithmetic, and a share '
      'as the lines do', (tester) async {
    await openSheet(tester, "an old weigh-in, then this week's", screen: tall);
    await openFullWorking(tester);

    expect(
      find.text('these 6 days on their own = 2,600 − 500 − 154 = 1,946'),
      findsOneWidget,
    );
    // Whole numbers in the list of what went in, as the lines above show them.
    expect(find.text('1,946 kcal'), findsOneWidget);
    expect(find.text('3.6%'), findsOneWidget);
    // Each day says whether it counts, in the sheet's own words, and what was
    // eaten is called that.
    expect(find.text('2,600 eaten · 500 active · 89.6 kg'), findsWidgets);
    expect(find.text('counts'), findsNWidgets(6));
    expect(find.text('filled in later'), findsWidgets);
    expect(find.textContaining('% precise'), findsNothing);
    // The settings by their plain names, never their keys.
    expect(find.text('Calories in a kg of weight'), findsOneWidget);
    expect(find.textContaining('bmr.'), findsNothing);
    expect(find.textContaining('Parameter set'), findsNothing);
    // One held in kcal says so: a bare 40 beside its name is a number of
    // nothing.
    expect(
      find.text('How much resting burn itself changes in a typical week'),
      findsOneWidget,
    );
    expect(find.text('40 kcal'), findsOneWidget);
    // The sheet says the weight trend isn't used, so how the trend is worked
    // out isn't among the settings it lists.
    expect(find.text('How the weight trend is worked out'), findsNothing);
  });

  testWidgets('the chevron beside the full working turns over when it opens', (
    tester,
  ) async {
    await openSheet(tester, 'steady', screen: tall);
    AnimatedRotation chevron() => tester.widget<AnimatedRotation>(
      find.descendant(
        of: find.byKey(const ValueKey('workingHow')),
        matching: find.byType(AnimatedRotation),
      ),
    );

    expect(chevron().turns, 0);
    await openFullWorking(tester);
    // Open, it points up: never down at what's already showing.
    expect(chevron().turns, 0.5);
  });

  testWidgets('a line that leaves the usual figure is said to be the estimate '
      'settling', (tester) async {
    await openSheet(tester, 'two weeks into a diet', screen: tall);

    expect(
      find.text(
        'It began at the usual figure for your height, weight, age and sex '
        'and moves towards what your own days say. The line is the estimate '
        'settling, not your body changing.',
      ),
      findsOneWidget,
    );
    // And the bracket around resting and active has its name and no total.
    expect(find.text('burned'), findsOneWidget);
  });

  group('images', () {
    // Each with a screen tall enough to show the whole of its sheet.
    for (final (person, image, height) in [
      ("an old weigh-in, then this week's", 'resting_burn_old_weigh_in', 6000),
      ('first weigh-in', 'resting_burn_first_weigh_in', 3120),
      (
        'back after two months, first weigh-in',
        'resting_burn_back_after_a_gap',
        5520,
      ),
    ]) {
      testWidgets(person, skip: skipGoldens, (tester) async {
        await openSheet(tester, person);

        await expectLater(
          find.byType(RelentlessApp),
          matchesGoldenFile('../../goldens/images/$image.png'),
        );
      });

      // The whole sheet in one image: the answer, then its pictures.
      testWidgets('$person, the whole sheet', skip: skipGoldens, (
        tester,
      ) async {
        await openSheet(tester, person, screen: Size(786, height.toDouble()));

        await expectLater(
          find.byType(RelentlessApp),
          matchesGoldenFile('../../goldens/images/${image}_whole.png'),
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
          screen: const Size(786, 9000),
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
