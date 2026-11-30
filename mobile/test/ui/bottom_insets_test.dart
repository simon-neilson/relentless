import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/theme/app_theme.dart';
import 'package:relentless/ui/bottom_insets.dart';

/// A small phone, 360 × 640 points, drawn edge to edge.
void _smallPhone(WidgetTester tester, {double bar = 48, double keyboard = 0}) {
  tester.view.devicePixelRatio = 2;
  tester.view.physicalSize = const Size(720, 1280);
  // The engine reports the bar in viewPadding; padding is what the keyboard
  // leaves of it.
  tester.view.viewPadding = FakeViewPadding(bottom: bar * 2);
  tester.view.padding = FakeViewPadding(
    bottom: keyboard >= bar ? 0 : (bar - keyboard) * 2,
  );
  tester.view.viewInsets = FakeViewPadding(bottom: keyboard * 2);
  addTearDown(tester.view.reset);
}

Future<void> _openSheet(
  WidgetTester tester,
  WidgetBuilder builder, {
  bool isScrollControlled = true,
}) async {
  await tester.pumpWidget(
    MaterialApp(
      theme: AppTheme.dark(),
      home: Builder(
        builder: (context) => Scaffold(
          body: Center(
            child: TextButton(
              onPressed: () => showAppSheet<void>(
                context: context,
                isScrollControlled: isScrollControlled,
                builder: builder,
              ),
              child: const Text('Open'),
            ),
          ),
        ),
      ),
    ),
  );
  await tester.tap(find.text('Open'));
  await tester.pumpAndSettle();
}

/// A tall sheet with its action pinned at the bottom, like Backfill history.
Widget _tallSheet(BuildContext context) => SizedBox(
  height: MediaQuery.sizeOf(context).height * 0.9,
  child: Column(
    children: [
      const Expanded(child: SizedBox()),
      BottomActionBar(
        child: FilledButton(onPressed: () {}, child: const Text('Save')),
      ),
    ],
  ),
);

void main() {
  group('showAppSheet', () {
    testWidgets('keeps a pinned action above the navigation bar', (
      tester,
    ) async {
      _smallPhone(tester);
      await _openSheet(tester, _tallSheet);

      final save = tester.getRect(find.text('Save'));
      expect(save.bottom, lessThanOrEqualTo(640 - 48));
    });

    testWidgets('keeps a short sheet\'s last row above the navigation bar', (
      tester,
    ) async {
      _smallPhone(tester);
      await _openSheet(
        tester,
        (_) => Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            for (var i = 0; i < 3; i++)
              ListTile(title: Text('Row $i'), onTap: () {}),
          ],
        ),
        isScrollControlled: false,
      );

      expect(
        tester.getRect(find.byType(ListTile).last).bottom,
        lessThanOrEqualTo(640 - 48),
      );
    });

    testWidgets('keeps the action above the keyboard', (tester) async {
      _smallPhone(tester, keyboard: 300);
      await _openSheet(
        tester,
        (_) => Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const TextField(),
            BottomActionBar(
              child: FilledButton(onPressed: () {}, child: const Text('Save')),
            ),
          ],
        ),
      );

      expect(
        tester.getRect(find.text('Save')).bottom,
        lessThanOrEqualTo(640 - 300),
      );
    });

    testWidgets('content inside reads the bar and keyboard as cleared', (
      tester,
    ) async {
      _smallPhone(tester, keyboard: 300);
      late MediaQueryData inside;
      await _openSheet(tester, (context) {
        inside = MediaQuery.of(context);
        return const SizedBox(height: 100);
      });

      expect(inside.padding.bottom, 0);
      expect(inside.viewInsets.bottom, 0);
      expect(systemBarInset(tester.element(find.byType(SizedBox).last)), 0);
    });
  });

  Future<void> pumpScreen(WidgetTester tester, WidgetBuilder body) =>
      tester.pumpWidget(
        MaterialApp(
          theme: AppTheme.dark(),
          home: Scaffold(
            appBar: AppBar(title: const Text('Screen')),
            body: Builder(builder: body),
          ),
        ),
      );

  testWidgets('a full screen\'s list scrolls its last line clear of the bar', (
    tester,
  ) async {
    _smallPhone(tester);
    await pumpScreen(
      tester,
      (context) => ListView(
        padding: const EdgeInsets.all(16).clearSystemBar(context),
        children: [
          for (var i = 0; i < 30; i++)
            SizedBox(height: 40, child: Text('Line $i')),
        ],
      ),
    );

    await tester.drag(find.byType(ListView), const Offset(0, -5000));
    await tester.pumpAndSettle();
    expect(
      tester.getRect(find.text('Line 29')).bottom,
      lessThanOrEqualTo(640 - 48),
    );
  });

  testWidgets('a full screen\'s footer sits above the bar', (tester) async {
    _smallPhone(tester);
    await pumpScreen(
      tester,
      (context) => Column(
        children: [
          const Expanded(child: SizedBox()),
          BottomActionBar(
            child: FilledButton(onPressed: () {}, child: const Text('Save')),
          ),
        ],
      ),
    );

    expect(
      tester.getRect(find.text('Save')).bottom,
      lessThanOrEqualTo(640 - 48),
    );
  });
}
