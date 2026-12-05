import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/day_history_screen.dart';
import 'package:relentless/features/log/day_screen.dart';
import 'package:relentless/features/log/log_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

void main() {
  /// A log with a flat white and a banana today, and a pie yesterday.
  void withEntries(FakeLogBackend log) {
    log
      ..serveDays(DateTime(2026, 11, 20), DateTime(2026, 11, 29))
      ..logged([
        log.food('Flat white', kcal: 120, time: '09:10:00'),
        log.food('Banana', kcal: 105, time: '07:30:00'),
      ])
      ..logged([log.food('Meat pie', kcal: 450, on: '2026-11-28')]);
  }

  /// Opens the day view from the Log tab's date chip.
  Future<FakeLogBackend> openDay(WidgetTester tester) async {
    final log = await openLog(tester, prepare: withEntries);
    await tester.tap(find.bySemanticsLabel('Logging to Today. Change the day'));
    await tester.settle();
    await tester.tap(find.text('Look at Today'));
    await tester.settle();
    expect(find.byType(DayScreen), findsOneWidget);
    return log;
  }

  group('the day view (FR-BACK-01, FR-BACK-02)', () {
    testWidgets('shows the totals and the timeline, in time order', (
      tester,
    ) async {
      await openDay(tester);

      expect(find.text('29 November 2026'), findsOneWidget);
      expect(find.text('225 kcal'), findsOneWidget);
      final banana = tester.getTopLeft(find.text('Banana')).dy;
      final flatWhite = tester.getTopLeft(find.text('Flat white')).dy;
      expect(banana, lessThan(flatWhite));
      expect(find.text('7:30 am'), findsOneWidget);
      expect(find.text('Estimated'), findsNWidgets(2));
    });

    testWidgets('the back button and swiping go to other days', (tester) async {
      await openDay(tester);
      // Nothing after today.
      expect(
        tester
            .widget<IconButton>(
              find.ancestor(
                of: find.byTooltip('Day after'),
                matching: find.byType(IconButton),
              ),
            )
            .onPressed,
        isNull,
      );

      await tester.tap(find.byTooltip('Day before'));
      await tester.settle();
      expect(find.text('28 November 2026'), findsOneWidget);
      expect(find.text('Meat pie'), findsOneWidget);

      await tester.fling(find.byType(PageView), const Offset(-400, 0), 1000);
      await tester.settle();
      expect(find.text('29 November 2026'), findsOneWidget);
      expect(find.text('Flat white'), findsOneWidget);

      await tester.fling(find.byType(PageView), const Offset(400, 0), 1000);
      await tester.settle();
      await tester.fling(find.byType(PageView), const Offset(400, 0), 1000);
      await tester.settle();
      expect(find.text('27 November 2026'), findsOneWidget);
      expect(find.text('Nothing logged on this day yet.'), findsOneWidget);
    });

    testWidgets('an entry can be edited from the timeline', (tester) async {
      final log = await openDay(tester);
      final id = log.entries.entries
          .firstWhere((entry) => entry.value['description'] == 'Banana')
          .key;

      await tester.tap(find.text('Banana'));
      await tester.settle();
      await tester.enterText(
        find.widgetWithText(TextField, 'What it was'),
        'Large banana',
      );
      await tester.enterText(find.widgetWithText(TextField, 'Energy'), '130');
      await tester.tap(find.text('Save'));
      await tester.settle();

      expect(log.backend.sentTo('PATCH /api/v1/entries/$id').single.body, {
        'description': 'Large banana',
        'food': {'kcal': 130},
        'expectedVersion': 0,
      });
      expect(find.text('Large banana'), findsOneWidget);
      expect(find.text('250 kcal'), findsOneWidget);
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
    });

    testWidgets('an entry can be moved to another day', (tester) async {
      final log = await openDay(tester);
      final id = log.entries.entries
          .firstWhere((entry) => entry.value['description'] == 'Banana')
          .key;

      await tester.tap(find.text('Banana'));
      await tester.settle();
      await tester.tap(find.text('Date'));
      await tester.settle();
      await tester.tap(find.text('28'));
      await tester.tap(find.text('OK'));
      await tester.settle();
      expect(find.text('Yesterday'), findsOneWidget);
      await tester.ensureVisible(find.text('Save'));
      await tester.tap(find.text('Save'));
      await tester.settle();

      expect(log.backend.sentTo('PATCH /api/v1/entries/$id').single.body, {
        'occurredOn': '2026-11-28',
        'expectedVersion': 0,
      });
    });

    testWidgets('a gym session says that changes move the session', (
      tester,
    ) async {
      await openLog(
        tester,
        prepare: (log) => log
          ..serveDays(DateTime(2026, 11, 20), DateTime(2026, 11, 29))
          ..logged([
            log.food('Push · Week 1', kcal: 300, time: '18:00:00')
              ..['source'] = 'WORKOUT',
          ]),
      );
      await tester.tap(
        find.bySemanticsLabel('Logging to Today. Change the day'),
      );
      await tester.settle();
      await tester.tap(find.text('Look at Today'));
      await tester.settle();

      await tester.tap(find.text('Push · Week 1'));
      await tester.settle();
      expect(
        find.textContaining('Changing its date or time moves the session'),
        findsOneWidget,
      );
    });

    testWidgets("an entry's meal slot can be changed (FR-FOOD-07)", (
      tester,
    ) async {
      final log = await openDay(tester);
      final id = log.entries.entries
          .firstWhere((entry) => entry.value['description'] == 'Banana')
          .key;

      await tester.tap(find.text('Banana'));
      await tester.settle();
      expect(
        tester
            .widget<ChoiceChip>(find.widgetWithText(ChoiceChip, 'Snack'))
            .selected,
        isTrue,
      );
      await tester.tap(find.widgetWithText(ChoiceChip, 'Breakfast'));
      await tester.pump();
      await tester.ensureVisible(find.text('Save'));
      await tester.tap(find.text('Save'));
      await tester.settle();

      expect(log.backend.sentTo('PATCH /api/v1/entries/$id').single.body, {
        'food': {'mealSlot': 'BREAKFAST'},
        'expectedVersion': 0,
      });
    });

    testWidgets('a deleted entry can be restored', (tester) async {
      final log = await openDay(tester);
      final id = log.entries.entries
          .firstWhere((entry) => entry.value['description'] == 'Banana')
          .key;

      await tester.tap(find.text('Banana'));
      await tester.settle();
      await tester.tap(find.text('Delete entry'));
      await tester.settle();

      expect(find.text('DELETED'), findsOneWidget);
      expect(find.text('120 kcal'), findsWidgets);
      await tester.tap(find.text('Restore'));
      await tester.settle();

      expect(
        log.backend.sentTo('POST /api/v1/entries/$id/restore'),
        hasLength(1),
      );
      expect(find.text('DELETED'), findsNothing);
      expect(find.text('225 kcal'), findsOneWidget);
    });

    testWidgets('the day can be closed and reopened', (tester) async {
      final log = await openDay(tester);

      await tester.tap(find.byTooltip('Close the day'));
      await tester.settle();
      expect(log.closedDays, {'2026-11-29'});
      expect(find.text('Closed'), findsOneWidget);

      await tester.tap(find.byTooltip('Reopen the day'));
      await tester.settle();
      expect(log.closedDays, isEmpty);
      expect(find.text('Open'), findsOneWidget);
    });

    testWidgets('"Log to" goes back to the chat for that day', (tester) async {
      await openDay(tester);
      await tester.tap(find.byTooltip('Day before'));
      await tester.settle();

      await tester.tap(find.text('Log to Yesterday'));
      await tester.settle();

      expect(find.byType(LogScreen), findsOneWidget);
      expect(
        find.bySemanticsLabel('Logging to Yesterday. Change the day'),
        findsOneWidget,
      );
    });
  });

  group("the day's history (FR-HIST-02, FR-HIST-03)", () {
    /// Straight from the Log tab's header (app review, recommendation 19).
    Future<FakeLogBackend> openHistory(WidgetTester tester) async {
      final log = await openLog(tester, prepare: withEntries);
      await tester.tap(find.byTooltip('History and undo'));
      await tester.settle();
      expect(find.byType(DayHistoryScreen), findsOneWidget);
      return log;
    }

    testWidgets('opens from the day view and the date chip too', (
      tester,
    ) async {
      await openDay(tester);
      await tester.tap(find.byTooltip('History'));
      await tester.settle();
      expect(find.byType(DayHistoryScreen), findsOneWidget);

      await tester.pageBack();
      await tester.settle();
      await tester.pageBack();
      await tester.settle();
      await tester.tap(
        find.bySemanticsLabel('Logging to Today. Change the day'),
      );
      await tester.settle();
      await tester.tap(find.text('History and undo for Today'));
      await tester.settle();
      expect(find.byType(DayHistoryScreen), findsOneWidget);
    });

    testWidgets('lists the changes, each with Undo', (tester) async {
      final log = await openHistory(tester);
      final changeset = log.changesets.keys.first;

      expect(find.text('Flat white, Banana'), findsOneWidget);
      expect(find.text('Meat pie'), findsNothing);
      await tester.tap(find.widgetWithText(TextButton, 'Undo'));
      await tester.settle();

      expect(log.undone, {changeset});
      expect(find.textContaining('Undone'), findsWidgets);
      expect(find.widgetWithText(TextButton, 'Undo'), findsNothing);
    });

    testWidgets('an undo that meets later changes asks, then discards them', (
      tester,
    ) async {
      final log = await openHistory(tester);
      final changeset = log.changesets.keys.first;
      log.conflicted.add(changeset);

      await tester.tap(find.widgetWithText(TextButton, 'Undo'));
      await tester.settle();
      expect(find.text('Keep later changes?'), findsOneWidget);
      await tester.tap(find.text('Undo them too'));
      await tester.settle();

      final sent = log.backend.sentTo(
        'POST /api/v1/changesets/$changeset/undo',
      );
      expect(sent.last.body, {'conflictMode': 'DISCARD_LATER'});
      expect(log.undone, {changeset});
    });

    testWidgets('putting the day back shows what will change first', (
      tester,
    ) async {
      final log = await openHistory(tester);
      log.revertChanges = [
        {
          'entityType': 'entry',
          'entityId': log.entries.keys.first,
          'action': 'DELETED',
          'description': 'Flat white',
          'occurredOn': '2026-11-29',
        },
      ];

      await tester.tap(find.text('Put this day back as it was at…'));
      await tester.settle();
      // The time picker opens at now, 10:00 am.
      await tester.tap(find.text('OK'));
      await tester.settle();

      final dryRun =
          log.backend.sentTo('POST /api/v1/revert').single.body! as Json;
      expect(dryRun['dryRun'], true);
      expect(dryRun['scope'], {
        'kind': 'RANGE',
        'from': '2026-11-29',
        'to': '2026-11-29',
      });
      expect(
        DateTime.parse(dryRun['at']! as String)
            .isAtSameMomentAs(DateTime(2026, 11, 29, 10)),
        isTrue,
      );
      expect(
        find.text('Put the day back as it was at 10:00 am?'),
        findsOneWidget,
      );
      expect(find.text('Remove Flat white'), findsOneWidget);

      await tester.tap(find.text('Put it back'));
      await tester.settle();

      final applied =
          log.backend.sentTo('POST /api/v1/revert').last.body! as Json;
      expect(applied['dryRun'], false);
      expect(find.text('Day put back'), findsOneWidget);
    });

    testWidgets('nothing to put back says so', (tester) async {
      final log = await openHistory(tester);

      await tester.tap(find.text('Put this day back as it was at…'));
      await tester.settle();
      await tester.tap(find.text('OK'));
      await tester.settle();

      expect(log.backend.sentTo('POST /api/v1/revert'), hasLength(1));
      expect(find.textContaining('Nothing to change'), findsOneWidget);
    });

    testWidgets('a range of days can be put back too', (tester) async {
      final log = await openHistory(tester);
      log.revertChanges = [
        {
          'entityType': 'entry',
          'entityId': log.entries.keys.first,
          'action': 'DELETED',
          'description': 'Flat white',
          'occurredOn': '2026-11-29',
        },
      ];

      await tester.tap(find.text('Put a range of days back…'));
      await tester.settle();
      // Choose 27 to 29 November in the range picker.
      await tester.tap(find.text('27').last);
      await tester.pump();
      await tester.tap(find.text('29').last);
      await tester.settle();
      await tester.tap(find.text('Save'));
      await tester.settle();
      // Back to how they were today, at 10:00 am.
      await tester.tap(find.text('OK'));
      await tester.settle();
      await tester.tap(find.text('OK'));
      await tester.settle();

      final dryRun =
          log.backend.sentTo('POST /api/v1/revert').single.body! as Json;
      expect(dryRun['scope'], {
        'kind': 'RANGE',
        'from': '2026-11-27',
        'to': '2026-11-29',
      });
      expect(
        find.text(
          'Put 27 Nov – 29 Nov back as they were at Sun 29 Nov, 10:00 am?',
        ),
        findsOneWidget,
      );

      await tester.tap(find.text('Put it back'));
      await tester.settle();
      expect(find.text('Days put back'), findsOneWidget);
    });
  });
}
