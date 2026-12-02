import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/today/budget_card.dart';
import 'package:relentless/features/today/energy_budget.dart';
import 'package:relentless/features/today/holding_steady.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/theme/tokens.g.dart';

/// Today's calories-left budget (FR-TRD-07), with made-up figures.
void main() {
  DayResponse day({
    num? out = 2800,
    num? eaten = 1500,
    List<TargetView> targets = const [
      TargetView(
        name: 'Daily deficit',
        metric: 'energy.balance',
        comparator: 'atMost',
        value: -500,
        unit: 'kcal',
      ),
    ],
  }) => DayResponse.fromJson({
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
  });

  group('EnergyBudget', () {
    test('is the burn less the target deficit, less what was eaten', () {
      final budget = EnergyBudget.of(day())!;
      expect(budget.budget, 2300);
      expect(budget.left, 800);
      expect(budget.deficit, 1300);
      expect(budget.status, DayBudgetStatus.onTrack);
      expect(budget.severity, 0);
    });

    test('runs from behind to over as the target deficit is eaten into', () {
      // 200 over a 2,300 budget: 300 of the 500 deficit left.
      final behind = EnergyBudget.of(day(eaten: 2500))!;
      expect(behind.status, DayBudgetStatus.behind);
      expect(behind.severity, closeTo(0.4, 1e-9));
      // 600 over: the deficit has gone, and then some.
      final over = EnergyBudget.of(day(eaten: 2900))!;
      expect(over.status, DayBudgetStatus.over);
      expect(over.severity, 1);
      expect(budgetColour(over), TokenColors.statusError);
      expect(budgetColour(EnergyBudget.of(day())!), TokenColors.statusGood);
      expect(
        budgetColour(EnergyBudget.of(day(eaten: 2300.01))!),
        isNot(TokenColors.statusGood),
      );
    });

    test('uses a daily calorie limit when there is no target deficit', () {
      final budget = EnergyBudget.of(
        day(
          targets: const [
            TargetView(
              name: 'Daily calories',
              unit: 'kcal',
              metric: 'intake.kcal',
              comparator: 'atMost',
              value: 2000,
            ),
          ],
        ),
      )!;
      expect(budget.basis, BudgetBasis.intakeLimit);
      expect(budget.budget, 2000);
      expect(budget.targetDeficit, 800);
    });

    test('has nothing to go on without a target or an Estimated BMR', () {
      expect(EnergyBudget.of(day(targets: const [])), isNull);
      expect(EnergyBudget.of(day(out: null)), isNull);
      // A floor on the balance (a deficit of at most so much) isn't a target.
      expect(
        EnergyBudget.targetDeficitOf(const [
          TargetView(
            metric: 'energy.balance',
            comparator: 'atLeast',
            value: -750,
          ),
        ]),
        isNull,
      );
    });
  });

  group('Holding steady (NFR-UX-12)', () {
    const zero = [
      TargetView(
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
    }) => GoalProgress.fromJson({
      'id': 'g1',
      'kind': 'MEASURED',
      'metric': 'weight.trend',
      'comparator': comparator,
      'cadence': cadence,
      'target': target,
      'targetHigh': ?targetHigh,
      'start': ?start,
    });

    test('holds for a target deficit of zero, not for any other', () {
      expect(isHoldingSteady(day(targets: zero)), isTrue);
      expect(isHoldingSteady(day()), isFalse);
      expect(isHoldingSteady(day(targets: const [])), isFalse);
    });

    test('holds for a weight to hold, unless a target deficit says not', () {
      final hold = [weightGoal()];
      expect(isHoldingSteady(day(targets: const []), goals: hold), isTrue);
      expect(isHoldingSteady(day(), goals: hold), isFalse);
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
      await pump(tester, day(targets: zero), true);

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
      await pump(tester, day(targets: zero, eaten: 2900), false);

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
              name: 'Calories',
              metric: 'intake.kcal',
              comparator: 'atMost',
              value: 2600,
              unit: 'kcal',
            ),
          ],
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
        home: Scaffold(body: BudgetCard(day: day(eaten: 2500), partial: true)),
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
