import 'dart:convert';

import '../../helpers/api_spec.dart';

import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/today/budget_card.dart';
import 'package:relentless/features/today/energy_budget.dart';
import 'package:relentless/features/today/holding_steady.dart';
import 'package:relentless/features/today/today_energy_card.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/theme/tokens.g.dart';

/// Today's calories-left budget (FR-TRD-07), with made-up figures. The server
/// works the budget out (D74); the phone shows what it sends.
void main() {
  const deficitTarget = TargetView(
    byDefault: false,
    name: 'Daily deficit',
    metric: 'energy.balance',
    comparator: 'atMost',
    value: -500,
    unit: 'kcal',
  );

  /// A budget as the server sends it.
  Map<String, Object?> sent({
    String basis = 'DEFICIT',
    num burn = 2800,
    num targetDeficit = 500,
    required num eaten,
    num? budget,
    num severity = 0,
    String status = 'ON_TRACK',
  }) {
    final b = budget ?? burn - targetDeficit;
    return {
      'basis': basis,
      'burn': burn,
      'targetDeficit': targetDeficit,
      'budget': b,
      'eaten': eaten,
      'left': b - eaten,
      'deficit': burn - eaten,
      'severity': severity,
      'status': status,
    };
  }

  DayResponse day({
    num? out = 2800,
    num? eaten = 1500,
    List<TargetView> targets = const [deficitTarget],
    Map<String, Object?>? budget,
  }) => DayResponse.fromJson(
    apiJson(
      'DayResponse',
      apiJson('DayResponse', {
        'date': '2026-06-15',
        'partial': true,
        'out': out,
        'intake': {'kcal': eaten},
        'targets': [
          for (final t in targets)
            {
              'name': t.name,
              'metric': t.metric,
              'comparator': t.comparator,
              'value': t.value,
              'unit': t.unit,
            },
        ],
        'budget': budget,
      }),
    ),
  );

  group('EnergyBudget, against the cases the server runs too', () {
    final cases =
        (jsonDecode(File('../testdata/calorie_budget.json').readAsStringSync())
                as Map<String, Object?>)['cases']!
            as List;
    for (final c in cases.cast<Map<String, Object?>>()) {
      test(c['name']! as String, () {
        final expected = c['budget'] as Map<String, Object?>?;
        final budget = EnergyBudget.of(
          DayResponse.fromJson(
            apiJson(
              'DayResponse',
              apiJson('DayResponse', {
                'date': '2026-06-15',
                'out': c['out'],
                'intake': {'kcal': c['eaten']},
                'budget': expected,
              }),
            ),
          ),
        );
        if (expected == null) {
          expect(budget, isNull);
          return;
        }
        expect(budget, isNotNull);
        expect(budget!.burn, expected['burn']);
        expect(budget.targetDeficit, expected['targetDeficit']);
        expect(budget.budget, expected['budget']);
        expect(budget.eaten, expected['eaten']);
        expect(budget.left, expected['left']);
        expect(budget.deficit, expected['deficit']);
        expect(budget.severity, expected['severity']);
        expect(budget.basis.name.toUpperCase(), switch (expected['basis']) {
          'INTAKE_LIMIT' => 'INTAKELIMIT',
          final other => other,
        });
        expect(budget.status, switch (expected['status']) {
          'ON_TRACK' => DayBudgetStatus.onTrack,
          'BEHIND' => DayBudgetStatus.behind,
          _ => DayBudgetStatus.over,
        });
        // Green only on track; fully red once the target deficit has gone.
        expect(
          budgetColour(budget) == TokenColors.statusGood,
          budget.status == DayBudgetStatus.onTrack,
        );
        if (budget.status == DayBudgetStatus.over) {
          expect(budgetColour(budget), TokenColors.statusError);
        }
      });
    }
  });

  group('Holding steady (NFR-UX-12)', () {
    const zero = [
      TargetView(
        byDefault: false,
        name: 'Daily deficit',
        metric: 'energy.balance',
        comparator: 'about',
        value: 0,
        unit: 'kcal',
      ),
    ];
    GoalProgress weightGoal({
      String comparator = 'EQUAL',
      String cadence = 'ONGOING',
      num target = 80,
      num? targetHigh,
      num? start,
    }) => GoalProgress.fromJson(
      apiJson(
        'GoalProgress',
        apiJson('GoalProgress', {
          'id': 'g1',
          'kind': 'MEASURED',
          'metric': 'weight.trend',
          'comparator': comparator,
          'cadence': cadence,
          'target': target,
          'targetHigh': ?targetHigh,
          'start': ?start,
        }),
      ),
    );

    final zeroBudget = sent(targetDeficit: 0, eaten: 1500);
    final deficitBudget = sent(eaten: 1500);

    test('holds for a target deficit of zero, not for any other', () {
      expect(isHoldingSteady(day(targets: zero, budget: zeroBudget)), isTrue);
      expect(isHoldingSteady(day(budget: deficitBudget)), isFalse);
      expect(isHoldingSteady(day(targets: const [])), isFalse);
    });

    test('holds for a weight to hold, unless a target deficit says not', () {
      final hold = [weightGoal()];
      expect(isHoldingSteady(day(targets: const []), goals: hold), isTrue);
      expect(isHoldingSteady(day(budget: deficitBudget), goals: hold), isFalse);
      expect(
        holdsWeight([weightGoal(comparator: 'BETWEEN', targetHigh: 82)]),
        isTrue,
      );
      // A weight to reach by a date is a loss, unless it started inside it.
      expect(holdsWeight([weightGoal(cadence: 'BY_DATE', start: 90)]), isFalse);
      expect(
        holdsWeight([weightGoal(cadence: 'BY_DATE', start: 80.4)]),
        isTrue,
      );
      expect(holdsWeight([weightGoal(comparator: 'AT_MOST')]), isFalse);
    });

    test('the ring is red only for a surplus nobody aimed for', () {
      final cut = day(budget: deficitBudget);
      expect(isUnplannedSurplus(cut, 400, holding: false), isTrue);
      expect(isUnplannedSurplus(cut, -400, holding: false), isFalse);
      expect(isUnplannedSurplus(cut, 400, holding: true), isFalse);
      expect(
        isUnplannedSurplus(day(targets: const []), 400, holding: false),
        isTrue,
      );
      final gain = day(budget: sent(targetDeficit: -300, eaten: 3000));
      expect(isUnplannedSurplus(gain, 400, holding: false), isFalse);
    });

    test('says how far over or under level, never a deficit', () {
      final l10n = lookupAppLocalizations(const Locale('en'));
      expect(levelInWords(l10n, -320), '320 kcal under level');
      expect(levelInWords(l10n, 150), '150 kcal over level');
      expect(levelInWords(l10n, 0.3), 'level');
    });

    Future<void> pump(WidgetTester tester, DayResponse day, bool partial) =>
        tester.pumpWidget(
          MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: Scaffold(
              body: BudgetCard(day: day, partial: partial, holding: true),
            ),
          ),
        );

    testWidgets('reads as holding steady with the same sums', (tester) async {
      await pump(tester, day(targets: zero, budget: zeroBudget), true);

      expect(find.text('1,300'), findsOneWidget);
      expect(find.text('On track'), findsOneWidget);
      expect(
        find.text(
          'Holding steady · on course to finish 1,300 kcal under level',
        ),
        findsOneWidget,
      );
    });

    testWidgets('a little over, and a past day against level', (tester) async {
      await pump(
        tester,
        day(
          targets: zero,
          eaten: 2900,
          budget: sent(
            targetDeficit: 0,
            eaten: 2900,
            severity: 0.36,
            status: 'BEHIND',
          ),
        ),
        false,
      );

      expect(find.text('kcal over budget'), findsOneWidget);
      expect(find.text('A little over'), findsOneWidget);
      expect(
        find.text('Holding steady · the day finished 100 kcal over level'),
        findsOneWidget,
      );
    });

    testWidgets('keeps a calorie limit, in words of level', (tester) async {
      await pump(
        tester,
        day(
          eaten: 2800,
          targets: const [
            TargetView(
              byDefault: false,
              name: 'Calories',
              metric: 'intake.kcal',
              comparator: 'atMost',
              value: 2600,
              unit: 'kcal',
            ),
          ],
          budget: sent(
            basis: 'INTAKE_LIMIT',
            targetDeficit: 200,
            budget: 2600,
            eaten: 2800,
            severity: 1,
            status: 'OVER',
          ),
        ),
        true,
      );

      expect(
        find.text('Your daily limit is 2,600 kcal · on course to finish level'),
        findsOneWidget,
      );
      await tester.tap(find.byKey(const ValueKey('budgetCard')));
      await tester.pumpAndSettle();
      expect(find.text('Your limit under your burn'), findsOneWidget);
      expect(find.text('Deficit your limit leaves'), findsNothing);
    });
  });

  testWidgets('says how far over, in words as well as colour', (tester) async {
    await tester.pumpWidget(
      MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Scaffold(
          body: BudgetCard(
            day: day(
              eaten: 2500,
              budget: sent(eaten: 2500, severity: 0.4, status: 'BEHIND'),
            ),
            partial: true,
          ),
        ),
      ),
    );

    expect(find.text('200'), findsOneWidget);
    expect(find.text('kcal over budget'), findsOneWidget);
    expect(find.text('Behind target'), findsOneWidget);
  });

  testWidgets('asks for a target when there is none', (tester) async {
    await tester.pumpWidget(
      MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Scaffold(
          body: BudgetCard(day: day(targets: const []), partial: true),
        ),
      ),
    );

    expect(find.text('Set a target'), findsOneWidget);
  });
}
