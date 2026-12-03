import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/theme/tokens.g.dart';
import 'package:relentless/ui/motion.dart';

Widget _app(Widget child, {bool reduced = false}) => MaterialApp(
  home: MediaQuery(
    data: MediaQueryData(disableAnimations: reduced),
    child: Scaffold(body: child),
  ),
);

String _whole(num v) => v.round().toString();

void main() {
  setUp(Entrances.reset);

  group('Entrances', () {
    test('a key plays the first time only', () {
      expect(Entrances.firstTime('today-2026-12-03'), isTrue);
      expect(Entrances.firstTime('today-2026-12-03'), isFalse);
      expect(Entrances.firstTime('today-2026-12-04'), isTrue);
    });
  });

  group('AnimatedFigure', () {
    testWidgets('shows its value at once the first time', (tester) async {
      await tester.pumpWidget(
        _app(AnimatedFigure(value: 6420, format: _whole)),
      );
      expect(find.text('6420'), findsOneWidget);
    });

    testWidgets('counts from where it was to the new value', (tester) async {
      await tester.pumpWidget(_app(AnimatedFigure(value: 100, format: _whole)));
      await tester.pumpWidget(_app(AnimatedFigure(value: 200, format: _whole)));
      await tester.pump(TokenMotion.reveal ~/ 4);
      final shown = int.parse(tester.widget<Text>(find.byType(Text)).data!);
      expect(shown, inExclusiveRange(100, 200));
      await tester.pumpAndSettle();
      expect(find.text('200'), findsOneWidget);
    });

    testWidgets('reveals from a share of its value when asked', (tester) async {
      await tester.pumpWidget(
        _app(AnimatedFigure(value: 1000, format: _whole, revealFrom: 0.9)),
      );
      expect(find.text('900'), findsOneWidget);
      await tester.pumpAndSettle();
      expect(find.text('1000'), findsOneWidget);
    });

    testWidgets('with reduced motion it jumps straight to the value', (
      tester,
    ) async {
      await tester.pumpWidget(
        _app(
          AnimatedFigure(value: 1000, format: _whole, revealFrom: 0.5),
          reduced: true,
        ),
      );
      await tester.pump();
      expect(find.text('1000'), findsOneWidget);
    });

    testWidgets('screen readers hear only the final figure', (tester) async {
      final handle = tester.ensureSemantics();
      await tester.pumpWidget(
        _app(AnimatedFigure(value: 1000, format: _whole, revealFrom: 0.5)),
      );
      expect(find.bySemanticsLabel('1000'), findsOneWidget);
      await tester.pumpAndSettle();
      handle.dispose();
    });
  });

  group('RiseIn', () {
    testWidgets('starts hidden and settles in place', (tester) async {
      await tester.pumpWidget(
        _app(const RiseIn(index: 2, child: Text('card'))),
      );
      expect(tester.widget<Opacity>(find.byType(Opacity)).opacity, 0);
      await tester.pumpAndSettle();
      expect(tester.widget<Opacity>(find.byType(Opacity)).opacity, 1);
    });

    testWidgets("doesn't play when told not to", (tester) async {
      await tester.pumpWidget(
        _app(const RiseIn(play: false, child: Text('card'))),
      );
      expect(tester.widget<Opacity>(find.byType(Opacity)).opacity, 1);
    });
  });

  group('Reveal', () {
    testWidgets('runs from 0 to 1', (tester) async {
      final seen = <double>[];
      await tester.pumpWidget(
        _app(
          Reveal(
            builder: (_, t) {
              seen.add(t);
              return const SizedBox();
            },
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(seen.first, 0);
      expect(seen.last, 1);
    });

    testWidgets('with reduced motion it starts at 1', (tester) async {
      final seen = <double>[];
      await tester.pumpWidget(
        _app(
          Reveal(
            builder: (_, t) {
              seen.add(t);
              return const SizedBox();
            },
          ),
          reduced: true,
        ),
      );
      expect(seen, everyElement(1));
    });
  });

  group('trimPath', () {
    final line = Path()
      ..moveTo(0, 0)
      ..lineTo(100, 0);

    double length(Path p) =>
        p.computeMetrics().fold(0, (sum, m) => sum + m.length);

    test('gives the first share of the line', () {
      expect(length(trimPath(line, 0.25)), closeTo(25, 0.01));
    });

    test('gives nothing at 0 and the whole line at 1', () {
      expect(length(trimPath(line, 0)), 0);
      expect(identical(trimPath(line, 1), line), isTrue);
    });
  });

  test('motion by mood: wins are quicker than slips', () {
    expect(MotionMood.win.duration < MotionMood.soft.duration, isTrue);
  });
}
