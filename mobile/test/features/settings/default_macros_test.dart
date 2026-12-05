import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/settings/default_macros_sheet.dart';
import 'package:relentless/features/settings/macro_split.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/theme/app_theme.dart';
import 'package:relentless/theme/tokens.g.dart';

import '../../helpers/goldens.dart';

// Made-up figures throughout.
const _settings = [
  SettingValue(
    also: [],
    category: SettingValueCategory.details,
    choices: [],
    clients: [],
    description: '',
    level: SettingValueLevel.everyday,
    nullable: false,
    overridden: false,
    title: '',
    type: SettingValueType.integer,
    key: 'macros.defaultProteinShare',
    value: 0.25,
    min: 0.1,
    max: 0.5,
  ),
  SettingValue(
    also: [],
    category: SettingValueCategory.details,
    choices: [],
    clients: [],
    description: '',
    level: SettingValueLevel.everyday,
    nullable: false,
    overridden: false,
    title: '',
    type: SettingValueType.integer,
    key: 'macros.defaultFatShare',
    value: 0.3,
    min: 0.15,
    max: 0.5,
  ),
  SettingValue(
    also: [],
    category: SettingValueCategory.details,
    choices: [],
    clients: [],
    description: '',
    level: SettingValueLevel.everyday,
    nullable: false,
    overridden: false,
    title: '',
    type: SettingValueType.integer,
    key: 'macros.fibrePerThousandKcal',
    value: 14,
    min: 5,
    max: 30,
  ),
];

DayResponse _day({List<TargetView> targets = const []}) => DayResponse(
  activeSource: '',
  date: '',
  estimatedBmr: BmrView(
    coverage: 0,
    leaningOnPrior: false,
    lowConfidence: false,
  ),
  paramsHash: '',
  partial: false,
  status: DayResponseStatus.open,
  waist: MeasureView(),
  weight: MeasureView(),
  budget: const DayResponseBudget(
    basis: CalorieBudgetBasis.deficit,
    budget: 2000,
    burn: 2500,
    deficit: 500,
    eaten: 800,
    left: 1200,
    severity: 0,
    status: CalorieBudgetStatus.onTrack,
    targetDeficit: 500,
  ),
  targets: targets,
);

Future<void> _pump(WidgetTester tester, DayResponse? day) async {
  tester.view.physicalSize = const Size(1080, 2400);
  tester.view.devicePixelRatio = 2.6;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(
    ProviderScope(
      overrides: [macroDayProvider.overrideWithValue(day)],
      child: MaterialApp(
        theme: AppTheme.dark(),
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: const Scaffold(
          backgroundColor: TokenColors.bgBase,
          body: SafeArea(child: DefaultMacrosSheet(settings: _settings)),
        ),
      ),
    ),
  );
  await tester.pumpAndSettle();
}

void main() {
  group('MacroSplit', () {
    test('shares the budget like the server, carbs taking the rest', () {
      final split = MacroSplit.of(
        budget: 2000,
        own: const {},
        proteinPct: 25,
        fatPct: 30,
        fibrePerThousand: 14,
      );
      expect(split.proteinG, closeTo(125, 0.01));
      expect(split.fatG, closeTo(66.67, 0.01));
      expect(split.carbsG, closeTo(225, 0.01));
      expect(split.fibreG, closeTo(28, 0.01));
      expect(split.carbsShare, closeTo(0.45, 0.001));
      expect(split.own, isEmpty);
    });

    test('a goal of your own takes its place, and carbs fit round it', () {
      final split = MacroSplit.of(
        budget: 2000,
        own: const {'intake.protein': 160},
        proteinPct: 25,
        fatPct: 30,
        fibrePerThousand: 14,
      );
      expect(split.proteinG, 160);
      expect(split.proteinShare, closeTo(0.32, 0.001));
      expect(split.carbsG, closeTo((2000 - 640 - 600) / 4, 0.01));
      expect(split.isOwn('intake.protein'), isTrue);
    });

    test('with no budget there are shares but no grams', () {
      final split = MacroSplit.of(
        budget: null,
        own: const {},
        proteinPct: 30,
        fatPct: 30,
        fibrePerThousand: 14,
      );
      expect(split.proteinG, isNull);
      expect(split.carbsShare, closeTo(0.4, 0.001));
    });

    test('carbs never go below nothing', () {
      final split = MacroSplit.of(
        budget: 1000,
        own: const {'intake.protein': 200},
        proteinPct: 25,
        fatPct: 30,
        fibrePerThousand: 14,
      );
      expect(split.carbsG, 0);
    });
  });

  group('Daily macro targets sheet', () {
    testWidgets('shows the split, each share and the grams at the budget', (
      tester,
    ) async {
      await _pump(tester, _day());
      expect(find.byKey(const ValueKey('defaultMacros-split')), findsOneWidget);
      expect(find.text('Protein 25%'), findsOneWidget);
      expect(find.text('Carbs 45%'), findsOneWidget);
      expect(find.text('125 g', findRichText: true), findsOneWidget);
      expect(find.text('225 g', findRichText: true), findsOneWidget);
      expect(
        find.text("Grams at today's budget of 2,000 kcal. They move with it."),
        findsOneWidget,
      );
    });

    testWidgets('+ and − move a share, and carbs follow', (tester) async {
      await _pump(tester, _day());
      await tester.tap(
        find.byKey(const ValueKey('defaultMacros-protein-more')),
      );
      await tester.pump();
      expect(find.text('Protein 26%'), findsOneWidget);
      expect(find.text('Carbs 44%'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('defaultMacros-fat-less')));
      await tester.tap(find.byKey(const ValueKey('defaultMacros-fat-less')));
      await tester.pump();
      expect(find.text('Fat 28%'), findsOneWidget);
      expect(find.text('Carbs 46%'), findsOneWidget);
    });

    testWidgets('a share stops at its setting\'s limit', (tester) async {
      await _pump(tester, _day());
      for (var i = 0; i < 30; i++) {
        await tester.tap(
          find.byKey(const ValueKey('defaultMacros-protein-more')),
        );
      }
      await tester.pump();
      expect(find.text('Protein 50%'), findsOneWidget);
    });

    testWidgets('a macro with its own goal shows the goal, not a share', (
      tester,
    ) async {
      await _pump(
        tester,
        _day(
          targets: const [
            TargetView(
              byDefault: false,
              comparator: '',
              name: '',
              metric: 'intake.protein',
              value: 160,
              unit: 'g',
            ),
            TargetView(
              comparator: '',
              name: '',
              metric: 'intake.fat',
              value: 67,
              unit: 'g',
              byDefault: true,
            ),
          ],
        ),
      );
      expect(find.text('Your goal'), findsOneWidget);
      expect(find.text('From your goal of 160 g'), findsOneWidget);
      expect(find.byKey(const ValueKey('defaultMacros-protein')), findsNothing);
      // A default isn't a goal: fat keeps its share.
      expect(find.byKey(const ValueKey('defaultMacros-fat')), findsOneWidget);
    });

    testWidgets('with no budget it says grams come later', (tester) async {
      await _pump(tester, null);
      expect(
        find.text('Grams show once Today has a calorie budget.'),
        findsOneWidget,
      );
      expect(find.text('Protein 25%'), findsOneWidget);
    });
  });

  testWidgets('golden: no goals, and a protein goal', (tester) async {
    await _pump(tester, _day());
    await expectLater(
      find.byType(DefaultMacrosSheet),
      matchesGoldenFile('../../goldens/images/default_macros.png'),
    );
    await _pump(
      tester,
      _day(
        targets: const [
          TargetView(
            byDefault: false,
            comparator: '',
            name: '',
            metric: 'intake.protein',
            value: 160,
            unit: 'g',
          ),
        ],
      ),
    );
    await expectLater(
      find.byType(DefaultMacrosSheet),
      matchesGoldenFile('../../goldens/images/default_macros_goal.png'),
    );
  }, skip: skipGoldens);
}
