import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/coaching/coach_output_view.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/log_screen.dart';
import 'package:relentless/features/settings/settings_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import '../coaching/coach_fixtures.dart';
import 'log_test_helpers.dart';

void main() {
  const messages =
      'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';
  const answers =
      'POST /api/v1/conversations/${FakeLogBackend.conversationId}/answers';

  group('the Log tab (§7.4 Log)', () {
    testWidgets('opens today\'s chat, with a welcome when it\'s empty', (
      tester,
    ) async {
      final log = await openLog(tester);

      expect(find.byType(LogScreen), findsOneWidget);
      expect(log.backend.sentTo('POST /api/v1/conversations'), hasLength(1));
      expect(log.backend.sentTo('POST /api/v1/conversations').single.body, {
        'task': 'assistant',
      });
      expect(find.textContaining('two flat whites'), findsOneWidget);
      expect(find.text('Today'), findsWidgets);
    });

    testWidgets('shows what was said earlier today', (tester) async {
      await openLog(
        tester,
        prepare: (log) => log.messages.addAll([
          {'from': 'person', 'text': 'a banana'},
          {'from': 'coach', 'text': 'Logged a banana.'},
        ]),
      );

      expect(find.text('a banana'), findsOneWidget);
      expect(find.text('Logged a banana.'), findsOneWidget);
    });

    testWidgets('a message comes back as a confirmation card and a reply', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (text, screen) => [
        log.logged([
          log.food('Flat white', kcal: 120, time: '09:10:00'),
          log.food('Banana', kcal: 105, provenance: 'PRECISE'),
        ], summary: 'Logged 2 things at 9:10 am'),
        FakeLogBackend.text('Two down. Nice start.'),
      ];

      await tester.say('flat white and a banana');

      final sent = log.backend.sentTo(messages).single.body! as Json;
      expect(sent['text'], 'flat white and a banana');
      // The day being logged goes with it (FR-NLI-04).
      expect(sent['screen'], {'screen': 'log', 'date': '2026-11-29'});

      expect(find.text('flat white and a banana'), findsOneWidget);
      expect(find.text('Logged 2 things at 9:10 am'), findsWidgets);
      expect(find.text('Flat white'), findsOneWidget);
      expect(find.text('120 kcal'), findsOneWidget);
      expect(find.text('9:10 am'), findsOneWidget);
      expect(find.text('Estimated'), findsOneWidget);
      expect(find.text('Precise'), findsOneWidget);
      expect(find.text('Two down. Nice start.'), findsOneWidget);
      // The toast offers Undo too (FR-HIST-02).
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
    });

    testWidgets('Undo on the card undoes the change', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final changeset = log.changesets.keys.single;

      await tester.tap(find.bySemanticsLabel('Undo').first);
      await tester.settle();

      expect(
        log.backend.sentTo('POST /api/v1/changesets/$changeset/undo'),
        hasLength(1),
      );
      expect(log.undone, {changeset});
      expect(find.text('UNDONE'), findsOneWidget);
      expect(find.text('Flat white'), findsNothing);
    });

    testWidgets('Undo on the toast undoes the change', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');

      await tester.tap(find.widgetWithText(SnackBarAction, 'Undo'));
      await tester.settle();

      expect(log.undone, hasLength(1));
    });

    testWidgets('undo that meets later changes asks whether to keep them', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final changeset = log.changesets.keys.single;
      log.conflicted.add(changeset);

      await tester.tap(find.bySemanticsLabel('Undo').first);
      await tester.settle();

      expect(find.text('Keep later changes?'), findsOneWidget);
      expect(find.textContaining('Flat white'), findsWidgets);
      await tester.tap(find.text('Keep them'));
      await tester.settle();

      final sent = log.backend.sentTo(
        'POST /api/v1/changesets/$changeset/undo',
      );
      expect(sent, hasLength(2));
      expect(sent.last.body, {'conflictMode': 'KEEP_LATER'});
      expect(log.undone, {changeset});
    });

    testWidgets('a question is answered with a quick-answer pill', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.question(
          'single_choice',
          'What size was the flat white?',
          options: [('small', 'Small'), ('regular', 'Regular')],
          why: 'Size changes the milk a lot',
        ),
      ];
      log.onAnswer = (answer) => [
        log.logged([log.food('Regular flat white', kcal: 120)]),
        FakeLogBackend.text('Got it.'),
      ];
      await tester.say('flat white');

      expect(find.text('What size was the flat white?'), findsOneWidget);
      expect(find.text('Size changes the milk a lot'), findsOneWidget);
      await tester.tap(find.text('Regular'));
      await tester.settle();

      final sent = log.backend.sentTo(answers).single.body! as Json;
      expect(sent['value'], 'regular');
      expect(sent.containsKey('skipped'), isFalse);
      expect(find.text('Got it.'), findsOneWidget);
      // Answered, so its controls have gone.
      expect(find.text('Small'), findsNothing);
    });

    testWidgets('a number question takes its unit, and can be skipped', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.question('number', 'How much rice?', unit: 'g', min: 1, max: 2000),
      ];
      await tester.say('rice');

      expect(find.text('g'), findsOneWidget);
      await tester.enterText(find.byType(TextField).first, '5000');
      await tester.tap(find.widgetWithText(TextButton, 'Send'));
      await tester.pump();
      expect(find.text('At most 2,000'), findsOneWidget);
      expect(log.backend.sentTo(answers), isEmpty);

      await tester.tap(find.text('Skip'));
      await tester.settle();
      expect(log.backend.sentTo(answers).single.body, {
        'toolUseId': isA<String>(),
        'skipped': true,
      });
      expect(find.text('Skipped'), findsOneWidget);
    });

    testWidgets('a number answer is sent as a number', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.question('number', 'How much rice?', unit: 'g'),
      ];
      await tester.say('rice');

      await tester.enterText(find.byType(TextField).first, '180');
      await tester.tap(find.widgetWithText(TextButton, 'Send'));
      await tester.settle();

      expect((log.backend.sentTo(answers).single.body! as Json)['value'], 180);
      expect(find.text('180 g'), findsOneWidget);
    });

    testWidgets('yes or no is answered with true or false', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [log.question('yes_no', 'Was it fried?')];
      await tester.say('chips');

      await tester.tap(find.text('No'));
      await tester.settle();

      expect(
        (log.backend.sentTo(answers).single.body! as Json)['value'],
        false,
      );
    });

    testWidgets('a confirmation shows what will change, then confirms', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.confirm(
          'Put Sat 28 Nov back as it was at 9:00 am?',
          why: '2 changes',
          preview: {
            'changes': [
              {'action': 'DELETED', 'description': 'Beer'},
              {'action': 'RESTORED', 'description': 'Salad'},
            ],
          },
        ),
      ];
      log.onAnswer = (_) => [FakeLogBackend.text('Done, yesterday is back.')];
      await tester.say('put yesterday back how it was this morning');

      expect(find.text('Remove Beer'), findsOneWidget);
      expect(find.text('Restore Salad'), findsOneWidget);
      await tester.tap(find.text('Confirm'));
      await tester.settle();

      final sent = log.backend.sentTo(answers).single.body! as Json;
      expect(sent['confirmed'], true);
      expect(find.text('Done, yesterday is back.'), findsOneWidget);
    });

    testWidgets('a confirmation can be cancelled', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.confirm('Change undo.seconds?', preview: {'undo.seconds': 20}),
      ];
      await tester.say('give me 20 seconds to undo');

      expect(find.text('undo.seconds: 20'), findsOneWidget);
      await tester.tap(find.text('Cancel'));
      await tester.settle();

      expect(
        (log.backend.sentTo(answers).single.body! as Json)['confirmed'],
        false,
      );
    });

    testWidgets('a favourite logs with one tap and no AI call', (tester) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.addFoodChip('Usual porridge', kcal: 350),
      );

      await tester.tap(find.text('Usual porridge'));
      await tester.settle();

      final logged = log.backend.requests.where(
        (request) => request.key.endsWith('/log'),
      );
      expect(logged.single.body, {'occurredOn': '2026-11-29'});
      expect(log.backend.sentTo(messages), isEmpty);
      expect(find.text('Logged Usual porridge'), findsWidgets);
      expect(find.text('350 kcal'), findsOneWidget);
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
    });

    testWidgets('the date chip back-dates what you log', (tester) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.addFoodChip('Usual porridge'),
      );

      await tester.tap(
        find.bySemanticsLabel('Logging to Today. Change the day'),
      );
      await tester.settle();
      await tester.tap(find.text('Log to another day'));
      await tester.settle();
      await tester.tap(find.text('28'));
      await tester.tap(find.text('OK'));
      await tester.settle();

      expect(find.text('Yesterday'), findsOneWidget);
      await tester.say('a pie');
      expect((log.backend.sentTo(messages).single.body! as Json)['screen'], {
        'screen': 'log',
        'date': '2026-11-28',
      });

      await tester.tap(find.text('Usual porridge'));
      await tester.settle();
      final logged = log.backend.requests.where(
        (request) => request.key.endsWith('/log'),
      );
      expect(logged.single.body, {'occurredOn': '2026-11-28'});
    });

    testWidgets('an entry on a card can be edited', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final id = log.entries.keys.single;

      await tester.tap(find.text('Flat white'));
      await tester.settle();
      expect(find.text('Edit entry'), findsOneWidget);
      await tester.enterText(find.widgetWithText(TextField, 'Energy'), '150');
      await tester.tap(find.text('Save'));
      await tester.settle();

      expect(log.backend.sentTo('PATCH /api/v1/entries/$id').single.body, {
        'food': {'kcal': 150},
      });
      expect(find.text('150 kcal'), findsOneWidget);
      expect(find.text('Entry saved'), findsOneWidget);
    });

    testWidgets('an entry on a card can be deleted', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final id = log.entries.keys.single;

      await tester.tap(find.text('Flat white'));
      await tester.settle();
      await tester.tap(find.text('Delete entry'));
      await tester.settle();

      expect(log.backend.sentTo('DELETE /api/v1/entries/$id'), hasLength(1));
      expect(find.text('Entry deleted'), findsOneWidget);
      expect(find.text('120 kcal'), findsNothing);
    });

    testWidgets('a hand-off and an error show in words', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        FakeLogBackend.handoff('ask', 'how is my waist trending?'),
        FakeLogBackend.error("Sorry, that didn't work. Nothing was saved."),
      ];
      await tester.say('how is my waist trending?');

      expect(find.text('Passing this on…'), findsOneWidget);
      expect(
        find.text("Sorry, that didn't work. Nothing was saved."),
        findsOneWidget,
      );
    });

    testWidgets(
      'after a log, the coach reacts in a line or two (FR-COACH-02)',
      (tester) async {
        final log = await openLog(tester);
        log.backend.handlers['POST /api/v1/coach/feedback'] = (_) =>
            FakeBackend.json(
              200,
              coachOutput(
                task: 'post_log_feedback',
                body: 'Protein is off to a good start.',
              ),
            );
        log.onMessage = (_, _) => [
          log.logged([
            log.food('Banana', kcal: 105),
          ], summary: 'Logged a banana at 9:10 am'),
          FakeLogBackend.text('Banana logged.'),
        ];

        await tester.say('a banana');

        expect(log.backend.sentTo('POST /api/v1/coach/feedback').single.body, {
          'logged': 'Logged a banana at 9:10 am',
        });
        expect(
          find.text('Protein is off to a good start.', findRichText: true),
          findsOneWidget,
        );
      },
    );

    testWidgets('with nothing to say, or feedback off, no reaction shows', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.backend.handlers['POST /api/v1/coach/feedback'] = (_) =>
          ResponseBody.fromString('', 204);
      log.onMessage = (_, _) => [
        log.logged([log.food('Banana', kcal: 105)], summary: 'Logged a banana'),
        FakeLogBackend.text('Banana logged.'),
      ];

      await tester.say('a banana');

      expect(log.backend.sentTo('POST /api/v1/coach/feedback'), hasLength(1));
      expect(find.text('Banana logged.'), findsOneWidget);
      expect(find.byType(CoachOutputView), findsNothing);
    });

    testWidgets('a settings change from the coach reschedules reminders', (
      tester,
    ) async {
      final log = await openLog(tester);
      final before = log.backend.sentTo('GET /api/v1/settings').length;
      log.onMessage = (_, _) => [
        {
          'type': 'APPLIED',
          'applied': {
            'kind': 'settings_changed',
            'summary': 'Changed reminders.evening.minuteOfDay',
            'changesetId': null,
            'detail': {'reminders.evening.minuteOfDay': 1230},
          },
        },
        FakeLogBackend.text('The evening reminder is at 8:30 pm now.'),
      ];

      await tester.say('move my evening reminder to 8:30');

      expect(
        log.backend.sentTo('GET /api/v1/settings').length,
        greaterThan(before),
      );
      expect(log.backend.sentTo('POST /api/v1/coach/feedback'), isEmpty);
    });

    testWidgets('the coach can open a screen', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [FakeLogBackend.navigate('settings')];
      await tester.say('open settings');

      expect(find.byType(SettingsScreen), findsOneWidget);
    });

    testWidgets('a screen the app hasn\'t got is ignored', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        FakeLogBackend.navigate('meal_planner'),
        FakeLogBackend.text('Here it is.'),
      ];
      await tester.say('plan my meals');

      expect(find.byType(LogScreen), findsOneWidget);
      expect(find.text('Here it is.'), findsOneWidget);
    });

    testWidgets('after a turn with no reply, the chat carries on in the new '
        'conversation', (tester) async {
      const next = 'c0000000-0000-4000-8000-000000000002';
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        {'type': 'STATUS', 'text': 'continued', 'conversationId': next},
        FakeLogBackend.text('Picking up where we were.'),
      ];
      await tester.say('flat white');
      log.backend.handlers['POST /api/v1/conversations/$next/messages'] = (_) =>
          FakeBackend.json(200, {
            'conversationId': next,
            'status': 'ACTIVE',
            'events': [FakeLogBackend.text('Logged a banana.')],
          });

      await tester.say('and a banana');

      expect(log.backend.sentTo(messages), hasLength(1));
      expect(
        log.backend.sentTo('POST /api/v1/conversations/$next/messages'),
        hasLength(1),
      );
      expect(find.text('Logged a banana.'), findsOneWidget);
    });

    testWidgets('a message that fails can be sent again', (tester) async {
      final log = await openLog(tester);
      log.backend.handlers.remove(messages);

      await tester.say('flat white');
      expect(find.text('Try again'), findsOneWidget);

      log.backend.handlers[messages] = (_) => FakeBackend.json(200, {
        'conversationId': FakeLogBackend.conversationId,
        'status': 'ACTIVE',
        'events': [FakeLogBackend.text('Logged.')],
      });
      await tester.tap(find.text('Try again'));
      await tester.settle();

      expect(find.text('Logged.'), findsOneWidget);
      expect(find.text('flat white'), findsOneWidget);
    });
  });
}
