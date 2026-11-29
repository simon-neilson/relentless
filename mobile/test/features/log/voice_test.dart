import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import '../../helpers/fake_speech.dart';
import 'log_test_helpers.dart';

void main() {
  const messages =
      'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';

  /// Serves the voice settings as `GET /settings` would.
  void voiceSettings(FakeLogBackend log, {bool autoSend = true, int? pauseMs}) {
    log.backend.handlers['GET /api/v1/settings'] = (_) =>
        FakeBackend.json(200, {
          'version': 1,
          'settings': [
            {'key': 'voice.autoSend', 'value': autoSend},
            if (pauseMs != null) {'key': 'voice.pauseMs', 'value': pauseMs},
          ],
        });
  }

  group('voice (FR-NLI-07)', () {
    testWidgets('tap to talk shows the words as they come, then sends them', (
      tester,
    ) async {
      final speech = FakeSpeechRecogniser();
      final log = await openLog(tester, speech: speech);
      log.onMessage = (text, _) => [FakeLogBackend.text('Logged $text.')];

      await tester.tap(find.byTooltip('Talk'));
      await tester.pump();
      expect(find.text('LISTENING'), findsOneWidget);
      expect(speech.pauseFor, const Duration(milliseconds: 1200));

      speech.hear('two flat');
      await tester.pump();
      expect(find.text('two flat'), findsOneWidget);

      speech.hear('two flat whites', isFinal: true);
      await tester.settle();

      expect(find.text('LISTENING'), findsNothing);
      expect(
        (log.backend.sentTo(messages).single.body! as Json)['text'],
        'two flat whites',
      );
      expect(find.text('Logged two flat whites.'), findsOneWidget);
    });

    testWidgets('a tick and a click mark start, stop and sent', (tester) async {
      final calls = <MethodCall>[];
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        SystemChannels.platform,
        (call) async {
          if (call.method == 'SystemSound.play' ||
              call.method == 'HapticFeedback.vibrate') {
            calls.add(call);
          }
          return null;
        },
      );
      addTearDown(
        () => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          SystemChannels.platform,
          null,
        ),
      );
      final speech = FakeSpeechRecogniser();
      await openLog(tester, speech: speech);
      calls.clear();

      await tester.tap(find.byTooltip('Talk'));
      await tester.pump();
      speech.hear('two flat whites', isFinal: true);
      await tester.settle();

      expect(calls.map((c) => '${c.method} ${c.arguments}'), [
        // The mic button's own tap feedback.
        'SystemSound.play SystemSoundType.click',
        // Start.
        'HapticFeedback.vibrate HapticFeedbackType.lightImpact',
        'SystemSound.play SystemSoundType.click',
        // Stop.
        'HapticFeedback.vibrate HapticFeedbackType.lightImpact',
        'SystemSound.play SystemSoundType.click',
        // Sent.
        'HapticFeedback.vibrate HapticFeedbackType.selectionClick',
        'SystemSound.play SystemSoundType.click',
      ]);
    });

    testWidgets('tapping stop sends what was heard', (tester) async {
      final speech = FakeSpeechRecogniser();
      final log = await openLog(tester, speech: speech);

      await tester.tap(find.byTooltip('Talk'));
      await tester.pump();
      speech.hear('a banana');
      await tester.pump();
      await tester.tap(find.byTooltip('Stop listening').last);
      await tester.settle();

      expect(
        (log.backend.sentTo(messages).single.body! as Json)['text'],
        'a banana',
      );
    });

    testWidgets('hold to talk stops when you let go', (tester) async {
      final speech = FakeSpeechRecogniser();
      final log = await openLog(tester, speech: speech);

      final hold = await tester.startGesture(
        tester.getCenter(find.byTooltip('Talk')),
      );
      await tester.pump(const Duration(milliseconds: 600));
      expect(speech.listening, isTrue);
      speech.hear('weight 101.4');
      await tester.pump();
      await hold.up();
      await tester.settle();

      expect(speech.listening, isFalse);
      expect(
        (log.backend.sentTo(messages).single.body! as Json)['text'],
        'weight 101.4',
      );
    });

    testWidgets('with auto-send off, the words wait in the composer', (
      tester,
    ) async {
      final speech = FakeSpeechRecogniser();
      final log = await openLog(
        tester,
        speech: speech,
        prepare: (log) => voiceSettings(log, autoSend: false, pauseMs: 2000),
      );

      await tester.tap(find.byTooltip('Talk'));
      await tester.pump();
      expect(speech.pauseFor, const Duration(milliseconds: 2000));
      speech.hear('a flat white', isFinal: true);
      await tester.settle();

      expect(log.backend.sentTo(messages), isEmpty);
      expect(
        tester.widget<TextField>(find.byType(TextField).last).controller!.text,
        'a flat white',
      );

      // Edit, then send.
      await tester.say('a large flat white');
      expect(
        (log.backend.sentTo(messages).single.body! as Json)['text'],
        'a large flat white',
      );
    });

    testWidgets('without the microphone, it says so', (tester) async {
      final speech = FakeSpeechRecogniser()..available = false;
      await openLog(tester, speech: speech);

      await tester.tap(find.byTooltip('Talk'));
      await tester.settle();

      expect(speech.initialized, 1);
      expect(find.textContaining('needs the microphone'), findsOneWidget);
      expect(find.text('LISTENING'), findsNothing);
    });

    testWidgets('once something is typed, Send takes the mic\'s place', (
      tester,
    ) async {
      await openLog(tester);
      expect(find.byTooltip('Talk'), findsOneWidget);

      await tester.enterText(find.byType(TextField).last, 'coffee');
      await tester.pump();

      expect(find.byTooltip('Talk'), findsNothing);
      expect(find.byTooltip('Send'), findsOneWidget);
    });
  });
}
