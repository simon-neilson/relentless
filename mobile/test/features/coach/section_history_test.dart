import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coach/section_history_screen.dart';
import 'package:relentless/features/coach/section_screen.dart';
import 'package:relentless/ui/error_message.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

void main() {
  /// A backend whose goals section has been saved twice: the empty start,
  /// then two versions of the text.
  FakeBackend withGoalsEditedTwice() => FakeBackend()
    ..saveSection(1, 'Reach 95 kg\nKeep my strength')
    ..saveSection(1, 'Reach 92 kg\nKeep my strength\nSleep 8 hours');

  Future<FakeBackend> openHistory(
    WidgetTester tester,
    FakeBackend backend,
  ) async {
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Your coach'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Goals & phases'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('History'));
    await tester.pumpAndSettle();
    expect(find.byType(SectionHistoryScreen), findsOneWidget);
    return backend;
  }

  String restore(FakeBackend backend, int version) =>
      'POST /api/v1/context/sections/${backend.sections[1]['id']}'
      '/versions/$version/restore';

  group('history (FR-CTX-04, FR-CTX-10)', () {
    testWidgets('lists every version, newest first, with what changed', (
      tester,
    ) async {
      await openHistory(tester, withGoalsEditedTwice());

      expect(find.text('Version 3'), findsOneWidget);
      expect(find.text('Version 2'), findsOneWidget);
      expect(find.text('CURRENT'), findsOneWidget);
      // Version 3 changed one line and added one; one line stayed.
      expect(find.text('Reach 95 kg'), findsWidgets);
      expect(find.text('Reach 92 kg'), findsOneWidget);
      expect(find.text('Sleep 8 hours'), findsOneWidget);
      expect(find.text('1 line unchanged'), findsOneWidget);

      await tester.scrollUntilVisible(
        find.text('Version 1'),
        200,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.text('Where this section started.'), findsOneWidget);
    });

    testWidgets('only earlier versions can be restored', (tester) async {
      await openHistory(tester, withGoalsEditedTwice());

      // Versions 2 and 1 are built; version 3 is the current one.
      expect(
        find.descendant(
          of: find.ancestor(
            of: find.text('Version 3'),
            matching: find.byType(Row),
          ),
          matching: find.text('Restore'),
        ),
        findsNothing,
      );
      expect(find.widgetWithText(TextButton, 'Restore'), findsWidgets);
    });

    testWidgets('restoring makes a new version with the earlier text', (
      tester,
    ) async {
      final backend = await openHistory(tester, withGoalsEditedTwice());

      await tester.tap(find.widgetWithText(TextButton, 'Restore').first);
      await tester.pumpAndSettle();

      expect(backend.sentTo(restore(backend, 2)), hasLength(1));
      expect(find.text('Restored as version 4'), findsOneWidget);
      expect(find.text('Version 4'), findsOneWidget);

      await tester.tap(find.byTooltip('Back'));
      await tester.pumpAndSettle();
      expect(find.byType(SectionScreen), findsOneWidget);
      expect(find.textContaining('Reach 95 kg'), findsOneWidget);
    });

    testWidgets('a section nobody has changed has one version', (tester) async {
      await openHistory(tester, FakeBackend());

      expect(find.text('Version 1'), findsOneWidget);
      expect(find.text('CURRENT'), findsOneWidget);
      expect(find.widgetWithText(TextButton, 'Restore'), findsNothing);
    });

    testWidgets('says so when the history fails to load, and Try again loads', (
      tester,
    ) async {
      final backend = FakeBackend();
      final key =
          'GET /api/v1/context/sections/${backend.sections[1]['id']}/versions';
      final working = backend.handlers[key]!;
      backend.handlers[key] = (_) =>
          FakeBackend.problem(503, 'The service is unavailable.');

      await openHistory(tester, backend);

      expect(find.byType(ErrorMessage), findsOneWidget);
      expect(backend.sentTo(key), hasLength(1));

      backend.handlers[key] = working;
      await tester.tap(find.widgetWithText(TextButton, 'Try again'));
      await tester.pumpAndSettle();

      expect(find.text('Version 1'), findsOneWidget);
    });
  });
}
