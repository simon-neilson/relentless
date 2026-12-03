import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/theme/app_theme.dart';
import 'package:relentless/theme/tokens.g.dart';
import 'package:relentless/ui/glass_card.dart';
import 'package:relentless/ui/goal_chart.dart';
import 'package:relentless/ui/screen_background.dart';

import '../helpers/goldens.dart';

// Made-up figures: a weight-like trend easing down over 8 weeks.
final _start = DateTime(2026, 10, 1);
List<ChartPoint> _points({int days = 56, bool newLow = true}) => [
  for (var i = 0; i < days; i++)
    ChartPoint(
      date: _start.add(Duration(days: i)),
      value: i % 3 == 1 ? null : 92 - i * 0.11 + (i % 5 - 2) * 0.35,
      trend: 92 - i * 0.11,
      newLow: newLow && i == days - 2,
    ),
];

Widget _app(Widget child) => MaterialApp(
  debugShowCheckedModeBanner: false,
  theme: AppTheme.dark(),
  home: Scaffold(
    body: ScreenBackground(
      child: Padding(
        padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
        child: child,
      ),
    ),
  ),
);

GoalChart _chart({
  bool reveal = false,
  ValueChanged<ChartPoint?>? onScrub,
  List<ChartPoint>? points,
  bool extras = false,
}) => GoalChart(
  points: points ?? _points(),
  format: (v) => v.toStringAsFixed(1),
  formatDate: (d) => '${d.day}/${d.month}',
  labels: const GoalChartLabels(
    newLow: 'New low',
    newHigh: 'New high',
    comparison: 'last year',
  ),
  semanticsLabel: 'Weight chart',
  reveal: reveal,
  onScrub: onScrub,
  target: extras ? 82 : null,
  normal: extras ? (low: 85.5, high: 88) : null,
  comparison: extras
      ? [
          for (var i = 0; i < 56; i++)
            ChartPoint(
              date: _start.add(Duration(days: i)),
              trend: 93.5 - i * 0.05,
            ),
        ]
      : const [],
  corridor: extras
      ? [
          (date: _start, low: 91.2, high: 92.8),
          (date: _start.add(const Duration(days: 55)), low: 85, high: 87.4),
        ]
      : const [],
  markers: extras
      ? [
          (
            date: _start.add(const Duration(days: 20)),
            value: 89.8,
            label: 'Milestone 1',
          ),
        ]
      : const [],
);

void main() {
  testWidgets('draws in from its start, then holds', (tester) async {
    await tester.pumpWidget(
      _app(SizedBox(width: 340, child: _chart(reveal: true))),
    );
    GoalChartPainter painter() =>
        tester
                .widget<CustomPaint>(
                  find.descendant(
                    of: find.byType(GoalChart),
                    matching: find.byType(CustomPaint),
                  ),
                )
                .painter!
            as GoalChartPainter;
    expect(painter().drawn, lessThan(0.1));
    await tester.pump(const Duration(milliseconds: 300));
    expect(painter().drawn, inExclusiveRange(0.1, 1));
    await tester.pumpAndSettle();
    expect(painter().drawn, 1);
  });

  testWidgets('with reduced motion it shows whole at once', (tester) async {
    await tester.pumpWidget(
      MediaQuery(
        data: const MediaQueryData(disableAnimations: true),
        child: _app(SizedBox(width: 340, child: _chart(reveal: true))),
      ),
    );
    final painter =
        tester
                .widget<CustomPaint>(
                  find.descendant(
                    of: find.byType(GoalChart),
                    matching: find.byType(CustomPaint),
                  ),
                )
                .painter!
            as GoalChartPainter;
    expect(painter.drawn, 1);
  });

  testWidgets('scrubbing reads out each day with a tick, until it lifts', (
    tester,
  ) async {
    final ticks = <MethodCall>[];
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
      SystemChannels.platform,
      (call) async {
        if (call.method == 'HapticFeedback.vibrate') ticks.add(call);
        return null;
      },
    );
    final seen = <ChartPoint?>[];
    await tester.pumpWidget(
      _app(SizedBox(width: 340, child: _chart(onScrub: seen.add))),
    );
    final chart = tester.getRect(find.byKey(const ValueKey('goalChart')));
    final gesture = await tester.startGesture(
      chart.centerLeft + const Offset(60, 0),
    );
    await tester.pump();
    await gesture.moveBy(const Offset(30, 0));
    await tester.pump();
    await gesture.moveBy(const Offset(30, 0));
    await tester.pump();
    await gesture.up();
    await tester.pump();
    expect(seen.last, isNull);
    final days = seen.nonNulls.toList();
    expect(days.length, greaterThanOrEqualTo(2));
    // Every day it snaps to has a figure to read.
    expect(days.every((p) => p.shown != null), isTrue);
    expect(ticks.length, days.length);
  });

  test('the cursor snaps to the nearest day with data', () {
    final points = [
      ChartPoint(date: _start, value: 1),
      ChartPoint(date: _start.add(const Duration(days: 1))),
      ChartPoint(date: _start.add(const Duration(days: 2)), value: 3),
    ];
    // 240 px wide: the plot runs from 36 to 236, so day 1 is at 136.
    expect(GoalChartPainter.nearestDay(points, 130, 240), 0);
    expect(GoalChartPainter.nearestDay(points, 140, 240), 2);
    expect(GoalChartPainter.nearestDay(const [], 10, 240), isNull);
  });

  testWidgets('goal chart, everything on', skip: skipGoldens, (tester) async {
    tester.view
      ..physicalSize = const Size(393 * 2, 300 * 2)
      ..devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(_app(GlassCard(child: _chart(extras: true))));
    await tester.pumpAndSettle();
    await expectLater(
      find.byType(MaterialApp),
      matchesGoldenFile('../goldens/images/goal_chart.png'),
    );
  });
}
