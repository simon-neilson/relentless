import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/build_info.dart';

void main() {
  Widget app(Widget child) => Directionality(
    textDirection: TextDirection.ltr,
    child: MediaQuery(data: const MediaQueryData(), child: child),
  );

  testWidgets('without the switch, shows nothing', (tester) async {
    await tester.pumpWidget(app(const BuildLabel(child: Text('screen'))));

    expect(BuildInfo.showLabel, isFalse);
    expect(find.text('screen'), findsOneWidget);
    expect(find.byType(Stack), findsNothing);
  });

  testWidgets('sits in the bottom-right corner and lets taps through', (
    tester,
  ) async {
    var taps = 0;
    tester.view.physicalSize = const Size(400, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);

    await tester.pumpWidget(
      app(
        BuildLabel(
          text: '0.1.0+42 abc1234\n2026-11-30 02:55Z',
          child: GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: () => taps++,
            child: const SizedBox.expand(),
          ),
        ),
      ),
    );

    final label = find.text('0.1.0+42 abc1234\n2026-11-30 02:55Z');
    expect(label, findsOneWidget);
    final box = tester.getRect(label);
    expect(box.right, lessThanOrEqualTo(400));
    expect(box.right, greaterThan(390));
    expect(box.bottom, greaterThan(790));
    // Two short lines, kept clear of the middle of the screen.
    expect(box.left, greaterThan(200));
    expect(box.height, lessThan(20));

    await tester.tapAt(box.center);
    expect(taps, 1);
  });
}
