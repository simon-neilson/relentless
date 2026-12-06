import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/clock.dart';

import '../../helpers/fake_stats.dart';
import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// The energy card's caption and spoken label on Today (FR-TRD-01, NFR-UX-12)
/// for every way a day's balance can read: none yet, level, over or under
/// level when holding steady, a surplus or a deficit, on an open day ("so
/// far") and a closed one. Made-up figures.
void main() {
  final monday = DateTime(2026, 6, 15, 10);

  /// At 10 am, 14 of the day's 24 hours of the made-up 1,851 kcal Estimated
  /// BMR are still to come, and an open day's balance leaves them out.
  const notYetBurnt = 1851 * 14 / 24;

  Future<void> pumpDay(
    WidgetTester tester, {
    required num? balance,
    required bool partial,
    required bool holding,
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    final days = backend.prefixHandlers['GET /api/v1/stats/days/']!;
    backend.prefixHandlers['GET /api/v1/stats/days/'] = (request) {
      if (request.options.path.endsWith('/tiles')) return days(request);
      final day = backend.stats.day(request.options.path.split('/').last);
      day['balance'] = balance;
      day['partial'] = partial;
      if (holding) {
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
      }
      return FakeBackend.json(200, day);
    };
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
  }

  final cases = <(String, num?, bool, bool, String, String)>[
    // (case, server balance, open day, holding, caption, spoken label)
    (
      'nothing yet, open',
      null,
      true,
      false,
      'kcal so far',
      'No balance yet: nothing logged',
    ),
    (
      'nothing yet, closed',
      null,
      false,
      false,
      'kcal balance',
      'No balance yet: nothing logged',
    ),
    (
      'holding, level so far',
      -notYetBurnt,
      true,
      true,
      'kcal, level so far',
      'Energy balance 0 kcal level. Show the working',
    ),
    (
      'holding, over level so far',
      -1052,
      true,
      true,
      'kcal over level so far',
      'Energy balance 28 kcal over level. Show the working',
    ),
    (
      'holding, under level so far',
      -1500,
      true,
      true,
      'kcal under level so far',
      'Energy balance 420 kcal under level. Show the working',
    ),
    (
      'holding, level',
      0,
      false,
      true,
      'kcal, level',
      'Energy balance 0 kcal level. Show the working',
    ),
    (
      'holding, over level',
      200,
      false,
      true,
      'kcal over level',
      'Energy balance 200 kcal over level. Show the working',
    ),
    (
      'holding, under level',
      -300,
      false,
      true,
      'kcal under level',
      'Energy balance 300 kcal under level. Show the working',
    ),
    (
      'surplus so far',
      -1052,
      true,
      false,
      'kcal surplus so far',
      'Energy balance 28 kcal surplus. Show the working',
    ),
    (
      'deficit so far',
      -1500,
      true,
      false,
      'kcal deficit so far',
      'Energy balance 420 kcal Deficit. Show the working',
    ),
    (
      'surplus',
      200,
      false,
      false,
      'kcal surplus',
      'Energy balance 200 kcal surplus. Show the working',
    ),
    (
      'deficit',
      -300,
      false,
      false,
      'kcal deficit',
      'Energy balance 300 kcal Deficit. Show the working',
    ),
  ];

  for (final (name, balance, partial, holding, caption, spoken) in cases) {
    testWidgets('the ring reads right: $name', (tester) async {
      final semantics = tester.ensureSemantics();
      await pumpDay(
        tester,
        balance: balance,
        partial: partial,
        holding: holding,
      );

      expect(find.text(caption), findsOneWidget);
      expect(find.bySemanticsLabel(spoken), findsOneWidget);
      semantics.dispose();
    });
  }
}
