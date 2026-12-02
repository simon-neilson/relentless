import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/train/block_builder_screen.dart';
import 'package:relentless/features/train/block_coach_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';

/// A made-up interview: two of the coach's choices and one question, then a
/// two-session draft.
extension on FakeBackend {
  void serveBlockInterview() {
    Map<String, Object?> item(
      String id,
      String kind,
      String label,
      String prompt,
      String type,
      Map<String, Object?> answer,
      String answerText, {
      List<(String, String)> options = const [],
      bool answered = false,
    }) => {
      'id': id,
      'kind': kind,
      'label': label,
      'prompt': prompt,
      'why': kind == 'QUESTION' ? 'So the block fits your week.' : '',
      'source': kind == 'ASSUMPTION' ? 'Your goals' : '',
      'type': type,
      'options': [
        for (final (value, label) in options) {'value': value, 'label': label},
      ],
      'unit': type == 'number' ? 'days' : null,
      'min': type == 'number' ? 1 : null,
      'max': type == 'number' ? 7 : null,
      'optional': false,
      'answer': {
        'text': null,
        'choices': <String>[],
        'number': null,
        'yes': null,
        ...answer,
      },
      'answerText': answerText,
      'answered': answered,
    };

    var days = 4;
    var questionAnswered = false;
    final drafts = <Map<String, Object?>>[];

    Map<String, Object?> session(String name, int minutes) => {
      'name': name,
      'minutes': minutes,
      'exercises': [
        {
          'exerciseId': 'ex-bench',
          'name': 'Unilateral Bench Machine',
          'role': 'main',
          'sets': 3,
          'repMin': 5,
          'repMax': 8,
          'restSeconds': 180,
          'isNew': false,
          'note': '',
        },
        {
          'exerciseId': null,
          'name': 'Dead bug',
          'role': 'other',
          'sets': 2,
          'repMin': 10,
          'repMax': 15,
          'restSeconds': 45,
          'isNew': true,
          'note': '',
        },
      ],
    };

    Map<String, Object?> view() => {
      'id': 'bi-1',
      'status': 'OPEN',
      'fromBlockName': null,
      'assumptions': [
        item(
          'a1',
          'ASSUMPTION',
          'Days a week',
          'How many days a week?',
          'number',
          {'number': days},
          '$days a week',
          answered: days != 4,
        ),
        item(
          'a2',
          'ASSUMPTION',
          'What it’s for',
          'What is this block for?',
          'single_choice',
          {
            'choices': ['muscle'],
          },
          'Build muscle',
          options: [('muscle', 'Build muscle'), ('strength', 'Get stronger')],
        ),
      ],
      'questions': [
        item(
          'q1',
          'QUESTION',
          '',
          'Which muscle groups should get more work?',
          'multiple_choice',
          {
            'choices': ['chest'],
          },
          'Chest',
          options: [('chest', 'Chest'), ('legs', 'Legs')],
          answered: questionAnswered,
        ),
      ],
      'nextQuestionId': questionAnswered ? null : 'q1',
      'draft': drafts.isEmpty ? null : drafts.last,
      'canUndo': drafts.length > 1,
      'updatedAt': '2026-12-01T09:00:00Z',
    };

    handlers['GET /api/v1/block-interviews/current'] = (_) =>
        FakeBackend.json(200, {'interview': null});
    handlers['POST /api/v1/block-interviews'] = (_) =>
        FakeBackend.json(200, view());
    handlers['POST /api/v1/block-interviews/bi-1/answer'] = (request) {
      final body = request.body! as Map;
      if (body['itemId'] == 'a1') days = (body['number'] as num).toInt();
      if (body['itemId'] == 'q1') questionAnswered = true;
      return FakeBackend.json(200, view());
    };
    handlers['POST /api/v1/block-interviews/bi-1/draft'] = (_) {
      drafts.add({
        'version': drafts.length + 1,
        'name': 'Upper/Lower',
        'weeks': 4,
        'purpose': 'muscle',
        'sessions': [session('Upper', 52), session('Lower', 48)],
        'why': ['Two upper days, since chest is your priority.'],
        'changed': <String>[],
        'question': '',
        'request': '',
        'groups': [
          {'groupKey': 'chest', 'name': 'Chest', 'sets': 12, 'lastWeeks': 8},
          {'groupKey': 'core', 'name': 'Core', 'sets': 4, 'lastWeeks': null},
        ],
      });
      return FakeBackend.json(200, view());
    };
    handlers['POST /api/v1/block-interviews/bi-1/refine'] = (request) {
      final text = (request.body! as Map)['text'] as String;
      drafts.add({
        ...drafts.last,
        'version': drafts.length + 1,
        'sessions': [session('Upper', 40), session('Lower', 38)],
        'changed': ['Each session is about 12 minutes shorter.'],
        'request': text,
      });
      return FakeBackend.json(200, view());
    };
    handlers['POST /api/v1/block-interviews/bi-1/undo'] = (_) {
      drafts.removeLast();
      return FakeBackend.json(200, view());
    };
    handlers['POST /api/v1/block-interviews/bi-1/use'] = (_) =>
        FakeBackend.json(200, {
          'name': 'Upper/Lower',
          'weeks': 4,
          'sessions': [
            for (final name in ['Upper', 'Lower'])
              {
                'name': name,
                'exercises': [
                  {
                    'exerciseId': 'ex-bench',
                    'exerciseName': 'Unilateral Bench Machine',
                    'weightRule': 'AS_SHOWN',
                    'weightStep': 10,
                    'defaultRestSeconds': 90,
                    'sets': 3,
                    'repMin': 5,
                    'repMax': 8,
                    'restSeconds': 180,
                  },
                ],
              },
          ],
        });
  }
}

void main() {
  Future<FakeBackend> openCoach(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()
      ..serveLibrary()
      ..serveBlockInterview();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    await tester.tap(find.text('Build it with the coach'));
    await tester.settle();
    expect(find.byType(BlockCoachScreen), findsOneWidget);
    return backend;
  }

  testWidgets(
    'the coach says what it will go with, asks what is open, and the draft opens in the builder (FR-TRN-31 to FR-TRN-35)',
    (tester) async {
      final backend = await openCoach(tester);

      // What it will go with, each line changeable.
      expect(find.text('HERE\'S WHAT I\'LL GO WITH'), findsOneWidget);
      expect(find.text('4 a week'), findsOneWidget);
      expect(find.text('Build muscle'), findsOneWidget);
      await tester.tap(find.text('4 a week'));
      await tester.settle();
      await tester.enterText(find.byType(TextField).last, '3');
      await tester.pump();
      await tester.tap(find.text('Done'));
      await tester.settle();
      final change =
          backend.requests
                  .lastWhere(
                    (r) => r.key == 'POST /api/v1/block-interviews/bi-1/answer',
                  )
                  .body!
              as Map;
      expect(change['itemId'], 'a1');
      expect(change['number'], 3);
      expect(find.text('3 a week'), findsOneWidget);
      expect(find.text('Your answer'), findsOneWidget);

      // One question, with its default picked, so Next accepts it.
      await tester.tap(find.text('Looks right'));
      await tester.settle();
      expect(find.text('QUESTION 1 OF 1'), findsOneWidget);
      expect(
        find.text('Which muscle groups should get more work?'),
        findsOneWidget,
      );
      expect(
        tester
            .widget<FilterChip>(find.widgetWithText(FilterChip, 'Chest'))
            .selected,
        isTrue,
      );
      await tester.tap(find.text('Next'));
      await tester.settle();
      final answer =
          backend.requests
                  .lastWhere(
                    (r) => r.key == 'POST /api/v1/block-interviews/bi-1/answer',
                  )
                  .body!
              as Map;
      expect(answer['itemId'], 'q1');
      expect(answer['choices'], ['chest']);

      // The review: why, sessions with their length, sets against last weeks.
      expect(
        backend.requests.any(
          (r) => r.key == 'POST /api/v1/block-interviews/bi-1/draft',
        ),
        isTrue,
      );
      expect(find.text('Upper/Lower'), findsOneWidget);
      expect(
        find.text('Two upper days, since chest is your priority.'),
        findsOneWidget,
      );
      expect(find.text('about 52 min'), findsOneWidget);
      expect(find.text('3 × 5–8 · rest 3 min'), findsWidgets);
      expect(find.text('2 × 10–15 · rest 45 s'), findsWidgets);

      await tester.scrollUntilVisible(
        find.text('was 8'),
        120,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('none logged'), findsOneWidget);

      // Use this block: the builder, filled in and unsaved.
      await tester.tap(find.text('Use this block'));
      await tester.settle();
      expect(find.byType(BlockBuilderScreen), findsOneWidget);
      expect(find.text('Built with the coach'), findsOneWidget);
      expect(find.text('Upper'), findsOneWidget);
      expect(find.text('Lower'), findsOneWidget);
      expect(
        backend.requests.where((r) => r.key == 'POST /api/v1/blocks'),
        isEmpty,
      );

      await tester.tap(find.text('Save block · 2 sessions × 4 weeks'));
      await tester.settle();
      final saved =
          backend.requests
                  .lastWhere((r) => r.key == 'POST /api/v1/blocks')
                  .body!
              as Map;
      expect(saved['name'], 'Upper/Lower');
      final first = (saved['sessions'] as List).first as Map;
      final exercise = (first['exercises'] as List).single as Map;
      expect(exercise['exerciseId'], 'ex-bench');
      expect(exercise['repMin'], 5);
      expect(exercise['restSeconds'], 180);
    },
  );

  testWidgets(
    'keep refining returns the whole block with what changed, and Undo goes back (FR-TRN-36)',
    (tester) async {
      final backend = await openCoach(tester);
      await tester.tap(find.text('Build it now'));
      await tester.settle();
      expect(find.text('about 52 min'), findsOneWidget);
      expect(find.text('Undo'), findsNothing);

      await tester.tap(find.text('Keep refining'));
      await tester.settle();
      await tester.tap(find.widgetWithText(ActionChip, 'Shorter sessions'));
      await tester.pump();
      await tester.tap(find.text('Change it'));
      await tester.settle();

      final refine =
          backend.requests
                  .lastWhere(
                    (r) => r.key == 'POST /api/v1/block-interviews/bi-1/refine',
                  )
                  .body!
              as Map;
      expect(refine['text'], 'Shorter sessions');
      expect(find.text('WHAT CHANGED'), findsOneWidget);
      expect(
        find.text('Each session is about 12 minutes shorter.'),
        findsOneWidget,
      );
      expect(find.text('about 40 min'), findsOneWidget);

      await tester.tap(find.text('Undo'));
      await tester.settle();
      expect(find.text('about 52 min'), findsOneWidget);
      expect(find.text('WHAT CHANGED'), findsNothing);

      // Start over goes back to the coach's choices.
      await tester.tap(find.text('Start over'));
      await tester.settle();
      expect(find.text('HERE\'S WHAT I\'LL GO WITH'), findsOneWidget);
    },
  );
}
