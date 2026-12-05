import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

const _coverage = '/api/v1/context/coverage';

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

  /// Opens the section called [title] and scrolls down to its checklist.
  Future<void> openChecklist(WidgetTester tester, String title) async {
    await tester.scrollUntilVisible(
      find.text(title),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    await tester.ensureVisible(find.text(title));
    await tester.pumpAndSettle();
    await tester.tap(find.text(title));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Add item'),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    await tester.ensureVisible(find.text('Add item'));
    await tester.pumpAndSettle();
  }

  /// Scrolls the reading view until [finder] is on screen.
  Future<void> scrollTo(WidgetTester tester, Finder finder) =>
      tester.scrollUntilVisible(
        finder,
        200,
        scrollable: find.byType(Scrollable).last,
      );

  /// Scrolls to the checklist item with [label] and opens it.
  Future<void> openItem(WidgetTester tester, String label) async {
    await scrollTo(tester, find.text(label));
    await tester.ensureVisible(find.text(label));
    await tester.pumpAndSettle();
    await tester.tap(find.text(label));
    await tester.pumpAndSettle();
  }

  String item(FakeBackend backend, int section, String key) =>
      '$_coverage/${backend.sections[section]['id']}/items/$key';

  group('overview (FR-CTX-10)', () {
    testWidgets('each card has a coverage meter in words', (tester) async {
      final backend = FakeBackend();
      // Goals & phases: two of three core items covered is 4 of 9.
      final goals = backend.checklists.putIfAbsent(
        backend.sections[1]['id']! as String,
        () => [],
      );
      expect(goals, hasLength(6));
      goals[0]['status'] = 'COVERED';
      goals[1]['status'] = 'COVERED';

      await openYourCoach(tester, backend: backend);

      expect(find.text('44% covered · 2 of 3 must-haves'), findsOneWidget);
      expect(find.text('0% covered · 0 of 3 must-haves'), findsWidgets);
      expect(
        find.bySemanticsLabel(RegExp('44% covered · 2 of 3 must-haves')),
        findsOneWidget,
      );
    });

    testWidgets('a section due for review is flagged in words', (tester) async {
      final backend = FakeBackend();
      backend.sections[1].addAll({
        'bodyMd': 'Reach 92 kg.',
        'status': 'ACTIVE',
      });
      backend.staleSections.add(backend.sections[1]['id']! as String);

      await openYourCoach(tester, backend: backend);

      expect(find.text('Due for review'), findsOneWidget);

      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();
      expect(find.text('Due for review'), findsOneWidget);
      expect(
        find.textContaining("hasn't changed in over 90 days"),
        findsOneWidget,
      );
    });

    testWidgets('the cards still show if coverage cannot be loaded', (
      tester,
    ) async {
      final backend = FakeBackend();
      backend.handlers['GET $_coverage'] = (_) =>
          FakeBackend.problem(500, 'Something went wrong.');

      await openYourCoach(tester, backend: backend);

      expect(find.text('Profile'), findsOneWidget);
      expect(find.textContaining('% covered'), findsNothing);

      // The checklist says so, and can try again.
      await tester.tap(find.text('Profile'));
      await tester.pumpAndSettle();
      await scrollTo(tester, find.text("The checklist couldn't be loaded."));
      backend.handlers.remove('GET $_coverage');
      backend.handlers['GET $_coverage'] =
          FakeBackend().handlers['GET $_coverage']!;
      await tester.ensureVisible(find.text('Try again'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Try again'));
      await tester.pumpAndSettle();
      expect(find.text("The checklist couldn't be loaded."), findsNothing);
    });
  });

  group('checklist (FR-INT-01, FR-INT-05)', () {
    testWidgets('shows each item with its importance and status in words', (
      tester,
    ) async {
      await openYourCoach(tester);
      await openChecklist(tester, 'Events');

      expect(find.text('CHECKLIST'), findsOneWidget);
      expect(
        find.text('Upcoming or recent travel, illness or holidays, with dates'),
        findsOneWidget,
      );
      expect(find.text('Core · Not yet covered'), findsNWidgets(2));
    });

    testWidgets("an item's status and note can be set", (tester) async {
      final backend = await openYourCoach(tester);
      await openChecklist(tester, 'Events');

      await openItem(tester, 'How each one should be treated');
      await tester.tap(find.text('Partly covered'));
      await tester.pump();
      await tester.enterText(
        find.widgetWithText(TextField, 'Note (optional)'),
        '  Holidays relax targets.  ',
      );
      await tester.tap(find.widgetWithText(FilledButton, 'Save'));
      await tester.pumpAndSettle();

      expect(
        backend
            .sentTo('PUT ${item(backend, 6, 'event_treatment')}')
            .single
            .body,
        {'status': 'PARTIAL', 'note': 'Holidays relax targets.'},
      );
      await scrollTo(
        tester,
        find.text('Core · Partly covered\nHolidays relax targets.'),
      );
      expect(
        find.text('Core · Partly covered\nHolidays relax targets.'),
        findsOneWidget,
      );
      // Half of one of two core items.
      expect(find.text('25% covered · 0 of 2 must-haves'), findsOneWidget);
    });

    testWidgets('not relevant leaves an item out of the figure', (
      tester,
    ) async {
      final backend = await openYourCoach(tester);
      await openChecklist(tester, 'Events');

      await openItem(tester, 'How each one should be treated');
      await tester.tap(find.text('Not relevant'));
      await tester.tap(find.widgetWithText(FilledButton, 'Save'));
      await tester.pumpAndSettle();

      expect(
        backend
            .sentTo('PUT ${item(backend, 6, 'event_treatment')}')
            .single
            .body,
        {'status': 'NOT_RELEVANT', 'note': ''},
      );
      await scrollTo(tester, find.text('0% covered · 0 of 1 must-haves'));
      expect(find.text('Core · Not relevant'), findsOneWidget);
    });

    testWidgets('cancelling changes nothing', (tester) async {
      final backend = await openYourCoach(tester);
      await openChecklist(tester, 'Events');

      await openItem(tester, 'How each one should be treated');
      await tester.tap(find.text('Covered'));
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();

      expect(
        backend.requests.where((request) => request.options.method == 'PUT'),
        isEmpty,
      );
    });

    testWidgets('an item of your own can be added and removed', (tester) async {
      final backend = await openYourCoach(tester);
      await openChecklist(tester, 'Events');

      await tester.tap(find.text('Add item'));
      await tester.pumpAndSettle();
      // No label yet, so nothing to add.
      expect(
        tester
            .widget<TextButton>(find.widgetWithText(TextButton, 'Add'))
            .onPressed,
        isNull,
      );
      await tester.enterText(
        find.widgetWithText(TextField, 'What should this section cover?'),
        'Race day plan',
      );
      await tester.tap(find.text('Must-have'));
      await tester.pump();
      await tester.tap(find.widgetWithText(TextButton, 'Add'));
      await tester.pumpAndSettle();

      final sectionId = backend.sections[6]['id'];
      expect(backend.sentTo('POST $_coverage/$sectionId/items').single.body, {
        'label': 'Race day plan',
        'hint': '',
        'importance': 'CORE',
      });
      await scrollTo(tester, find.text('Race day plan'));
      expect(find.text('0% covered · 0 of 3 must-haves'), findsOneWidget);

      await openItem(tester, 'Race day plan');
      await tester.tap(find.text('Remove item'));
      await tester.pumpAndSettle();

      expect(
        backend.sentTo('DELETE $_coverage/$sectionId/items/own_000000000001'),
        hasLength(1),
      );
      expect(find.text('Race day plan'), findsNothing);
    });

    testWidgets('a default item has no Remove', (tester) async {
      await openYourCoach(tester);
      await openChecklist(tester, 'Events');

      await openItem(tester, 'How each one should be treated');

      expect(find.text('Remove item'), findsNothing);
    });

    testWidgets('a refused change says why', (tester) async {
      final backend = FakeBackend();
      await openYourCoach(tester, backend: backend);
      backend.handlers['PUT ${item(backend, 6, 'event_treatment')}'] = (_) =>
          FakeBackend.problem(
            403,
            'Agree to storing your health information first.',
          );
      await openChecklist(tester, 'Events');

      await openItem(tester, 'How each one should be treated');
      await tester.tap(find.text('Covered'));
      await tester.tap(find.widgetWithText(FilledButton, 'Save'));
      await tester.pumpAndSettle();

      expect(
        find.text('Agree to storing your health information first.'),
        findsOneWidget,
      );
    });

    testWidgets('a section of your own starts with no checklist', (
      tester,
    ) async {
      await openYourCoach(tester);
      await tester.tapText('Add a section of your own');
      await tester.enterText(find.byType(TextField), 'Climbing');
      await tester.pump();
      await tester.tap(find.widgetWithText(TextButton, 'Add'));
      await tester.pumpAndSettle();
      await scrollTo(tester, find.text('Add item'));

      expect(
        find.text(
          'This section has no checklist yet. Add the things it should cover.',
        ),
        findsOneWidget,
      );
      expect(find.textContaining('% covered'), findsNothing);
    });
  });

  testWidgets('Profile shows overall coverage, fresh after Your coach', (
    tester,
  ) async {
    final backend = await tester.pumpApp();
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();

    expect(find.text('Tell your coach about yourself'), findsOneWidget);

    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    expect(find.text('Your coach knows 0% of what it needs'), findsOneWidget);
    await tester.tap(find.text('About you'));
    await tester.pumpAndSettle();
    for (final item in backend.checklists.values.expand((items) => items)) {
      item['status'] = 'COVERED';
    }
    await tester.tap(find.byTooltip('Back'));
    await tester.pumpAndSettle();
    expect(find.text('Your coach knows 100% of what it needs'), findsOneWidget);

    await tester.tap(find.byTooltip('Back'));
    await tester.pumpAndSettle();
    expect(find.text('Your coach has everything it needs'), findsOneWidget);
  });
}
