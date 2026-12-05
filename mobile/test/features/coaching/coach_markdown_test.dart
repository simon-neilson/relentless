import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coaching/coach_markdown.dart';
import 'package:relentless/theme/tokens.g.dart';

void main() {
  Future<void> show(WidgetTester tester, String source) => tester.pumpWidget(
    MaterialApp(
      home: Scaffold(
        body: SingleChildScrollView(
          child: CoachMarkdown(
            source,
            chartBuilder: (chart) => Text('chart ${chart.kind}'),
          ),
        ),
      ),
    ),
  );

  test('stat and context markers are dropped with the space before them', () {
    expect(
      CoachMarkdown.withoutReferences(
        "You're on 15.7 g {{stat:s3}}, short of 200 g {{ctx:goals_phases}}. "
        'Both {{stat:s1, s2}} count.',
      ),
      "You're on 15.7 g, short of 200 g. Both count.",
    );
  });

  test('a preview line becomes a setting change, with its value typed', () {
    final parts = CoachMarkdown.parts(
      'Looking back longer would steady it.\n'
      '{{preview:bmr.windowDays=21|Days it looks back|7}}\n'
      '{{preview:bmr.holdToBand=false|Hold to the expected range|true}}',
    );

    expect(parts.first, 'Looking back longer would steady it.');
    final days = parts[1] as PreviewMarker;
    expect(
      (days.key, days.value, days.name, days.current),
      ('bmr.windowDays', 21, 'Days it looks back', 7),
    );
    final hold = parts[2] as PreviewMarker;
    expect((hold.value, hold.current), (false, true));
  });

  test('a status cell is read by its emoji, or else its words', () {
    expect(CoachStatus.of('✅ Met'), CoachStatus.good);
    expect(CoachStatus.of('🟡 One push'), CoachStatus.close);
    expect(CoachStatus.of('🔴 Way behind'), CoachStatus.behind);
    expect(CoachStatus.of('⚪ Not enough data'), CoachStatus.unknown);
    expect(CoachStatus.of('Way behind'), CoachStatus.behind);
    expect(CoachStatus.of('Not met yet'), CoachStatus.behind);
    expect(CoachStatus.of('Not enough data yet'), CoachStatus.unknown);
    expect(CoachStatus.of('Met so far'), CoachStatus.good);
    expect(CoachStatus.of('15.7 g'), isNull);
  });

  testWidgets('a goals table becomes a row per goal with a status chip', (
    tester,
  ) async {
    await show(
      tester,
      '## 🎯 Goals\n\n'
      '| Goal | Now | Status |\n'
      '|---|---|---|\n'
      '| Protein ≥200 g | 15.7 g {{stat:s1}} | 🔴 Way behind |\n'
      '| Deficit ≥500 kcal | 1,776 kcal {{stat:s2}} | ✅ Met so far |\n',
    );

    // No run-together cells: each goal and its figure stand on their own.
    expect(find.text('🎯 Goals'), findsOneWidget);
    expect(find.text('Protein ≥200 g'), findsOneWidget);
    expect(find.text('Now  15.7 g'), findsOneWidget);
    expect(find.textContaining('{{'), findsNothing);

    final chip = tester.widget<Text>(find.text('🔴 Way behind'));
    expect(chip.style?.color, TokenColors.statusBehind);
    final met = tester.widget<Text>(find.text('✅ Met so far'));
    expect(met.style?.color, TokenColors.statusGood);
  });

  testWidgets('a long status goes under its goal, which keeps its width', (
    tester,
  ) async {
    await show(
      tester,
      '| Goal | Now | Status |\n'
      '|---|---|---|\n'
      '| Calorie deficit, at least 500 kcal | 0 kcal | '
      '🟡 Day just started, and yesterday was off track |\n'
      '| Protein | 10 g | ✅ Met |\n',
    );

    final goal = find.text('Calorie deficit, at least 500 kcal');
    final status = find.text(
      '🟡 Day just started, and yesterday was off track',
    );
    // The goal reads on one line, and its status starts below it.
    expect(tester.getSize(goal).height, lessThan(40));
    expect(
      tester.getTopLeft(status).dy,
      greaterThan(tester.getBottomLeft(goal).dy),
    );
    // A short status still sits beside its goal.
    expect(
      tester.getTopLeft(find.text('✅ Met')).dx,
      greaterThan(tester.getTopRight(find.text('Protein')).dx),
    );
  });

  testWidgets('a two-column table puts each value beside its item', (
    tester,
  ) async {
    await show(tester, '| Meal | Protein |\n|---|---|\n| Dinner | 60 g |\n');

    final item = tester.getTopLeft(find.text('Dinner'));
    final value = tester.getTopLeft(find.text('60 g'));
    expect(value.dy, item.dy);
    expect(value.dx, greaterThan(item.dx));
  });

  testWidgets('a quote is a callout and a chart line draws the chart', (
    tester,
  ) async {
    await show(
      tester,
      '> 👉 **Have the kangaroo** tonight.\n\n'
      '{{chart:body-energy from=2026-11-01 to=2026-11-28}}\n',
    );

    expect(find.text('👉 Have the kangaroo tonight.'), findsOneWidget);
    expect(find.text('chart body-energy'), findsOneWidget);
  });
}
