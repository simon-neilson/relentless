import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/log_chat.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

void main() {
  const messages =
      'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';

  /// Opens the Log tab with streaming on.
  Future<FakeLogBackend> openStreaming(
    WidgetTester tester, {
    void Function(FakeLogBackend log)? prepare,
  }) => openLog(
    tester,
    prepare: prepare,
    overrides: [logStreamingProvider.overrideWithValue(true)],
  );

  group('streaming (§6.6, NFR-UX-02)', () {
    testWidgets('the reply grows as it is written, then stands whole', (
      tester,
    ) async {
      final log = await openStreaming(
        tester,
        prepare: (log) => log.streamPause = const Duration(milliseconds: 50),
      );
      // A reply that saves nothing stays in the chat (one that saves
      // something folds into the message; see the next test).
      log.onMessage = (text, _) => [
        FakeLogBackend.text('Logged a flat white at 10 am.'),
      ];

      await tester.enterText(find.byType(TextField).last, 'a flat white');
      await tester.pump();
      await tester.tap(find.byTooltip('Send').last);
      // Some of the reply shows before all of it has arrived.
      const whole = 'Logged a flat white at 10 am.';
      bool partial() => tester
          .widgetList<Text>(find.byType(Text))
          .map((text) => text.data ?? text.textSpan?.toPlainText() ?? '')
          .any((text) => text.startsWith('Logged a') && text != whole);
      var sawPartial = false;
      for (var i = 0; i < 40 && !sawPartial; i++) {
        await tester.pump(const Duration(milliseconds: 25));
        sawPartial = partial();
      }
      expect(sawPartial, isTrue);
      expect(find.text(whole), findsNothing);

      await tester.settle();
      expect(find.text(whole), findsOneWidget);
      expect(partial(), isFalse, reason: 'the bubble now holds the reply');

      final sent = log.backend.sentTo(messages).single.options;
      expect(sent.responseType, ResponseType.stream);
      expect(sent.headers['Accept'], 'text/event-stream');
    });

    testWidgets('text written before a tool call is taken away again', (
      tester,
    ) async {
      final log = await openStreaming(tester);
      log.onMessage = (text, _) => [
        FakeLogBackend.delta('Let me check your library.'),
        FakeLogBackend.reset(),
        log.logged([log.food('Usual porridge', kcal: 350)]),
        FakeLogBackend.text('Logged your usual porridge.'),
      ];

      await tester.say('usual porridge');

      expect(find.text('Let me check your library.'), findsNothing);
      // The reply is folded into the processed message.
      expect(find.text('350 kcal'), findsOneWidget);
      await tester.openProcessed('usual porridge');
      expect(find.text('Let me check your library.'), findsNothing);
      expect(find.text('Logged your usual porridge.'), findsOneWidget);
    });

    testWidgets('a refused turn still says why', (tester) async {
      final log = await openStreaming(tester);
      log.backend.handlers[messages] = (_) =>
          FakeBackend.problem(429, 'This month’s AI budget is used up.');

      await tester.say('a flat white');

      expect(find.text('Try again'), findsOneWidget);
      expect(
        find.textContaining('This month’s AI budget is used up.'),
        findsOneWidget,
      );
    });

    testWidgets('with streaming off, the same turn comes as one result', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onMessage = (text, _) => [
        FakeLogBackend.delta('never shown'),
        FakeLogBackend.text('Noted.'),
      ];

      await tester.say('hello');

      expect(
        log.backend.sentTo(messages).single.options.responseType,
        isNot(ResponseType.stream),
      );
      expect(find.text('Noted.'), findsOneWidget);
      expect(find.text('never shown'), findsNothing);
    });
  });
}
