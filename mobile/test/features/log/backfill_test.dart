import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

/// Backfilled estimates from the weight change across a gap (FR-BACK-08).
/// Made-up figures.
void main() {
  Json day(
    String date, {
    num? kcal,
    String basis = 'TYPICAL',
    int logged = 0,
    int active = 400,
  }) => {
    'date': date,
    'loggedKcal': logged,
    'activeKcal': active,
    'activityBasis': basis,
    'burn': 2000 + active,
    'targetKcal': 1865,
    'food': kcal == null
        ? null
        : {
            'kcal': kcal,
            'proteinG': 140,
            'carbsG': 187,
            'fatG': 56,
            'sugarG': 40,
            'fibreG': null,
            'alcoholStd': null,
          },
    'activity': basis == 'TYPICAL'
        ? {'steps': 8000, 'activeKcal': active}
        : null,
    'working': [
      'Weight fell 0.10 kg a day across 4 weigh-ins (17 Nov to 24 Nov): a '
          'deficit of 770 kcal a day at 7,700 kcal per kg.',
      'A 3-day gap uses 21% weight change and 79% your recent average (a '
          'deficit of 300 kcal a day): a deficit of 400 kcal a day.',
      'Burn: Estimated BMR 2,000 + activity $active kcal = ${2000 + active} '
          'kcal.',
    ],
    'activityWorking': <String>[],
  };

  final gap = {
    'from': '2026-11-20',
    'to': '2026-11-22',
    'weighIns': 4,
    'weighInsFrom': '2026-11-17',
    'weighInsTo': '2026-11-24',
    'kgPerDay': -0.1,
    'weightBalance': -770,
    'recentBalance': -300,
    'trustPercent': 21,
    'balance': -400,
    'capped': false,
    'bmr': 2000,
    'macroDays': 21,
    'estimatedKcal': 5200,
    'days': [
      day('2026-11-20', kcal: 2000),
      day('2026-11-21', kcal: 2500, basis: 'RECORDED', active: 900),
      day('2026-11-22', kcal: 700, logged: 1300),
    ],
  };

  void serveGap(FakeLogBackend log) {
    log.backend.handlers['GET /api/v1/estimates/gaps'] = (_) =>
        FakeBackend.json(200, {
          'gaps': [gap],
        });
    log.backend.handlers['POST /api/v1/estimates'] = (_) {
      final saved = log.food(
        'Backfilled estimate',
        kcal: 2000,
        provenance: 'RECONSTRUCTED',
        on: '2026-11-20',
      );
      // Once saved, the gap is filled.
      log.backend.handlers['GET /api/v1/estimates/gaps'] = (_) =>
          FakeBackend.json(200, {'gaps': <Json>[]});
      return FakeBackend.json(201, {
        'changesetId': 'c0000000-0000-4000-8000-000000000099',
        'entries': [saved],
        'undoSeconds': 10,
      });
    };
  }

  testWidgets('the card offers the estimate for the newest gap', (
    tester,
  ) async {
    await openLog(tester, prepare: serveGap);

    expect(
      find.text('No food logged from Fri 20 Nov to Sun 22 Nov.'),
      findsOneWidget,
    );
    expect(
      find.text('Your weight says a deficit of about 400 kcal a day.'),
      findsOneWidget,
    );
    // The "tell me roughly" card gives way to it.
    expect(find.textContaining('Tell me roughly'), findsNothing);
  });

  testWidgets('review shows each day and its working, and saving logs it', (
    tester,
  ) async {
    final log = await openLog(tester, prepare: serveGap);

    await tester.tap(find.text('Review estimate'));
    await tester.settle();

    expect(find.text('Backfilled estimate'), findsOneWidget);
    expect(find.text('Fri 20 Nov to Sun 22 Nov'), findsOneWidget);
    expect(
      find.text('2,000 kcal · P 140 g · C 187 g · F 56 g'),
      findsOneWidget,
    );
    expect(
      find.text('Everyday movement: 8,000 steps · 400 kcal'),
      findsOneWidget,
    );
    expect(find.text('Recorded: 900 kcal'), findsOneWidget);
    expect(
      find.text(
        'Everyday movement: 8,000 steps · 400 kcal · 1,300 kcal logged',
      ),
      findsOneWidget,
    );

    await tester.ensureVisible(find.text('Recorded: 900 kcal'));
    await tester.tap(find.text('Recorded: 900 kcal'));
    await tester.settle();
    expect(
      find.text('Burn: Estimated BMR 2,000 + activity 900 kcal = 2900 kcal.'),
      findsOneWidget,
    );

    await tester.tap(find.text('Save 3 days'));
    await tester.settle();

    expect(log.backend.sentTo('POST /api/v1/estimates').single.body, {
      'from': '2026-11-20',
      'to': '2026-11-22',
    });
    expect(find.text('Backfilled Fri 20 Nov to Sun 22 Nov'), findsWidgets);
    expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
    expect(find.text('Review estimate'), findsNothing);
  });

  testWidgets('tell me instead starts the conversational back-fill', (
    tester,
  ) async {
    final log = await openLog(tester, prepare: serveGap);

    await tester.tap(find.text('Tell me instead'));
    await tester.settle();

    expect(log.backend.sentTo('POST /api/v1/conversations').last.body, {
      'task': 'backfill',
      'fresh': true,
    });
    expect(
      tester.widget<TextField>(find.byType(TextField).last).controller!.text,
      'From Fri 20 Nov to Sun 22 Nov, ',
    );
  });

  testWidgets('the card can be put away', (tester) async {
    await openLog(tester, prepare: serveGap);

    await tester.tap(find.byTooltip('Not now'));
    await tester.settle();

    expect(find.textContaining('No food logged'), findsNothing);
  });
}
