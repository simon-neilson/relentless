import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/train/live_session_screen.dart';
import 'package:relentless/features/train/session_prompts.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_session_prompts.dart';
import '../../helpers/fake_training.dart';

/// Prompts while a session runs (FR-NOT-05). Made-up lines.
void main() {
  const start = '2026-11-29T07:12:00Z';
  final started = DateTime.parse(start);

  group('when prompts come', () {
    test('every so many minutes from the start, soonest first', () {
      final due = duePrompts(
        const [
          SessionCategoryPrompt(text: 'Stretch your hands.', everyMinutes: 30),
          SessionCategoryPrompt(text: 'Look away.', everyMinutes: 20),
        ],
        start: started,
        now: started,
      );
      expect(due.take(4).map((p) => (p.at.difference(started).inMinutes)), [
        20,
        30,
        40,
        60,
      ]);
      expect(due.first.text, 'Look away.');
      // Up to four hours ahead: 12 of one and 8 of the other.
      expect(due, hasLength(20));
    });

    test('only those still to come, and none without text', () {
      final due = duePrompts(
        const [
          SessionCategoryPrompt(text: 'Look away.', everyMinutes: 20),
          SessionCategoryPrompt(text: '  ', everyMinutes: 10),
        ],
        start: started,
        now: started.add(const Duration(minutes: 50)),
      );
      expect(due.first.at, started.add(const Duration(minutes: 60)));
      expect(due.every((p) => p.text == 'Look away.'), isTrue);
    });
  });

  testWidgets('a session of a type with prompts sets them when it starts', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final view = pushWeek3()
      ..['startedAt'] = start
      ..['prompts'] = [
        {'text': 'Roll your shoulders.', 'everyMinutes': 20},
      ];
    final backend = FakeBackend()..serveTraining(workout: view);
    final prompts = FakeSessionPrompts();
    await tester.pumpApp(
      backend: backend,
      sessionPrompts: prompts,
      overrides: [
        clockProvider.overrideWithValue(
          () => DateTime.parse(start).add(const Duration(minutes: 5)),
        ),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    expect(find.byType(LiveSessionScreen), findsOneWidget);
    final set = prompts.scheduled.single;
    expect(set.title, 'Push');
    expect(set.due.first.text, 'Roll your shoulders.');
    expect(
      set.due.first.at,
      DateTime.parse(start).add(const Duration(minutes: 20)),
    );
    // Once, however often the screen rebuilds.
    await tester.pump(const Duration(seconds: 3));
    expect(prompts.scheduled, hasLength(1));
  });
}
