import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/ui/macro_bar.dart';

/// The macro bar's track ends at the target, so reaching it fills the bar;
/// past it, the overshoot shows beyond the marker.
void main() {
  Future<double> fillWidth(WidgetTester tester, double value) async {
    await tester.pumpWidget(
      MaterialApp(
        home: Center(
          child: SizedBox(
            width: 200,
            child: MacroBar(value: value, target: 160),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    return tester.getSize(find.byType(AnimatedContainer)).width;
  }

  testWidgets('reaching the target fills the bar', (tester) async {
    expect(await fillWidth(tester, 160), 200);
    expect(await fillWidth(tester, 80), 100);
    expect(find.byKey(const ValueKey('macroBarOver')), findsNothing);
  });

  testWidgets('going over shows past the marker', (tester) async {
    // The track runs to 110% of the value, so the fill stops short of its end.
    expect(await fillWidth(tester, 200), closeTo(200 / 1.1, 0.01));
    expect(find.byKey(const ValueKey('macroBarOver')), findsOneWidget);
    final left = tester.getTopLeft(find.byType(MacroBar)).dx;
    final marker = tester.getCenter(
      find.byKey(const ValueKey('macroBarTarget')),
    );
    // The target sits at 160 of 220.
    expect(marker.dx - left, closeTo(200 * 160 / 220 - 1, 1));
  });
}
