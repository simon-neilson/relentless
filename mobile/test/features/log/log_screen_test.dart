import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coaching/ask_screen.dart';
import 'package:relentless/features/log/log_screen.dart';
import 'package:relentless/features/log/chat_widgets.dart';
import 'package:relentless/features/log/favourites.dart';
import 'package:relentless/features/profile/profile_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

void main() {
  const messages =
      'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';
  const answers =
      'POST /api/v1/conversations/${FakeLogBackend.conversationId}/answers';

  group('the Log tab (§7.4 Log)', () {
    testWidgets('the toast after a save never covers the composer', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (text, screen) => [
        log.logged([log.food('Latte', kcal: 150)], summary: 'Logged a latte'),
      ];

      await tester.say('1 latte');

      // The toast itself, inside the snackbar's margin.
      final toast = tester.getRect(
        find
            .descendant(
              of: find.byType(SnackBar),
              matching: find.byType(Material),
            )
            .first,
      );
      final input = tester.getRect(find.byType(TextField).last);
      expect(toast.bottom, lessThanOrEqualTo(input.top));
      // Nor the newest message, by the composer.
      final said = tester.getRect(find.text('1 latte').last);
      expect(toast.bottom, lessThanOrEqualTo(said.top));
    });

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

    testWidgets('says when a message earlier today got no reply', (
      tester,
    ) async {
      const note = "This one didn't get a reply, so nothing from it was saved.";
      await openLog(
        tester,
        prepare: (log) => log.messages.addAll(log.noReply('1 latte')),
      );

      expect(find.text('1 latte'), findsOneWidget);
      // Said once, under the message, with Remove and Try again.
      expect(find.text(note), findsOneWidget);
      expect(find.text('Remove'), findsOneWidget);
      expect(find.text('Try again'), findsOneWidget);
    });

    testWidgets('a message that got no reply can be removed for good', (
      tester,
    ) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.messages.addAll(log.noReply('1 latte')),
      );

      await tester.tap(find.text('Remove'));
      await tester.settle();

      expect(find.text('1 latte'), findsNothing);
      expect(log.dismissed, [FakeLogBackend.conversationId]);
    });

    testWidgets('a message that got no reply can be sent again', (
      tester,
    ) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.messages.addAll(log.noReply('1 latte')),
      );
      log.onMessage = (_, _) => [
        log.logged([log.food('Latte', kcal: 150)]),
      ];

      await tester.tap(find.text('Try again'));
      await tester.settle();

      expect(log.dismissed, [FakeLogBackend.conversationId]);
      expect(
        (log.backend.sentTo(messages).single.body! as Json)['text'],
        '1 latte',
      );
      expect(find.text('Try again'), findsNothing);
      expect(find.text('150 kcal'), findsOneWidget);
    });

    testWidgets('a photo that got no reply can be removed, not resent', (
      tester,
    ) async {
      await openLog(
        tester,
        prepare: (log) => log.messages.addAll(
          log.noReply('1 photo', conversation: 'p-1', task: 'photo'),
        ),
      );

      expect(find.text('Remove'), findsOneWidget);
      expect(find.text('Try again'), findsNothing);
    });

    testWidgets('every failed message can be cleared at once', (tester) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.messages.addAll([
          ...log.noReply('1 latte', conversation: 'a-1'),
          ...log.noReply('1 photo', conversation: 'p-1', task: 'photo'),
          {'from': 'person', 'text': 'a banana'},
          {'from': 'coach', 'text': 'Logged a banana.'},
        ]),
      );

      await tester.tap(find.byTooltip('More'));
      await tester.settle();
      await tester.tap(find.text('Clear 2 failed messages'));
      await tester.settle();

      expect(find.text('1 latte'), findsNothing);
      expect(find.text('1 photo'), findsNothing);
      expect(find.text('a banana'), findsOneWidget);
      expect(log.dismissed, unorderedEquals(['a-1', 'p-1']));
    });

    testWidgets('a turn that ends in an error marks the message failed', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.serveDismiss(FakeLogBackend.conversationId);
      log.onMessage = (_, _) => [
        FakeLogBackend.error("Sorry, that didn't work. Nothing was saved."),
      ];

      await tester.say('1 latte');

      expect(
        find.text("Sorry, that didn't work. Nothing was saved."),
        findsOneWidget,
      );
      await tester.tap(find.text('Remove'));
      await tester.settle();
      expect(find.text('1 latte'), findsNothing);
      expect(log.dismissed, [FakeLogBackend.conversationId]);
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

      // One processed message: the person's words, marked up with what was
      // saved. The entries and the coach's reply are folded inside it.
      expect(find.text('flat white and a banana'), findsOneWidget);
      expect(find.text('225 kcal'), findsOneWidget);
      expect(find.text('Flat white'), findsNothing);
      expect(find.text('Two down. Nice start.'), findsNothing);
      // The toast says what was saved, with Undo (FR-HIST-02).
      expect(find.text('Logged 2 things at 9:10 am'), findsOneWidget);
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);

      await tester.openProcessed('flat white and a banana');

      expect(find.text('Two down. Nice start.'), findsOneWidget);
      expect(find.text('Flat white'), findsOneWidget);
      expect(find.text('120 kcal'), findsOneWidget);
      expect(find.text('9:10 am'), findsOneWidget);
      expect(find.text('Estimated'), findsOneWidget);
      expect(find.text('Precise'), findsOneWidget);
      expect(find.bySemanticsLabel('Edit'), findsOneWidget);
      expect(find.bySemanticsLabel('Delete'), findsOneWidget);
      expect(find.bySemanticsLabel('Undo'), findsWidgets);

      // Tapping it again folds it away.
      await tester.openProcessed('flat white and a banana');
      expect(find.text('Two down. Nice start.'), findsNothing);
    });

    testWidgets('the macros sum up under the message', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([
          log.food('Latte', kcal: 150, protein: 8, carbs: 12, fat: 8),
          log.food('Banana', kcal: 105, protein: 1.3, carbs: 27, fat: 0.4),
        ]),
        FakeLogBackend.text('I logged a latte and a banana.'),
      ];

      await tester.say('a latte and a banana');

      expect(find.text('255 kcal · P 9 g · C 39 g · F 8 g'), findsOneWidget);
      expect(find.text('I logged a latte and a banana.'), findsNothing);
    });

    testWidgets('the coach\'s words stay in the chat when it asks something', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Muffin', kcal: 380)]),
        FakeLogBackend.text('Logged the muffin. What size was the latte?'),
        log.question('single_choice', 'Latte size?', options: [('s', 'Small')]),
      ];

      await tester.say('a muffin and a latte');

      expect(find.text('380 kcal'), findsOneWidget);
      expect(
        find.text('Logged the muffin. What size was the latte?'),
        findsOneWidget,
      );
      expect(find.text('Latte size?'), findsOneWidget);
    });

    testWidgets('earlier messages come back processed, as they are now', (
      tester,
    ) async {
      late Json latte;
      late Json chips;
      await openLog(
        tester,
        prepare: (log) {
          latte = log.food('Latte', kcal: 150, protein: 8, carbs: 12, fat: 8);
          chips = log.food('Chips, 80g', kcal: 430);
          log.messages.addAll([
            {'from': 'person', 'text': '1 latte'},
            {
              'from': 'coach',
              'text': 'I logged a medium latte.',
              // As saved then, not as it is now.
              'events': [
                jsonDecode(jsonEncode(log.logged([latte]))),
              ],
            },
            {'from': 'person', 'text': '1 photo: 80g'},
            {
              'from': 'coach',
              'text': 'I logged 80g of chips.',
              'events': [
                jsonDecode(jsonEncode(log.logged([chips]))),
              ],
            },
          ]);
          // Changed and deleted since, somewhere else.
          (latte['food']! as Json)['kcal'] = 180;
          chips['deleted'] = true;
        },
      );

      expect(find.text('1 latte'), findsOneWidget);
      expect(find.text('180 kcal · P 8 g · C 12 g · F 8 g'), findsOneWidget);
      expect(find.text('I logged a medium latte.'), findsNothing);
      // Deleted since, so the message goes with it.
      expect(find.text('1 photo: 80g'), findsNothing);
      expect(find.text('Deleted'), findsNothing);
      expect(find.text('I logged 80g of chips.'), findsNothing);
    });

    testWidgets('Undo on the card undoes the change', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final changeset = log.changesets.keys.single;

      await tester.openProcessed('flat white');
      await tester.tap(find.bySemanticsLabel('Undo').first);
      await tester.settle();

      expect(
        log.backend.sentTo('POST /api/v1/changesets/$changeset/undo'),
        hasLength(1),
      );
      expect(log.undone, {changeset});
      // Nothing it saved is left, so the message goes from the chat.
      expect(find.text('flat white'), findsNothing);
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

      await tester.openProcessed('flat white');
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
      // The answer is processed, with the reply folded inside it.
      expect(find.text('120 kcal'), findsOneWidget);
      expect(find.text('Got it.'), findsNothing);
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

    testWidgets('a measurement logged often has a chip that asks for the '
        'number, starting from the last, and logs it with no AI call', (
      tester,
    ) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.addMeasurementChip('waist', 'Waist', 'cm', 90.5),
      );

      await tester.tap(find.text('Waist'));
      await tester.settle();
      final field = find.byKey(const ValueKey('measurementValue'));
      expect(tester.widget<TextField>(field).controller!.text, '90.5');

      await tester.enterText(field, '90.1');
      await tester.tap(find.text('Save'));
      await tester.settle();

      final sent =
          log.backend.requests
                  .where((request) => request.key == 'POST /api/v1/entries')
                  .single
                  .body!
              as Json;
      final entry = (sent['entries']! as List).single as Json;
      expect(entry['kind'], 'MEASUREMENT');
      expect(entry['measurement'], containsPair('typeKey', 'waist'));
      expect(entry['measurement'], containsPair('value', 90.1));
      expect(entry['measurement'], containsPair('unit', 'cm'));
      expect(log.backend.sentTo(messages), isEmpty);
    });

    testWidgets('a tap on a food logs one serve with no question and no AI '
        'call, and each tap adds one more (D76)', (tester) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.addFoodChip('Usual porridge', kcal: 350),
      );

      await tester.tap(find.text('Usual porridge'));
      await tester.settle();

      Iterable<Object?> taps() => log.backend.requests
          .where((request) => request.key.endsWith('/tap'))
          .map((request) => request.body);
      expect(taps().single, {'occurredOn': '2026-11-29'});
      expect(log.backend.sentTo(messages), isEmpty);
      expect(find.text('Logged Usual porridge'), findsWidgets);
      expect(find.text('350 kcal'), findsOneWidget);
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
      expect(find.byKey(const ValueKey('favouriteCount')), findsOneWidget);
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('favouriteCount')),
          matching: find.text('1 today'),
        ),
        findsOneWidget,
      );

      await tester.tap(find.widgetWithText(ActionChip, 'Usual porridge'));
      await tester.settle();
      expect(taps(), hasLength(2));
      expect(log.entries, hasLength(1));
      expect(find.text('Logged 2 × Usual porridge'), findsWidgets);
      // One entry, so one card: the second tap's takes the first's place.
      expect(find.byType(AppliedCardView), findsOneWidget);
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('favouriteCount')),
          matching: find.text('2 today'),
        ),
        findsOneWidget,
      );

      // The count shows for a few seconds after a tap, then the chip is just
      // its name again.
      await tester.pump(FavouritesRow.countShownFor);
      await tester.settle();
      expect(find.byKey(const ValueKey('favouriteCount')), findsNothing);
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
      await tester.tap(find.text('Log to a different day'));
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

      await tester.tap(find.widgetWithText(ActionChip, 'Usual porridge'));
      await tester.settle();
      final logged = log.backend.requests.where(
        (request) => request.key.endsWith('/tap'),
      );
      expect(logged.single.body, {'occurredOn': '2026-11-28'});
    });

    testWidgets('a long press sets how many with fewer and more (D76)', (
      tester,
    ) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.addFoodChip(
          'Test bun',
          basis: 'PER_PIECE',
          servingNote: '1 large',
        ),
      );

      await tester.longPress(find.widgetWithText(ActionChip, 'Test bun'));
      await tester.settle();
      expect(find.text('Test bun today'), findsOneWidget);
      expect(find.byKey(const ValueKey('foodAmountIn')), findsNothing);
      await tester.tap(find.byKey(const ValueKey('foodAmountMore')));
      await tester.tap(find.byKey(const ValueKey('foodAmountMore')));
      await tester.tap(find.byKey(const ValueKey('foodAmountFewer')));
      await tester.pump();
      await tester.tap(find.text('Save'));
      await tester.settle();

      final set = log.backend.requests.where(
        (request) =>
            request.key.startsWith('PUT ') && request.key.endsWith('/day'),
      );
      expect((set.single.body! as Json)['quantity'], 2);
      expect(find.text('Logged 2 × Test bun'), findsWidgets);
    });

    testWidgets('a drink with a serve is set in serves or in millilitres, and '
        "today's can be deleted (D76)", (tester) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.addFoodChip(
          'Test drink',
          basis: 'PER_100ML',
          servingNote: '1 cup',
          serveSize: 250,
        ),
      );

      await tester.tap(find.widgetWithText(ActionChip, 'Test drink'));
      await tester.settle();
      expect(find.text('Logged Test drink'), findsWidgets);

      await tester.longPress(find.widgetWithText(ActionChip, 'Test drink'));
      await tester.settle();
      expect(find.text('Test drink today'), findsOneWidget);
      await tester.tap(find.text('ml'));
      await tester.settle();
      await tester.enterText(find.byKey(const ValueKey('foodAmount')), '500');
      await tester.pump();
      await tester.tap(find.text('Save'));
      await tester.settle();
      final set = log.backend.requests.where(
        (request) =>
            request.key.startsWith('PUT ') && request.key.endsWith('/day'),
      );
      expect(set.last.body, {
        'occurredOn': '2026-11-29',
        'quantity': 500,
        'unit': 'ml',
      });
      expect(log.entries, hasLength(1));

      await tester.longPress(find.widgetWithText(ActionChip, 'Test drink'));
      await tester.settle();
      await tester.tap(find.text("Delete today's Test drink"));
      await tester.settle();
      expect(
        log.backend.requests.where(
          (request) => request.key.startsWith('DELETE /api/v1/entries/'),
        ),
        hasLength(1),
      );
      expect(find.text('Deleted Test drink'), findsWidgets);
    });

    testWidgets('an entry on a card can be edited', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final id = log.entries.keys.single;

      await tester.openProcessed('flat white');
      await tester.tap(find.bySemanticsLabel('Edit'));
      await tester.settle();
      expect(find.text('Edit entry'), findsOneWidget);
      await tester.enterText(find.widgetWithText(TextField, 'Energy'), '150');
      await tester.tap(find.text('Save'));
      await tester.settle();

      // With the version it was made from (FR-SYNC-05).
      expect(log.backend.sentTo('PATCH /api/v1/entries/$id').single.body, {
        'food': {'kcal': 150},
        'expectedVersion': 0,
      });
      // In the summary line and on the entry.
      expect(find.text('150 kcal'), findsNWidgets(2));
      expect(find.text('Entry saved'), findsOneWidget);
    });

    testWidgets('an edit to an entry changed on another device is refused', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final id = log.entries.keys.single;

      await tester.openProcessed('flat white');
      await tester.tap(find.bySemanticsLabel('Edit'));
      await tester.settle();
      // Meanwhile the web changes it.
      log.entries[id]!['version'] = 1;
      await tester.enterText(find.widgetWithText(TextField, 'Energy'), '150');
      await tester.tap(find.text('Save'));
      await tester.settle();

      expect(
        find.text(
          "Changed on another device, so that change wasn't saved. "
          "This shows what's saved now.",
        ),
        findsOneWidget,
      );
      expect((log.entries[id]!['food']! as Map)['kcal'], 120);
      expect(find.text('Entry saved'), findsNothing);
    });

    testWidgets('a food on a card can be saved to my foods', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final id = log.entries.keys.single;
      log.backend.handlers['POST /api/v1/library/foods/from-entry/$id'] = (_) =>
          FakeBackend.json(200, {
            'food': {
              'id': 'f1',
              'name': 'Flat white',
              'basis': 'PER_PIECE',
              'kcal': 120,
            },
            'created': true,
            'linked': 2,
          });

      await tester.openProcessed('flat white');
      await tester.tap(find.bySemanticsLabel('Edit'));
      await tester.settle();
      final save = find.text('Save to my foods');
      await tester.ensureVisible(save);
      await tester.tap(save);
      await tester.settle();

      expect(
        log.backend.sentTo('POST /api/v1/library/foods/from-entry/$id'),
        hasLength(1),
      );
      expect(
        find.text(
          'Saved to your foods as Flat white, per piece. '
          '2 entries of it are linked.',
        ),
        findsOneWidget,
      );
    });

    testWidgets('an entry of several is picked to edit', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([
          log.food('Flat white', kcal: 120),
          log.food('Banana', kcal: 105),
        ]),
      ];
      await tester.say('flat white and a banana');

      await tester.openProcessed('flat white and a banana');
      await tester.tap(find.bySemanticsLabel('Edit'));
      await tester.settle();
      expect(find.text('Which one?'), findsOneWidget);
      await tester.tap(find.text('Banana').last);
      await tester.settle();

      expect(find.text('Edit entry'), findsOneWidget);
      expect(find.widgetWithText(TextField, 'Banana'), findsOneWidget);
    });

    testWidgets('an entry on a card can be deleted', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
      ];
      await tester.say('flat white');
      final id = log.entries.keys.single;

      await tester.openProcessed('flat white');
      await tester.tap(find.text('Flat white'));
      await tester.settle();
      await tester.tap(find.text('Delete entry'));
      await tester.settle();

      expect(log.backend.sentTo('DELETE /api/v1/entries/$id'), hasLength(1));
      expect(find.text('Entry deleted'), findsOneWidget);
      expect(find.text('120 kcal'), findsNothing);
      // Nothing it saved is left, so the message goes from the chat.
      expect(find.text('flat white'), findsNothing);
      expect(find.text('Deleted'), findsNothing);

      // Undo on the toast brings it back.
      await tester.tap(find.widgetWithText(SnackBarAction, 'Undo'));
      await tester.settle();
      expect(log.undone, hasLength(1));
      expect(find.text('flat white'), findsOneWidget);
      expect(find.text('120 kcal'), findsOneWidget);
    });

    testWidgets('Delete removes everything a message saved, with Undo', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.logged([
          log.food('Flat white', kcal: 120),
          log.food('Banana', kcal: 105),
        ]),
      ];
      await tester.say('flat white and a banana');
      final ids = log.entries.keys.toList();

      await tester.openProcessed('flat white and a banana');
      await tester.tap(find.bySemanticsLabel('Delete'));
      await tester.settle();
      expect(find.text('Delete these 2 entries?'), findsOneWidget);
      await tester.tap(find.widgetWithText(TextButton, 'Delete'));
      await tester.settle();

      for (final id in ids) {
        expect(log.backend.sentTo('DELETE /api/v1/entries/$id'), hasLength(1));
      }
      expect(find.text('2 entries deleted'), findsOneWidget);
      expect(find.text('flat white and a banana'), findsNothing);
      expect(find.text('Deleted'), findsNothing);

      await tester.tap(find.widgetWithText(SnackBarAction, 'Undo'));
      await tester.settle();

      // Both deletes are undone, so the message shows what it saved again.
      expect(log.undone, hasLength(2));
      expect(find.text('225 kcal'), findsOneWidget);
    });

    testWidgets('a hand-off and an error show in words', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        FakeLogBackend.handoff('ask', 'how is my waist trending?'),
        FakeLogBackend.error("Sorry, that didn't work. Nothing was saved."),
      ];
      await tester.say('how is my waist trending?');

      // Log records, Coach answers (FR-NLI-10).
      expect(
        find.textContaining('That sounds like a question for your coach'),
        findsOneWidget,
      );
      expect(find.text('Ask your coach'), findsOneWidget);
      expect(
        find.text("Sorry, that didn't work. Nothing was saved."),
        findsOneWidget,
      );
    });

    testWidgets('a question said in Log opens Coach with it', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        FakeLogBackend.handoff('ask', 'how is my waist trending?'),
      ];
      await tester.say('how is my waist trending?');
      await tester.tapText('Ask your coach');

      expect(find.byType(AskScreen), findsOneWidget);
      expect(log.backend.sentTo('POST /api/v1/coach/questions').single.body, {
        'question': 'how is my waist trending?',
        'followUpOf': null,
      });
    });

    testWidgets('the coach can open a screen', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [FakeLogBackend.navigate('settings')];
      await tester.say('open settings');

      expect(find.byType(ProfileScreen), findsOneWidget);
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

    testWidgets('a turn with no reply in a new conversation is removed from '
        'that one', (tester) async {
      const next = 'c0000000-0000-4000-8000-000000000002';
      final log = await openLog(tester);
      log.serveDismiss(FakeLogBackend.conversationId);
      log.serveDismiss(next);
      log.onMessage = (_, _) => [
        {'type': 'STATUS', 'text': 'continued', 'conversationId': next},
        FakeLogBackend.error('Sorry, something went wrong.'),
      ];
      await tester.say('flat white');
      expect(find.text('Try again'), findsOneWidget);

      await tester.tap(find.text('Remove'));
      await tester.settle();

      expect(find.text('flat white'), findsNothing);
      expect(log.dismissed, [next]);
    });

    testWidgets('sending the same words again takes away the copy that got '
        'no reply', (tester) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.messages.addAll(log.noReply('1 latte')),
      );
      log.onMessage = (_, _) => [
        log.logged([log.food('Latte', kcal: 150)]),
      ];

      await tester.say('1 latte');

      expect(log.dismissed, [FakeLogBackend.conversationId]);
      expect(find.text('Try again'), findsNothing);
      expect(find.text('150 kcal'), findsOneWidget);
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
