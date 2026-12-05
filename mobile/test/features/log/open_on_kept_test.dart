import 'dart:async';
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/log/photos.dart';
import 'package:relentless/features/log/speech.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import '../../helpers/fake_photos.dart';
import '../../helpers/fake_speech.dart';
import 'log_test_helpers.dart';

const _start = 'POST /api/v1/conversations';
const _messages =
    'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';

/// The Log tab opens on today's chat as kept on the phone while the server
/// wakes up (NFR-PERF-03), and a message sent meanwhile isn't lost.
void main() {
  testWidgets('opens on the kept chat, then the server’s, and sends what was '
      'said meanwhile', (tester) async {
    tester.usePhoneScreen();
    final store = await phoneStorage();
    final backend = FakeBackend();
    FakeLogBackend(backend)
      ..messages.addAll([
        {'from': 'person', 'text': '2 eggs'},
        {'from': 'coach', 'text': 'Logged 2 eggs.'},
        {'from': 'person', 'text': 'a coffee'},
        {'from': 'coach', 'text': 'Logged a coffee.'},
      ])
      ..onMessage = (text, screen) => [FakeLogBackend.text('Logged $text.')];
    // The phone kept the chat from earlier today, before the coffee.
    await store.setString(
      DeviceKeys.logChat,
      jsonEncode({
        'date': '2026-11-29',
        'chat': {
          'id': FakeLogBackend.conversationId,
          'task': 'assistant',
          'status': 'ACTIVE',
          'day': '2026-11-29',
          'messages': [
            {
              'seq': 1,
              'from': 'person',
              'text': '2 eggs',
              'events': <Object>[],
              'at': '2026-11-29T01:00:00Z',
              'conversationId': FakeLogBackend.conversationId,
              'task': 'assistant',
              'failed': false,
            },
          ],
        },
      }),
    );
    // The server is waking up.
    final awake = Completer<void>();
    final served = backend.handlers[_start]!;
    backend.slowHandlers[_start] = (request) async {
      await awake.future;
      return served(request);
    };

    await tester.pumpApp(
      backend: backend,
      store: store,
      overrides: [
        clockProvider.overrideWithValue(testNow),
        speechRecogniserProvider.overrideWithValue(FakeSpeechRecogniser()),
        photoPickerProvider.overrideWithValue(FakePhotoPicker()),
      ],
    );
    await tester.skipSplash();
    await tester.goTo(AppRoutes.log);
    await tester.settle();

    expect(find.byType(CircularProgressIndicator), findsNothing);
    expect(find.text('2 eggs'), findsOneWidget);
    expect(find.text('a coffee'), findsNothing);

    // Said before the server answers: it waits on the phone.
    await tester.enterText(find.byType(TextField).last, 'a banana');
    await tester.pump();
    await tester.tap(find.byTooltip('Send').last);
    await tester.settle();
    expect(find.text('a banana'), findsOneWidget);
    expect(backend.sentTo(_messages), isEmpty);

    backend.slowHandlers.remove(_start);
    awake.complete();
    await tester.settle();

    expect(find.text('a coffee'), findsOneWidget);
    expect(find.text('Logged a banana.'), findsOneWidget);
    expect(
      [for (final r in backend.sentTo(_messages)) (r.body! as Map)['text']],
      ['a banana'],
    );
  });
}
