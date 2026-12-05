import 'dart:async';
import 'dart:io';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/composer.dart';
import 'package:relentless/features/log/log_chat.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

const _messages =
    'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';

/// The Log chat as it stands, in order, in a few words an item.
List<String> chat(WidgetTester tester) => [
  for (final item in ProviderScope.containerOf(
    tester.element(find.byType(Scaffold).first),
  ).read(logChatProvider).items)
    switch (item) {
      PersonSaid(:final text) => 'person: $text',
      CoachSaid(:final text) => 'coach: $text',
      AppliedCard(:final applied) => 'card: ${applied.summary}',
      _ => item.runtimeType.toString(),
    },
];

/// Logging with no connection (NFR-UX-06): it waits on the phone, quietly,
/// and goes once Relentless can be reached.
void main() {
  /// Makes sending a message fail as if there were no connection, and gives
  /// back what puts it right.
  void Function() dropMessages(FakeBackend backend) {
    final served = backend.handlers[_messages]!;
    backend.handlers[_messages] = (_) =>
        throw const SocketException('No connection');
    return () => backend.handlers[_messages] = served;
  }

  testWidgets(
    'a message sent offline waits on the phone, then logs once back online',
    (tester) async {
      final log = await openLog(tester);
      log.onMessage = (text, screen) => [
        log.logged([log.food('Latte', kcal: 150)], summary: 'Logged a latte'),
        FakeLogBackend.text('Logged a latte.'),
      ];
      final reconnect = dropMessages(log.backend);

      await tester.say('1 latte');

      // Waiting, not failed: no error, no Try again.
      expect(find.text('1 latte'), findsOneWidget);
      expect(
        find.text("Saved on phone · sends when you're online"),
        findsOneWidget,
      );
      expect(find.text('Try again'), findsNothing);
      expect(find.text('Offline · 1 on phone'), findsOneWidget);

      // A second one queues behind it, without trying the server.
      final tries = log.backend.sentTo(_messages).length;
      await tester.say('a banana');
      expect(log.backend.sentTo(_messages), hasLength(tries));
      expect(find.text('Offline · 2 on phone'), findsOneWidget);

      reconnect();
      await tester.tap(find.text('Offline · 2 on phone'));
      await tester.settle();
      expect(find.text("You're offline"), findsOneWidget);
      expect(find.text('1 latte'), findsWidgets);
      await tester.tap(find.text('Sync now'));
      await tester.settle();

      final sent = log.backend.sentTo(_messages).skip(tries).toList();
      expect(
        [for (final r in sent) (r.body! as Map)['text']],
        ['1 latte', 'a banana'],
      );
      // Each carries its own id and when it was written, so it logs once,
      // at that time.
      final first = sent.first.body! as Map;
      expect(first['clientId'], isA<String>());
      expect(first['saidAt'], isNotNull);
      expect(find.textContaining('Saved on phone'), findsNothing);
      expect(find.text('2 logs synced'), findsOneWidget);
    },
  );

  testWidgets('a message said while the coach works is taken at once and '
      'goes next', (tester) async {
    final log = await openLog(tester);
    log.onMessage = (text, screen) => [
      log.logged([log.food(text, kcal: 100)], summary: 'Logged $text'),
      FakeLogBackend.text('Logged $text.'),
    ];
    final reply = Completer<void>();
    final served = log.backend.handlers[_messages]!;
    log.backend.slowHandlers[_messages] = (request) async {
      await reply.future;
      return served(request);
    };

    await tester.enterText(find.byType(TextField).last, '1 latte');
    await tester.pump();
    await tester.tap(find.byTooltip('Send').last);
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    // The coach is still on the latte, and the next one can be sent.
    await tester.enterText(find.byType(TextField).last, 'a banana');
    await tester.pump();
    expect(
      tester
          .widget<RoundGradientButton>(
            find.byWidgetPredicate(
              (w) => w is RoundGradientButton && w.tooltip == 'Send',
            ),
          )
          .onPressed,
      isNotNull,
    );
    await tester.tap(find.byTooltip('Send').last);
    await tester.pump();
    expect(find.text('a banana'), findsOneWidget);
    expect(find.text('Goes next'), findsOneWidget);
    expect(find.textContaining('Saved on phone'), findsNothing);
    expect(log.backend.sentTo(_messages), hasLength(1));

    log.backend.slowHandlers.remove(_messages);
    reply.complete();
    await tester.settle();

    expect(
      [for (final r in log.backend.sentTo(_messages)) (r.body! as Map)['text']],
      ['1 latte', 'a banana'],
    );
    expect(find.text('Goes next'), findsNothing);
    // The chat keeps the order things were said: each reply after its own
    // message, not after the one that waited behind it.
    expect(chat(tester), [
      'person: 1 latte',
      'card: Logged 1 latte',
      'coach: Logged 1 latte.',
      'person: a banana',
      'card: Logged a banana',
      'coach: Logged a banana.',
    ]);
    // It never waited on the phone, so no "synced" toast.
    expect(find.textContaining('synced'), findsNothing);
  });

  testWidgets('a message waiting on the phone can be removed', (tester) async {
    final log = await openLog(tester);
    dropMessages(log.backend);

    await tester.say('1 latte');
    await tester.tap(find.text('1 latte'));
    await tester.settle();
    expect(find.textContaining("This hasn't been sent yet"), findsOneWidget);
    await tester.tap(find.text('Remove it'));
    await tester.settle();

    expect(find.text('1 latte'), findsNothing);
    expect(find.textContaining('on phone'), findsNothing);
  });

  testWidgets('a favourite tapped offline is logged later, once', (
    tester,
  ) async {
    late String chipId;
    final log = await openLog(
      tester,
      prepare: (log) => log.addFoodChip('Flat white', kcal: 120),
    );
    chipId = log.chipFoods.single['id']! as String;
    final path = 'POST /api/v1/library/foods/$chipId/tap';
    final served = log.backend.handlers[path]!;
    log.backend.handlers[path] = (_) =>
        throw const SocketException('No connection');

    await tester.tap(find.text('Flat white'));
    await tester.settle();

    expect(find.text('Logged Flat white'), findsOneWidget);
    expect(
      find.text("Saved on phone · sends when you're online"),
      findsOneWidget,
    );

    log.backend.handlers[path] = served;
    await tester.tap(find.text('Offline · 1 on phone'));
    await tester.settle();
    await tester.tap(find.text('Sync now'));
    await tester.settle();

    final sent = log.backend.sentTo(path);
    final keys = {for (final r in sent) r.options.headers['Idempotency-Key']};
    // Every try is the same log.
    expect(keys, hasLength(1));
    expect(keys.single, isNotNull);
    expect((sent.last.body! as Map)['time'], isNotNull);
  });

  testWidgets('a food measured by volume asks how much, offline too', (
    tester,
  ) async {
    final log = await openLog(
      tester,
      prepare: (log) => log.addFoodChip('Latte', kcal: 60, basis: 'PER_100ML'),
    );
    final chipId = log.chipFoods.single['id']! as String;
    final path = 'PUT /api/v1/library/foods/$chipId/day';
    final served = log.backend.handlers[path]!;
    log.backend.handlers[path] = (_) =>
        throw const SocketException('No connection');

    await tester.tap(find.text('Latte'));
    await tester.settle();
    expect(find.text('Latte today'), findsOneWidget);
    expect(log.backend.sentTo(path), isEmpty);
    await tester.enterText(find.byKey(const ValueKey('foodAmount')), '250');
    await tester.pump();
    await tester.tap(find.text('Save'));
    await tester.settle();

    expect(find.text('Logged 250 ml Latte'), findsOneWidget);

    // Kept on the phone with its amount, which goes when it's sent.
    log.backend.handlers[path] = served;
    await tester.tap(find.text('Offline · 1 on phone'));
    await tester.settle();
    await tester.tap(find.text('Sync now'));
    await tester.settle();

    final body = log.backend.sentTo(path).last.body! as Map;
    expect((body['quantity'], body['unit']), (250, 'ml'));
  });

  testWidgets('a waiting message the server refuses shows as failed', (
    tester,
  ) async {
    final log = await openLog(tester);
    final reconnect = dropMessages(log.backend);
    await tester.say('1 latte');
    reconnect();
    log.backend.handlers[_messages] = (_) =>
        FakeBackend.problem(422, 'That message is not valid.');

    await tester.tap(find.text('Offline · 1 on phone'));
    await tester.settle();
    await tester.tap(find.text('Sync now'));
    await tester.settle();

    // Refused for good on the first try: off the phone, with Try again.
    expect(log.backend.sentTo(_messages), hasLength(2));
    expect(find.textContaining('on phone'), findsNothing);
    expect(find.text('Try again'), findsOneWidget);
  });

  testWidgets('a waiting message the server fails waits, eight tries at most', (
    tester,
  ) async {
    final log = await openLog(tester);
    final reconnect = dropMessages(log.backend);
    await tester.say('1 latte');
    reconnect();
    log.backend.handlers[_messages] = (_) =>
        FakeBackend.problem(503, 'Down for a moment.');
    final tries = log.backend.sentTo(_messages).length;

    Future<void> sync() async {
      // Offline until the first try reaches the server, then syncing.
      await tester.tap(
        find.textContaining(RegExp(r'^(Offline · 1 on phone|Syncing 1)$')),
      );
      await tester.settle();
      await tester.tap(find.text('Sync now'));
      await tester.settle();
    }

    await sync();
    expect(log.backend.sentTo(_messages), hasLength(tries + 1));
    expect(find.textContaining('on phone'), findsWidgets);
    expect(find.text('Try again'), findsNothing);

    for (var i = 0; i < 6; i++) {
      await sync();
    }
    expect(log.backend.sentTo(_messages), hasLength(tries + 7));
    expect(find.textContaining('on phone'), findsWidgets);
    expect(find.text('Try again'), findsNothing);

    await sync();
    expect(log.backend.sentTo(_messages), hasLength(tries + 8));
    expect(find.textContaining('on phone'), findsNothing);
    expect(find.text('Try again'), findsOneWidget);
  });

  testWidgets('a message the coach takes a while over is not a failure: it '
      'waits for the reply, and logs once', (tester) async {
    final log = await openLog(tester);
    log.onMessage = (text, screen) => [
      log.logged([log.food('Latte', kcal: 150)], summary: 'Logged a latte'),
      FakeLogBackend.text('Logged a latte.'),
    ];
    final served = log.backend.handlers[_messages]!;
    var tries = 0;
    log.backend.handlers[_messages] = (request) {
      tries++;
      return switch (tries) {
        // The coach logs it, but the answer is slower than the phone waits.
        1 => () {
          served(request);
          throw DioException(
            requestOptions: request.options,
            type: DioExceptionType.receiveTimeout,
          );
        }(),
        // Tried again while the server is still on it.
        2 => FakeBackend.problem(
          409,
          'Still working on your last message.',
          reason: 'TURN_RUNNING',
        ),
        _ => served(request),
      };
    };

    await tester.say('1 latte');

    // On its way, not failed, and not offline.
    expect(tries, 2);
    expect(find.text('Sending…'), findsOneWidget);
    expect(find.text('Try again'), findsNothing);
    expect(find.textContaining('Offline'), findsNothing);

    // A little later it goes again, and the server says it's already done.
    await tester.pump(const Duration(seconds: 4));
    await tester.settle();

    expect(tries, 3);
    final ids = {
      for (final r in log.backend.sentTo(_messages))
        (r.body! as Map)['clientId'],
    };
    expect(ids, hasLength(1), reason: 'every try is the same message');
    expect(log.messages.where((m) => m['from'] == 'person'), hasLength(1));
    expect(find.text('Try again'), findsNothing);
    expect(find.text('Sending…'), findsNothing);
    expect(find.textContaining('synced'), findsNothing);
    // Loaded again with the reply, as the day's history shows it.
    expect(chat(tester), [
      'person: 1 latte',
      'coach: Logged a latte.',
      'card: Logged a latte',
    ]);
  });

  testWidgets('a message said while a slow one waits goes after it, in '
      'order', (tester) async {
    final log = await openLog(tester);
    log.onMessage = (text, screen) => [
      log.logged([log.food(text, kcal: 100)], summary: 'Logged $text'),
      FakeLogBackend.text('Logged $text.'),
    ];
    final served = log.backend.handlers[_messages]!;
    final slow = Completer<void>();
    log.backend.slowHandlers[_messages] = (request) async {
      if ((request.body! as Map)['text'] == '1 latte' && !slow.isCompleted) {
        // The coach logs it, but the answer is slower than the phone waits.
        await slow.future;
        served(request);
        throw DioException(
          requestOptions: request.options,
          type: DioExceptionType.receiveTimeout,
        );
      }
      return served(request);
    };

    await tester.enterText(find.byType(TextField).last, '1 latte');
    await tester.pump();
    await tester.tap(find.byTooltip('Send').last);
    await tester.pump();
    await tester.enterText(find.byType(TextField).last, 'a banana');
    await tester.pump();
    await tester.tap(find.byTooltip('Send').last);
    await tester.pump();
    expect(find.text('Goes next'), findsOneWidget);

    slow.complete();
    await tester.settle();
    await tester.pump(const Duration(seconds: 4));
    await tester.settle();

    expect(
      [for (final m in log.messages) '${m['from']}: ${m['text']}'],
      [
        'person: 1 latte',
        'coach: Logged 1 latte.',
        'person: a banana',
        'coach: Logged a banana.',
      ],
    );
    expect(find.text('Try again'), findsNothing);
    // The slow one's reply was loaded again, as the history shows it.
    expect(chat(tester), [
      'person: 1 latte',
      'coach: Logged 1 latte.',
      'card: Logged 1 latte',
      'person: a banana',
      'card: Logged a banana',
      'coach: Logged a banana.',
    ]);
  });
}
