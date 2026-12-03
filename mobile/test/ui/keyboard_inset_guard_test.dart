import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/ui/bottom_insets.dart';

/// A keyboard inset left behind after the keyboard has gone mustn't cut a
/// screen short; a real one, while typing, still makes room.
void main() {
  testWidgets('room for the keyboard only while a text field has focus', (
    tester,
  ) async {
    tester.view.devicePixelRatio = 2;
    tester.view.physicalSize = const Size(720, 1280);
    tester.view.viewPadding = const FakeViewPadding(bottom: 96);
    tester.view.padding = FakeViewPadding.zero;
    // The keyboard's inset, as Android can leave it once the keyboard's gone.
    tester.view.viewInsets = const FakeViewPadding(bottom: 600);
    addTearDown(tester.view.reset);

    final field = FocusNode();
    addTearDown(field.dispose);
    late double barPadding;
    await tester.pumpWidget(
      MaterialApp(
        builder: (context, child) => KeyboardInsetGuard(child: child!),
        home: Scaffold(
          body: Column(
            children: [
              TextField(focusNode: field),
              const Expanded(child: SizedBox(key: ValueKey('page'))),
            ],
          ),
          bottomNavigationBar: Builder(
            builder: (context) {
              barPadding = MediaQuery.paddingOf(context).bottom;
              return const SizedBox(height: 56);
            },
          ),
        ),
      ),
    );

    double pageBottom() =>
        tester.getBottomLeft(find.byKey(const ValueKey('page'))).dy;

    // Nothing focused: the page runs down to the bar, which clears the
    // phone's navigation bar with its padding.
    expect(pageBottom(), 640 - 56);
    expect(barPadding, 48);

    // Typing: the page stops above the keyboard.
    field.requestFocus();
    await tester.pump();
    expect(pageBottom(), 640 - 300);

    // Done typing: back to the full page, whatever the inset says.
    field.unfocus();
    await tester.pump();
    expect(pageBottom(), 640 - 56);
  });
}
