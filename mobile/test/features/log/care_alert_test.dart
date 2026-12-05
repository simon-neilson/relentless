import 'dart:io';

import '../../helpers/api_spec.dart';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/coaching/coach_output_view.dart';
import 'package:relentless/features/log/conversation.dart';
import 'package:relentless/features/log/log_chat.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

const _messages =
    'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';

/// A warning sign in what's typed or said in Log gets a prompt to seek
/// medical care, and Log still records what was said (FR-COACH-09).
void main() {
  group('the ALERT event', () {
    test('carries the prompt to seek care', () {
      final event = CoachEvent.fromJson(
        FakeLogBackend.alert('fainting', careLine: 'Call 000.'),
      );

      expect(event.type, CoachEventType.alert);
      expect(event.alert?.level, MedicalAlertLevel.urgent);
      expect(event.alert?.signs, 'fainting');
      expect(event.alert?.careLine, 'Call 000.');
    });

    test('still shows when this version of the app can\'t read all of it', () {
      final event = CoachEvent.fromJson({
        'type': 'ALERT',
        'alert': {
          // A level added since, and a field in a shape added since.
          'level': 'EMERGENCY',
          'signs': 'chest pain',
          'advice': null,
          'careLine': ['Call 000.'],
        },
      });

      // The safer of the two it knows.
      expect(event.alert?.level, MedicalAlertLevel.urgent);
      expect(event.alert?.signs, 'chest pain');
      expect(event.alert?.advice, isEmpty);
      expect(event.alert?.careLine, isEmpty);
    });
  });

  group('in the chat as it\'s shown', () {
    const alert = MedicalAlert(
      advice: '',
      careLine: '',
      level: MedicalAlertLevel.urgent,
      signs: 'fainting',
    );

    AppliedCard saved(int key, {bool undone = false}) => AppliedCard(
      key,
      CoachApplied(
        kind: 'entries_logged',
        summary: 'Saved',
        changesetId: 'c$key',
        entries: [
          Entry.fromJson(
            apiJson(
              'Entry',
              apiJson('Entry', {
                'id': 'banana',
                'kind': 'FOOD',
                'description': 'Banana',
                'food': {'kcal': 105},
              }),
            ),
          ),
        ],
      ),
      undone: undone,
    );

    test('the prompt follows the message it was for', () {
      final shown = foldProcessed([
        const PersonSaid(0, 'a banana, and I fainted at the gym'),
        const CareAlert(1, alert),
        saved(2),
        const CoachSaid(3, 'Logged the banana.'),
      ]);

      expect(shown, hasLength(2));
      expect((shown[0] as ProcessedEntry).notes, ['Logged the banana.']);
      expect(shown[1], isA<CareAlert>());
    });

    test('the prompt stays when what the message saved is undone', () {
      final shown = foldProcessed([
        const PersonSaid(0, 'a banana, and I fainted at the gym'),
        const CareAlert(1, alert),
        saved(2, undone: true),
        const CoachSaid(3, 'Logged the banana.'),
      ]);

      expect(shown.single, isA<CareAlert>());
    });
  });

  group('a warning sign written in Log (FR-COACH-09)', () {
    const said = 'a banana, and I fainted at the gym this morning';
    const careLine = 'Call 000 or go to the nearest emergency department.';

    testWidgets('gets a prompt to seek care, and is still logged', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        FakeLogBackend.alert('fainting'),
        log.logged([log.food('Banana', kcal: 105)]),
        FakeLogBackend.text('Logged the banana. Fainting needs checking.'),
      ];

      await tester.say(said);

      expect(find.byType(MedicalAlertCard), findsOneWidget);
      expect(find.text('Get medical help'), findsOneWidget);
      expect(find.text('fainting'), findsOneWidget);
      expect(find.text(careLine), findsOneWidget);
      // Log still records what was said.
      expect(find.text(said), findsOneWidget);
      expect(find.text('105 kcal'), findsOneWidget);
      // The prompt comes after the person's words, where the chat ends.
      expect(
        tester.getTopLeft(find.byType(MedicalAlertCard)).dy,
        greaterThan(tester.getTopLeft(find.text(said)).dy),
      );
    });

    testWidgets('is there again when the chat is opened later', (tester) async {
      const eyeLine =
          'Have a painful eye checked by an optometrist or your GP.';
      await openLog(
        tester,
        prepare: (log) => log.messages.addAll([
          {
            'from': 'person',
            'text': 'my right eye really hurts',
            'events': [
              FakeLogBackend.alert(
                'eye pain',
                level: 'SEE_DOCTOR',
                careLine: eyeLine,
              ),
            ],
          },
          {'from': 'coach', 'text': 'Noted. That needs checking.'},
        ]),
      );

      expect(find.text('See a doctor soon'), findsOneWidget);
      expect(find.text('eye pain'), findsOneWidget);
      expect(find.text(eyeLine), findsOneWidget);
      final prompt = tester.getTopLeft(find.byType(MedicalAlertCard)).dy;
      expect(
        prompt,
        greaterThan(
          tester.getTopLeft(find.text('my right eye really hurts')).dy,
        ),
      );
      expect(
        prompt,
        lessThan(
          tester.getTopLeft(find.text('Noted. That needs checking.')).dy,
        ),
      );
    });

    testWidgets('comes before the reply when the turn is streamed', (
      tester,
    ) async {
      final log = await openLog(
        tester,
        overrides: [logStreamingProvider.overrideWithValue(true)],
      );
      log.onMessage = (_, _) => [
        FakeLogBackend.alert('fainting'),
        FakeLogBackend.text('That needs checking.'),
      ];

      await tester.say('I fainted at the gym');

      final prompt = tester.getTopLeft(find.byType(MedicalAlertCard)).dy;
      expect(
        prompt,
        greaterThan(tester.getTopLeft(find.text('I fainted at the gym')).dy),
      );
      expect(
        prompt,
        lessThan(tester.getTopLeft(find.text('That needs checking.')).dy),
      );
    });

    testWidgets('an answer in the person\'s own words is checked too', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        log.question('short_text', 'How did the run feel?'),
      ];
      log.onAnswer = (_) => [
        FakeLogBackend.alert('chest pain'),
        FakeLogBackend.text('That needs checking.'),
      ];
      await tester.say('5 km run');
      expect(find.byType(MedicalAlertCard), findsNothing);

      await tester.enterText(
        find.byType(TextField).first,
        'Chest pain near the end',
      );
      await tester.tap(find.widgetWithText(TextButton, 'Send'));
      await tester.settle();

      expect(find.text('Get medical help'), findsOneWidget);
      expect(find.text('chest pain'), findsOneWidget);
    });

    testWidgets('still shows when the coach has no reply, and goes with it', (
      tester,
    ) async {
      const sorry = "Sorry, that didn't work. Nothing was saved.";
      final log = await openLog(tester);
      log.serveDismiss(FakeLogBackend.conversationId);
      log.onMessage = (_, _) => [
        FakeLogBackend.alert('chest pain'),
        FakeLogBackend.error(sorry),
      ];

      await tester.say('chest pain since lunch');

      expect(find.byType(MedicalAlertCard), findsOneWidget);
      // The message is marked as having got no reply, as any other would be.
      expect(find.text(sorry), findsOneWidget);
      expect(find.text('Try again'), findsOneWidget);

      await tester.tap(find.text('Remove'));
      await tester.settle();

      expect(find.text('chest pain since lunch'), findsNothing);
      expect(find.byType(MedicalAlertCard), findsNothing);
      expect(log.dismissed, [FakeLogBackend.conversationId]);
    });

    testWidgets('shows once when a message that got no reply is sent again', (
      tester,
    ) async {
      final log = await openLog(
        tester,
        prepare: (log) {
          final earlier = log.noReply('chest pain since lunch');
          earlier.first['events'] = [FakeLogBackend.alert('chest pain')];
          log.messages.addAll(earlier);
        },
      );
      // From earlier today, under the message that got no reply.
      expect(find.byType(MedicalAlertCard), findsOneWidget);
      expect(find.text('Try again'), findsOneWidget);
      log.onMessage = (_, _) => [
        FakeLogBackend.alert('chest pain'),
        FakeLogBackend.text('That needs checking now.'),
      ];

      await tester.tap(find.text('Try again'));
      await tester.settle();

      expect(find.text('That needs checking now.'), findsOneWidget);
      expect(find.byType(MedicalAlertCard), findsOneWidget);
    });

    group('in a message that waited on the phone (NFR-UX-06)', () {
      /// Makes sending a message fail as if there were no connection, and
      /// gives back what puts it right.
      void Function() dropMessages(FakeBackend backend) {
        final served = backend.handlers[_messages]!;
        backend.handlers[_messages] = (_) =>
            throw const SocketException('No connection');
        return () => backend.handlers[_messages] = served;
      }

      Future<void> sync(WidgetTester tester) async {
        await tester.tap(find.text('Offline · 1 on phone'));
        await tester.settle();
        await tester.tap(find.text('Sync now'));
        await tester.settle();
      }

      testWidgets('gets its prompt once the message is sent', (tester) async {
        final log = await openLog(tester);
        log.onMessage = (_, _) => [
          FakeLogBackend.alert('fainting'),
          log.logged([log.food('Banana', kcal: 105)]),
        ];
        final reconnect = dropMessages(log.backend);

        await tester.say(said);
        // The list of warning signs is the server's, so nothing shows yet.
        expect(find.byType(MedicalAlertCard), findsNothing);
        reconnect();
        await sync(tester);

        expect(find.byType(MedicalAlertCard), findsOneWidget);
        expect(find.text('105 kcal'), findsOneWidget);
      });

      testWidgets('keeps its prompt when the coach had no reply', (
        tester,
      ) async {
        const sorry = "Sorry, that didn't work. Nothing was saved.";
        final log = await openLog(tester);
        log.onMessage = (_, _) => [
          FakeLogBackend.alert('fainting'),
          FakeLogBackend.error(sorry),
        ];
        final reconnect = dropMessages(log.backend);

        await tester.say(said);
        reconnect();
        await sync(tester);

        expect(find.byType(MedicalAlertCard), findsOneWidget);
        expect(find.text(sorry), findsOneWidget);
        expect(find.text('Try again'), findsOneWidget);
      });
    });
  });
}
