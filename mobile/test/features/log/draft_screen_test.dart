import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/draft_screen.dart';
import 'package:relentless/features/log/drafts_screen.dart';
import 'package:relentless/features/log/request_progress.dart';
import 'package:relentless/ui/task_progress.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

void main() {
  late String draftId;

  /// A back-fill of a weekend away, with the trip proposed for Events.
  void withDraft(FakeLogBackend log) {
    draftId = log.addDraft(
      'Weekend in Orange',
      {
        '2026-11-21': [('Pub lunch', 900), ('3 schooners', 450)],
        '2026-11-22': [('Big breakfast', 1100)],
      },
      proposals: [('Weekend in Orange', 'Away for the weekend, ate out.')],
    );
  }

  /// Opens the draft from the Log tab's menu.
  Future<FakeLogBackend> openDraft(WidgetTester tester) async {
    final log = await openLog(tester, prepare: withDraft);
    await tester.tap(find.byTooltip('More'));
    await tester.settle();
    await tester.tap(find.text('Drafts to review'));
    await tester.settle();
    expect(find.byType(DraftsScreen), findsOneWidget);
    expect(find.text('2 days · 3 items · 29 Nov'), findsOneWidget);
    await tester.tap(find.text('Weekend in Orange'));
    await tester.settle();
    expect(find.byType(DraftScreen), findsOneWidget);
    return log;
  }

  String path(String rest) => '/api/v1/drafts/$draftId$rest';

  group('draft review (§7.4 Log, FR-BACK-03)', () {
    testWidgets('shows the draft day by day, with kcal per day', (
      tester,
    ) async {
      await openDraft(tester);

      expect(find.text('Saturday 21 Nov'), findsOneWidget);
      expect(find.text('1,350 kcal'), findsOneWidget);
      expect(find.text('Pub lunch'), findsOneWidget);
      expect(find.text('Filled in later'), findsWidgets);
      await tester.scrollUntilVisible(
        find.text('Sunday 22 Nov'),
        200,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.text('1,100 kcal'), findsWidgets);
    });

    testWidgets('an item can be left out and brought back', (tester) async {
      final log = await openDraft(tester);
      final items = (log.drafts[draftId]!['items']! as List).cast<Json>();

      await tester.tap(find.byTooltip('Leave out').at(1));
      await tester.settle();
      expect(log.backend.sentTo('PATCH ${path('')}').last.body, {
        'items': [
          {'op': 'EXCLUDE', 'id': items[1]['id']},
        ],
      });
      expect(find.text('Left out'), findsOneWidget);
      expect(find.text('900 kcal'), findsWidgets);

      await tester.tap(find.byTooltip('Bring back'));
      await tester.settle();
      expect(log.backend.sentTo('PATCH ${path('')}').last.body, {
        'items': [
          {'op': 'INCLUDE', 'id': items[1]['id']},
        ],
      });
      expect(find.text('Left out'), findsNothing);
      expect(find.text('1,350 kcal'), findsOneWidget);
    });

    testWidgets('an item can be edited', (tester) async {
      final log = await openDraft(tester);

      await tester.tap(find.text('Pub lunch'));
      await tester.settle();
      await tester.enterText(find.widgetWithText(TextField, 'Energy'), '1000');
      await tester.tap(find.text('Save'));
      await tester.settle();

      final change =
          ((log.backend.sentTo('PATCH ${path('')}').single.body!
                          as Json)['items']!
                      as List)
                  .single
              as Json;
      expect(change['op'], 'UPDATE');
      expect((change['entry']! as Json)['description'], 'Pub lunch');
      expect(((change['entry']! as Json)['food']! as Json)['kcal'], 1000);
      expect(find.text('1,450 kcal'), findsOneWidget);
    });

    testWidgets('the proposal can be accepted', (tester) async {
      final log = await openDraft(tester);
      final proposal =
          (log.drafts[draftId]!['proposals']! as List).single as Json;

      await tester.tap(find.text('Accept'));
      await tester.settle();

      expect(log.backend.sentTo('PATCH ${path('')}').single.body, {
        'proposalDecisions': [
          {'id': proposal['id'], 'status': 'ACCEPTED'},
        ],
      });
      expect(find.text('ACCEPTED'), findsOneWidget);
    });

    testWidgets('saving one day saves only that day, with Undo', (
      tester,
    ) async {
      final log = await openDraft(tester);

      await tester.tap(find.widgetWithText(TextButton, 'Save day').first);
      await tester.settle();

      expect(log.backend.sentTo('POST ${path('/commit')}').single.body, {
        'dates': ['2026-11-21'],
      });
      expect(log.entries, hasLength(2));
      expect(find.text('Saved Sat 21 Nov'), findsOneWidget);
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
      expect(find.text('SAVED'), findsOneWidget);
    });

    testWidgets('saving all days commits the draft, and Undo takes it back', (
      tester,
    ) async {
      final log = await openDraft(tester);

      await tester.tap(find.text('Save all days'));
      await tester.settle();

      expect(
        log.backend.sentTo('POST ${path('/commit')}').single.body,
        isEmpty,
      );
      expect(log.entries, hasLength(3));
      expect(find.text('Save all days'), findsNothing);

      await tester.tap(find.widgetWithText(SnackBarAction, 'Undo'));
      await tester.settle();
      expect(log.undone, hasLength(1));
    });

    testWidgets('saving all days shows a bar and what the server is up to '
        '(NFR-UX-11)', (tester) async {
      final log = await openDraft(tester);
      final reply = Completer<void>();
      final commit = log.backend.handlers['POST ${path('/commit')}']!;
      log.backend.slowHandlers['POST ${path('/commit')}'] = (request) async {
        await reply.future;
        return commit(request);
      };
      log.backend.prefixHandlers['GET /api/v1/progress/'] = (_) =>
          FakeBackend.json(200, {
            'stage': 'SAVING_ENTRIES',
            'step': 1,
            'steps': 2,
            'done': 300,
            'total': 1200,
            'detail': null,
            'finished': false,
          });

      await tester.tap(find.text('Save all days'));
      await tester.pump();
      expect(find.byType(TaskProgress), findsOneWidget);
      expect(find.text('Saving your days'), findsOneWidget);

      await tester.pump(RequestFollower.pollEvery);
      await tester.pump();
      expect(find.text('Step 1 of 2 · 300 of 1,200 entries'), findsOneWidget);
      final sent = log.backend.sentTo('POST ${path('/commit')}').single;
      expect(
        log.backend.requests.last.options.path,
        '/api/v1/progress/${sent.options.queryParameters['progress']}',
      );

      reply.complete();
      await tester.settle();
      expect(find.byType(TaskProgress), findsNothing);
      expect(log.entries, hasLength(3));
    });

    testWidgets('a draft can be discarded', (tester) async {
      final log = await openDraft(tester);

      await tester.tap(find.byTooltip('Discard draft'));
      await tester.settle();
      await tester.tap(find.widgetWithText(TextButton, 'Discard draft'));
      await tester.settle();

      expect(log.backend.sentTo('DELETE ${path('')}'), hasLength(1));
      expect(find.byType(DraftsScreen), findsOneWidget);
      expect(find.textContaining('Nothing waiting'), findsOneWidget);
    });
  });
}
