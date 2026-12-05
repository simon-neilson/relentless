import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coach/section_screen.dart';
import 'package:relentless/features/coach/your_coach_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

const _sections = '/api/v1/context/sections';

void main() {
  Future<FakeBackend> openYourCoach(
    WidgetTester tester, {
    FakeBackend? backend,
  }) async {
    final fake = await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('About you'));
    await tester.pumpAndSettle();
    return fake;
  }

  Future<void> addSection(WidgetTester tester, String title) async {
    await tester.tapText('Add a section of your own');
    await tester.enterText(find.byType(TextField), title);
    await tester.pump();
    await tester.tap(find.widgetWithText(TextButton, 'Add'));
    await tester.pumpAndSettle();
  }

  /// The key of a request that changes the section at [index].
  String change(FakeBackend backend, int index) =>
      'PATCH $_sections/${backend.sections[index]['id']}';

  group('a section of your own (FR-CTX-02)', () {
    testWidgets('is added with a title, and opens', (tester) async {
      final backend = await openYourCoach(tester);

      await tester.tapText('Add a section of your own');
      // No title yet, so nothing to add.
      expect(
        tester
            .widget<TextButton>(find.widgetWithText(TextButton, 'Add'))
            .onPressed,
        isNull,
      );
      await tester.enterText(find.byType(TextField), 'Supplements');
      await tester.pump();
      await tester.tap(find.widgetWithText(TextButton, 'Add'));
      await tester.pumpAndSettle();

      expect(backend.sentTo('POST $_sections').single.body, {
        'title': 'Supplements',
      });
      expect(find.byType(SectionScreen), findsOneWidget);
      expect(find.text('Supplements'), findsOneWidget);
      expect(find.text('NOT STARTED'), findsOneWidget);

      await tester.tap(find.byTooltip('Back'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Supplements'),
        200,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.text('Supplements'), findsOneWidget);
    });

    testWidgets('can be deleted, after confirming', (tester) async {
      final backend = await openYourCoach(tester);
      await addSection(tester, 'Supplements');
      final id = backend.sections.last['id'];

      await tester.tap(find.byTooltip('More'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Delete section'));
      await tester.pumpAndSettle();
      expect(
        find.text('This deletes “Supplements” and its history for good.'),
        findsOneWidget,
      );
      await tester.tap(find.widgetWithText(TextButton, 'Delete'));
      await tester.pumpAndSettle();

      expect(backend.sentTo('DELETE $_sections/$id'), hasLength(1));
      expect(find.byType(YourCoachScreen), findsOneWidget);
      expect(backend.sections, hasLength(10));
    });

    testWidgets('a default section offers no delete', (tester) async {
      await openYourCoach(tester);
      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();

      await tester.tap(find.byTooltip('More'));
      await tester.pumpAndSettle();

      expect(find.text('Archive'), findsOneWidget);
      expect(find.text('Delete section'), findsNothing);
    });
  });

  group('what a section is used for (FR-CTX-05)', () {
    testWidgets('can be changed', (tester) async {
      final backend = await openYourCoach(tester);
      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();

      await tester.tap(find.widgetWithText(TextButton, 'Change tasks'));
      await tester.pumpAndSettle();
      await tester.tap(find.widgetWithText(CheckboxListTile, 'Photo logging'));
      await tester.tap(find.widgetWithText(CheckboxListTile, 'Daily briefing'));
      await tester.pump();
      await tester.tap(find.widgetWithText(TextButton, 'Save'));
      await tester.pumpAndSettle();

      expect(backend.sentTo(change(backend, 1)).single.body, {
        'expectedVersion': 1,
        'taskScope': [
          'photo',
          'context_extract',
          'session_review',
          'weekly_review',
          'ask',
          'working_suggest',
          'working_ask',
        ],
      });
      expect(find.text('Photo logging'), findsOneWidget);
      expect(find.text('Daily briefing'), findsNothing);
    });

    testWidgets('cancelling changes nothing', (tester) async {
      final backend = await openYourCoach(tester);
      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();

      await tester.tap(find.widgetWithText(TextButton, 'Change tasks'));
      await tester.pumpAndSettle();
      await tester.tap(find.widgetWithText(CheckboxListTile, 'Photo logging'));
      await tester.tap(find.widgetWithText(TextButton, 'Cancel'));
      await tester.pumpAndSettle();

      expect(backend.sentTo(change(backend, 1)), isEmpty);
    });
  });

  group('active dates (FR-CTX-01)', () {
    testWidgets('a date can be cleared, leaving that side open', (
      tester,
    ) async {
      final backend = FakeBackend();
      backend.sections[1].addAll({
        'validFrom': '2026-12-01',
        'validTo': '2027-06-30',
      });
      await openYourCoach(tester, backend: backend);
      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('1 Dec 2026 to 30 Jun 2027'),
        200,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.text('1 Dec 2026 to 30 Jun 2027'), findsOneWidget);

      await tester.tapText('Change dates');
      expect(find.text('30 Jun 2027'), findsOneWidget);
      await tester.tap(find.byTooltip('Clear the last day'));
      await tester.pump();
      expect(find.text('Not set'), findsOneWidget);
      await tester.tap(find.widgetWithText(TextButton, 'Save'));
      await tester.pumpAndSettle();

      expect(backend.sentTo(change(backend, 1)).single.body, {
        'expectedVersion': 1,
        'validity': {'from': '2026-12-01'},
      });
      expect(find.text('From 1 Dec 2026'), findsOneWidget);
    });

    testWidgets('a day can be chosen from the calendar', (tester) async {
      final backend = await openYourCoach(tester);
      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();

      await tester.tapText('Change dates');
      await tester.tap(find.byTooltip('Choose the first day'));
      await tester.pumpAndSettle();
      // The calendar opens on today; OK takes it.
      await tester.tap(find.text('OK'));
      await tester.pumpAndSettle();
      await tester.tap(find.widgetWithText(TextButton, 'Save'));
      await tester.pumpAndSettle();

      final validity =
          (backend.sentTo(change(backend, 1)).single.body! as Map)['validity']
              as Map;
      expect(validity['from'], matches(RegExp(r'^\d{4}-\d{2}-\d{2}$')));
      expect(validity.containsKey('to'), isFalse);
      expect(find.textContaining('From '), findsOneWidget);
    });
  });
}
