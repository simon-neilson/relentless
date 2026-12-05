import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../helpers/api_spec.dart';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/today/goal_hero.dart';
import 'package:relentless/features/today/goals_card.dart';
import 'package:relentless/features/today/goals_line.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/theme/app_theme.dart';
import 'package:relentless/theme/tokens.g.dart';
import 'package:relentless/ui/screen_background.dart';

import '../../helpers/goldens.dart';

// Made-up goals and figures.
GoalProgress _goal(
  String id,
  String name, {
  String kind = 'MEASURED',
  String cadence = 'DAILY',
  String status = 'ON_TRACK',
  num? value,
  num? target,
  String unit = 'steps',
  double progress = 0.5,
  int streak = 0,
  Map<String, Object?> more = const {},
}) => GoalProgress.fromJson(
  apiJson('GoalProgress', {
    'id': id,
    'name': name,
    'kind': kind,
    'metric': kind == 'HABIT' ? null : 'activity.steps',
    'comparator': 'AT_LEAST',
    'target': target,
    'unit': unit,
    'cadence': cadence,
    'value': value,
    'status': status,
    'severity': 0.2,
    'progress': progress,
    'periodFrom': '2026-06-15',
    'periodTo': '2026-06-15',
    'streak': streak,
    'history': <Object?>[],
    'summary': name,
    // As the server sends it: whether the row shows "3 / 5".
    'showsCount': true,
    ...more,
  }),
);

final _goals = [
  _goal(
    'g1',
    'Walk more',
    value: 6420,
    target: 8000,
    progress: 0.8,
    status: 'TO_GO',
    streak: 12,
  ),
  _goal(
    'g2',
    'Sleep 7 hours',
    status: 'BEHIND',
    value: 6.7,
    target: 7,
    unit: 'h',
    progress: 0.95,
  ),
  _goal(
    'g3',
    'Weight to 82 kg',
    cadence: 'BY_DATE',
    value: 86.1,
    target: 82,
    unit: 'kg',
    progress: 0.62,
    more: {
      'start': 92.9,
      'expected': 87,
      'due': '2027-03-01',
      // As the server works it out: (87 - 92.9) / (82 - 92.9).
      'paceShare': 5.9 / 10.9,
    },
  ),
  _goal(
    'g4',
    'Stretch',
    kind: 'HABIT',
    value: 1,
    target: 1,
    unit: 'times',
    progress: 1,
    status: 'DONE',
    streak: 6,
    more: {'ticked': true},
  ),
];

final _line = TodayLine.fromJson(
  apiJson('TodayLine', {
    'kind': 'ATTENTION',
    'total': 4,
    'onTrack': 2,
    'items': [
      {
        'goalId': 'g2',
        'name': 'Sleep',
        'status': 'BEHIND',
        'fix': 'UNDER_A_DAY_THIS_WEEK',
        'amount': 0.3,
        'unit': 'h',
      },
      {
        'goalId': 'g1',
        'name': 'Steps',
        'status': 'TO_GO',
        'fix': 'SHORT_TODAY',
        'amount': 1580,
        'unit': 'steps',
      },
    ],
  }),
);

Widget _app(Widget child) => ProviderScope(
  child: MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: AppTheme.dark(),
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    home: Scaffold(
      body: ScreenBackground(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
          child: child,
        ),
      ),
    ),
  ),
);

void main() {
  group('Today line, styled', () {
    testWidgets('names the goal to watch and puts figures in bold', (
      tester,
    ) async {
      await tester.pumpWidget(_app(const SizedBox()));
      final l10n = AppLocalizations.of(
        tester.element(find.byType(SizedBox).first),
      );
      final span = goalsLineSpan(l10n, _line, goals: _goals)! as TextSpan;
      // The same words as the plain line, with an icon before the watched
      // goal.
      expect(
        span.toPlainText().replaceAll('￼', ''),
        goalsLineText(l10n, _line),
      );
      final parts = span.children!;
      expect(parts.whereType<WidgetSpan>(), hasLength(1));
      final bold = [
        for (final p in parts.whereType<TextSpan>())
          if (p.style?.fontWeight == FontWeight.w700) p.text,
      ];
      expect(bold, ['Sleep', '0.3 h', '1,580 steps']);
      final sleep = parts.whereType<TextSpan>().firstWhere(
        (p) => p.text == 'Sleep',
      );
      expect(sleep.style?.color, isNot(TokenColors.textPrimary));
    });

    testWidgets('says nothing without a line', (tester) async {
      await tester.pumpWidget(_app(const SizedBox()));
      final l10n = AppLocalizations.of(
        tester.element(find.byType(SizedBox).first),
      );
      expect(goalsLineSpan(l10n, null), isNull);
    });
  });

  testWidgets('the hero counts goals on track, and screen readers hear it', (
    tester,
  ) async {
    final handle = tester.ensureSemantics();
    await tester.pumpWidget(_app(GoalHero(goals: _goals, line: _line)));
    await tester.pumpAndSettle();
    expect(find.text('2 of 4'), findsOneWidget);
    expect(find.text('goals on track today'), findsOneWidget);
    expect(find.bySemanticsLabel('2 of 4 goals on track'), findsOneWidget);
    expect(find.byKey(const ValueKey('goalsLine')), findsOneWidget);
    handle.dispose();
  });

  testWidgets('a daily goal shows its figure over its target', (tester) async {
    await tester.pumpWidget(
      _app(GoalsCard(goals: _goals, date: '2026-06-15', line: _line)),
    );
    await tester.pumpAndSettle();
    expect(find.text('6,420'), findsOneWidget);
    expect(find.text('/ 8,000'), findsOneWidget);
    expect(find.text('8,000 steps a day'), findsOneWidget);
    // A by-date goal says where it is in words.
    expect(find.text('86.1 kg now · 62% of the way'), findsOneWidget);
    expect(find.text('12 days'), findsOneWidget);
  });

  testWidgets('today, goals', skip: skipGoldens, (tester) async {
    tester.view
      ..physicalSize = const Size(393 * 2, 740 * 2)
      ..devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      _app(GoalsCard(goals: _goals, date: '2026-06-15', line: _line)),
    );
    await tester.pumpAndSettle();
    await expectLater(
      find.byType(MaterialApp),
      matchesGoldenFile('../../goldens/images/today_goals.png'),
    );
  });
}
