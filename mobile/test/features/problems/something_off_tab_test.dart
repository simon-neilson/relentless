import 'package:dio/dio.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/problems/something_off_sheet.dart';
import 'package:relentless/features/profile/profile_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Something's off? from every screen, with a screenshot the person sees and
/// can take out before sending (SPEC FR-ADM-16).
void main() {
  const withScreenshot = 'POST /api/v1/me/something-off/with-screenshot';
  const withoutScreenshot = 'POST /api/v1/me/something-off';
  final tab = find.byKey(const ValueKey('something-off-tab'));

  Future<FakeBackend> openApp(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = await tester.pumpApp(somethingOffTab: true);
    backend.handlers[withScreenshot] = (_) => ResponseBody.fromString('', 204);
    backend.handlers[withoutScreenshot] = (_) =>
        ResponseBody.fromString('', 204);
    await tester.skipSplash();
    return backend;
  }

  /// Taps the tab. Taking the picture needs real time, not the test clock.
  Future<void> tapTab(WidgetTester tester) async {
    await tester.tap(tab);
    for (var i = 0; i < 40; i++) {
      await tester.runAsync(
        () => Future<void>.delayed(const Duration(milliseconds: 50)),
      );
      await tester.pump();
      if (find.byType(SomethingOffSheet).evaluate().isNotEmpty) break;
    }
    await tester.settle();
  }

  testWidgets('the tab opens the form with a picture of the screen, which '
      'goes with the note', (tester) async {
    final backend = await openApp(tester);
    expect(tab, findsOneWidget);

    await tapTab(tester);

    expect(find.byType(SomethingOffSheet), findsOneWidget);
    expect(
      find.byKey(const ValueKey('something-off-screenshot')),
      findsOneWidget,
    );
    expect(find.textContaining('only the owner sees it'), findsOneWidget);
    // The tab hides while the form is open.
    expect(tab, findsNothing);

    await tester.enterText(find.byType(EditableText), 'The ring is blank');
    await tester.tap(find.text('Send'));
    await tester.settle();

    final sent = backend.sentTo(withScreenshot);
    expect(sent, hasLength(1));
    final form = sent.single.options.data as FormData;
    expect(form.files.single.key, 'screenshot');
    expect(form.files.single.value.length, greaterThan(0));
    expect(
      form.fields,
      contains(
        isA<MapEntry<String, String>>()
            .having((f) => f.key, 'key', 'words')
            .having((f) => f.value, 'value', 'The ring is blank'),
      ),
    );
    expect(backend.sentTo(withoutScreenshot), isEmpty);
    expect(find.byType(SomethingOffSheet), findsNothing);
    expect(tab, findsOneWidget);
  });

  testWidgets('a screenshot taken out stays out, and can be put back', (
    tester,
  ) async {
    final backend = await openApp(tester);
    await tapTab(tester);

    await tester.tap(find.text('Take it out'));
    await tester.pump();
    expect(find.text('No picture goes with it.'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('something-off-screenshot')),
      findsNothing,
    );

    await tester.tap(find.text('Put it back'));
    await tester.pump();
    expect(
      find.byKey(const ValueKey('something-off-screenshot')),
      findsOneWidget,
    );

    await tester.tap(find.text('Take it out'));
    await tester.pump();
    await tester.tap(find.text('Send'));
    await tester.settle();

    expect(backend.sentTo(withScreenshot), isEmpty);
    expect(backend.sentTo(withoutScreenshot), hasLength(1));
  });

  testWidgets('Profile turns the tab off and on', (tester) async {
    await openApp(tester);
    expect(tab, findsOneWidget);

    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    expect(find.byType(ProfileScreen), findsOneWidget);
    await tester.tapText('Help & advanced');
    await tester.tapText("Something's off tab on every screen");
    expect(tab, findsNothing);

    await tester.tapText("Something's off tab on every screen");
    expect(tab, findsOneWidget);
  });
}
