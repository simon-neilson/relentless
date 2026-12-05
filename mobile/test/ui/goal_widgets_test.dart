import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/theme/app_theme.dart';
import 'package:relentless/theme/tokens.g.dart';
import 'package:relentless/ui/goal_bar.dart';
import 'package:relentless/ui/goal_ring.dart';
import 'package:relentless/ui/moments.dart';
import 'package:relentless/ui/motion.dart';
import 'package:relentless/ui/normal_band.dart';
import 'package:relentless/ui/screen_background.dart';
import 'package:relentless/ui/streak_chip.dart';

import '../helpers/goldens.dart';

Widget _app(Widget child, {bool reduced = false}) => MaterialApp(
  debugShowCheckedModeBanner: false,
  theme: AppTheme.dark(),
  localizationsDelegates: AppLocalizations.localizationsDelegates,
  supportedLocales: AppLocalizations.supportedLocales,
  home: MediaQuery(
    data: MediaQueryData(disableAnimations: reduced),
    child: Scaffold(
      body: ScreenBackground(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
          child: child,
        ),
      ),
    ),
  ),
);

double _fillWidth(WidgetTester tester) =>
    tester.getSize(find.byKey(const ValueKey('goalBarFill'))).width;

void main() {
  setUp(() => Haptics.successGap = Duration.zero);
  group('GoalBar', () {
    testWidgets('fills from its last value to the new one', (tester) async {
      Widget bar(double p) => SizedBox(
        width: 200,
        child: GoalBar(progress: p, colour: TokenColors.statusGood),
      );
      await tester.pumpWidget(_app(bar(0.25)));
      expect(_fillWidth(tester), closeTo(50, 0.5));
      await tester.pumpWidget(_app(bar(0.75)));
      await tester.pump(const Duration(milliseconds: 60));
      expect(_fillWidth(tester), inExclusiveRange(50, 150));
      await tester.pumpAndSettle();
      expect(_fillWidth(tester), closeTo(150, 0.5));
    });

    testWidgets('shows the pace tick for a by-date goal', (tester) async {
      await tester.pumpWidget(
        _app(
          const GoalBar(
            progress: 0.6,
            colour: TokenColors.statusGood,
            pace: 0.5,
          ),
        ),
      );
      expect(find.byKey(const ValueKey('goalPaceTick')), findsOneWidget);
    });
  });

  group('GoalRing', () {
    testWidgets('ticks when a goal closes while it shows', (tester) async {
      var closed = 0;
      Widget ring(double p) => GoalRing(
        segments: [
          GoalRingSegment(progress: p, colour: TokenColors.statusGood),
        ],
        onClosed: () => closed++,
      );
      await tester.pumpWidget(_app(ring(0.9)));
      await tester.pumpWidget(_app(ring(1.02)));
      await tester.pumpAndSettle();
      expect(closed, 1);
      await tester.pumpWidget(_app(ring(1.1)));
      await tester.pumpAndSettle();
      expect(closed, 1);
    });

    testWidgets('screen readers hear its label, not the drawing', (
      tester,
    ) async {
      final handle = tester.ensureSemantics();
      await tester.pumpWidget(
        _app(
          const GoalRing(
            semanticsLabel: '4 of 5 goals on track',
            segments: [
              GoalRingSegment(progress: 1, colour: TokenColors.statusGood),
            ],
          ),
        ),
      );
      expect(find.bySemanticsLabel('4 of 5 goals on track'), findsOneWidget);
      handle.dispose();
    });
  });

  group('StreakChip', () {
    testWidgets('shows from 3 in a row', (tester) async {
      await tester.pumpWidget(
        _app(const StreakChip(count: 2, unit: StreakUnit.days)),
      );
      expect(find.byKey(const ValueKey('streakChip')), findsNothing);
      await tester.pumpWidget(
        _app(const StreakChip(count: 6, unit: StreakUnit.weeks)),
      );
      expect(find.text('6 weeks'), findsOneWidget);
    });
  });

  group('NormalBand', () {
    Widget band({bool wrongSide = false}) => SizedBox(
      width: 200,
      child: NormalBand(
        low: 52,
        high: 60,
        value: 56,
        from: 44,
        to: 68,
        wrongSide: wrongSide,
        semanticsLabel: '56 bpm, inside your normal of 52 to 60',
      ),
    );

    Color dot(WidgetTester tester) =>
        ((tester
                    .widget<Container>(
                      find.descendant(
                        of: find.byKey(const ValueKey('normalBandDot')),
                        matching: find.byType(Container),
                      ),
                    )
                    .decoration)!
                as BoxDecoration)
            .color!;

    testWidgets('shades your middle half and marks the day', (tester) async {
      final handle = tester.ensureSemantics();
      await tester.pumpWidget(_app(band()));
      final range = tester.getRect(
        find.byKey(const ValueKey('normalBandRange')),
      );
      final left = tester.getTopLeft(find.byType(NormalBand)).dx;
      expect(range.left - left, closeTo(200 * 8 / 24, 0.5));
      expect(range.width, closeTo(200 * 8 / 24, 0.5));
      expect(dot(tester), TokenColors.textPrimary);
      expect(
        find.bySemanticsLabel('56 bpm, inside your normal of 52 to 60'),
        findsOneWidget,
      );
      handle.dispose();
    });

    testWidgets('the dot turns amber only on a goal\'s wrong side', (
      tester,
    ) async {
      await tester.pumpWidget(_app(band(wrongSide: true)));
      expect(dot(tester), TokenColors.statusBehind);
    });
  });

  group('ReachedMoment', () {
    testWidgets('with reduced motion it shows its end state at once', (
      tester,
    ) async {
      await tester.pumpWidget(
        _app(
          const ReachedMoment(
            label: 'Goal reached',
            figure: '82.0',
            unit: 'kg',
          ),
          reduced: true,
        ),
      );
      await tester.pump();
      expect(find.text('GOAL REACHED'), findsOneWidget);
      final words = tester.widget<Opacity>(
        find
            .ancestor(
              of: find.text('GOAL REACHED'),
              matching: find.byType(Opacity),
            )
            .first,
      );
      expect(words.opacity, 1);
    });
  });

  testWidgets('moments, settled', skip: skipGoldens, (tester) async {
    tester.view
      ..physicalSize = const Size(393 * 2, 1240 * 2)
      ..devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      _app(
        Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                GoalRing(
                  center: Text('4/5', style: TokenText.displayM),
                  segments: const [
                    GoalRingSegment(
                      progress: 1.2,
                      colour: TokenColors.statusGood,
                    ),
                    GoalRingSegment(
                      progress: 0.95,
                      colour: TokenColors.statusBehind,
                    ),
                    GoalRingSegment(
                      progress: 0.62,
                      colour: TokenColors.statusGood,
                    ),
                    GoalRingSegment(
                      progress: 0.75,
                      colour: TokenColors.statusGood,
                    ),
                    GoalRingSegment(
                      progress: 1,
                      colour: TokenColors.statusGood,
                    ),
                  ],
                ),
                const SizedBox(width: TokenSpace.s16),
                const Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      GoalBar(progress: 0.8, colour: TokenColors.statusGood),
                      SizedBox(height: TokenSpace.s12),
                      GoalBar(
                        progress: 0.62,
                        colour: TokenColors.statusGood,
                        pace: 0.58,
                      ),
                      SizedBox(height: TokenSpace.s12),
                      StreakChip(count: 12, unit: StreakUnit.days),
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: TokenSpace.s20),
            ReachedMoment(
              label: 'Goal reached',
              figure: '82.0',
              unit: 'kg',
              subtitle: const TextSpan(
                text: 'Weight 82 kg by 1 March, ',
                children: [
                  TextSpan(
                    text: '6 weeks early',
                    style: TextStyle(fontWeight: FontWeight.w700),
                  ),
                ],
              ),
              facts: const [
                (value: '6.4 kg', label: 'down since 1 Oct'),
                (value: '16 wk', label: 'on it'),
                (value: '81%', label: 'weeks on pace'),
              ],
              actions: [
                OutlinedButton(onPressed: () {}, child: const Text('Keep')),
                FilledButton(onPressed: () {}, child: const Text('Raise it')),
              ],
            ),
            const SizedBox(height: TokenSpace.s20),
            const ReachedMoment(
              size: MomentSize.milestone,
              label: 'Milestone 2 of 6',
              figure: '101.7',
              unit: 'kg',
              subtitle: TextSpan(text: '4 days early'),
            ),
          ],
        ),
      ),
    );
    // Timers start the later steps, so time passes before it settles.
    for (var i = 0; i < 30; i++) {
      await tester.pump(const Duration(milliseconds: 100));
    }
    await tester.pumpAndSettle();
    await expectLater(
      find.byType(MaterialApp),
      matchesGoldenFile('../goldens/images/goal_moments.png'),
    );
  });
}
