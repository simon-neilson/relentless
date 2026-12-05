import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coach/interview_screen.dart';
import 'package:relentless/features/coach/section_screen.dart';
import 'package:relentless/features/coach/upload_files.dart';
import 'package:relentless/features/coach/upload_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

const _interviewId = '1a7e0000-0000-4000-8000-000000000001';
const _interviews = '/api/v1/context/interviews/$_interviewId';

/// An interview as the API returns it.
Map<String, Object?> interview(
  FakeBackend backend, {
  String status = 'ACTIVE',
  Map<String, Object?>? question,
  String message = '',
  bool readyToDraft = false,
  List<Map<String, Object?>> turns = const [],
  Map<String, Object?>? draft,
  String? focusItemKey,
}) {
  final training = backend.sections[3];
  return {
    'id': _interviewId,
    'sectionId': training['id'],
    'sectionTitle': 'Training',
    'status': status,
    'focusItemKey': focusItemKey,
    'message': message,
    'question': question,
    'readyToDraft': readyToDraft,
    'canGoBack': turns.isNotEmpty,
    'turns': turns,
    'coverage': {
      'sectionId': training['id'],
      'type': 'training',
      'title': 'Training',
      'sectionStatus': 'DRAFT',
      'percent': turns.isEmpty ? 0 : 66,
      'coreCovered': turns.isEmpty ? 0 : 1,
      'coreTotal': 1,
      'stale': false,
      'reviewIntervalDays': null,
      'sectionUpdatedAt': '2026-11-29T01:00:00Z',
      'items': [
        {
          'key': 'program_structure',
          'label': 'Program structure',
          'hint': '',
          'importance': 'CORE',
          'reviewIntervalDays': null,
          'status': turns.isEmpty ? 'NOT_COVERED' : 'COVERED',
          'note': '',
          'custom': false,
        },
      ],
    },
    'draft': draft,
    'followUpBudget': 3,
    'updatedAt': '2026-11-29T03:00:00Z',
  };
}

const _split = {
  'id': 'q1',
  'type': 'single_choice',
  'prompt': 'How is your week split?',
  'why': 'So reviews know what a normal week is.',
  'itemKey': 'program_structure',
  'itemLabel': 'Program structure',
  'options': [
    {'value': 'ppl', 'label': 'Push, pull, legs'},
    {'value': 'ul', 'label': 'Upper, lower'},
  ],
  'unit': null,
  'min': null,
  'max': null,
  'fields': <String>[],
  'followUp': false,
};

const _sessions = {
  'id': 'q2',
  'type': 'number',
  'prompt': 'How many sessions a week?',
  'why': '',
  'itemKey': null,
  'itemLabel': null,
  'options': <Object?>[],
  'unit': 'sessions',
  'min': 1,
  'max': 14,
  'fields': <String>[],
  'followUp': false,
};

const _supplements = {
  'id': 'q3',
  'type': 'list',
  'prompt': 'Which supplements do you take?',
  'why': '',
  'itemKey': 'program_structure',
  'itemLabel': 'Program structure',
  'options': <Object?>[],
  'unit': null,
  'min': null,
  'max': null,
  'fields': ['Name', 'Dose'],
  'followUp': false,
};

/// The section's own Interview me, not the one on the overview's card
/// underneath it.
final _interviewMe = find.descendant(
  of: find.byType(SectionScreen),
  matching: find.text('Interview me'),
);

/// Scrolls [finder] into view, then taps it.
Future<void> tapVisible(WidgetTester tester, Finder finder) async {
  await tester.ensureVisible(finder);
  await tester.pumpAndSettle();
  await tester.tap(finder);
}

void main() {
  Future<FakeBackend> openTraining(
    WidgetTester tester,
    FakeBackend backend,
  ) async {
    final fake = await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Your coach'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Training'),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    await tapVisible(tester, find.text('Training'));
    await tester.pumpAndSettle();
    return fake;
  }

  group('the guided interview (FR-INT-02 to FR-INT-06)', () {
    testWidgets('asks one question at a time and saves the section itself', (
      tester,
    ) async {
      final backend = FakeBackend();
      final training = backend.sections[3]['id'];
      backend.handlers.addAll({
        'POST /api/v1/context/sections/$training/interview': (_) =>
            FakeBackend.json(200, interview(backend, question: _split)),
        'POST $_interviews/answer': (request) {
          final body = request.body! as Map;
          return body['questionId'] == 'q1'
              ? FakeBackend.json(
                  200,
                  interview(
                    backend,
                    question: _sessions,
                    message: 'Got it.',
                    turns: [
                      {
                        'prompt': 'How is your week split?',
                        'itemKey': 'program_structure',
                        'kind': 'ANSWERED',
                        'answer': 'Push, pull, legs',
                      },
                    ],
                  ),
                )
              : FakeBackend.json(
                  200,
                  interview(
                    backend,
                    readyToDraft: true,
                    turns: [
                      {
                        'prompt': 'x',
                        'itemKey': null,
                        'kind': 'ANSWERED',
                        'answer': '4',
                      },
                    ],
                  ),
                );
        },
        'POST $_interviews/finish': (_) => FakeBackend.json(
          200,
          interview(
            backend,
            status: 'FINISHED',
            turns: [
              {
                'prompt': 'x',
                'itemKey': null,
                'kind': 'ANSWERED',
                'answer': '4',
              },
            ],
            draft: {
              'bodyMd': '## Program\n\n- Push, pull, legs',
              'covered': 'Structure and frequency.',
              'missing': 'Deload rules.',
              'targets': [
                {
                  'position': 0,
                  'summary': 'Training sessions: at least 4 sessions a week',
                  'rationale': '4 sessions a week.',
                },
              ],
            },
          ),
        ),
      });
      await openTraining(tester, backend);

      await tapVisible(tester, _interviewMe);
      await tester.pumpAndSettle();
      expect(find.byType(InterviewScreen), findsOneWidget);
      expect(find.text('How is your week split?'), findsOneWidget);
      expect(find.text('0% covered · 0 of 1 must-haves'), findsOneWidget);
      expect(find.text('Skip this question'), findsOneWidget);
      expect(find.text('Not relevant'), findsOneWidget);
      expect(find.text("That's enough"), findsOneWidget);

      await tester.tap(find.text('Push, pull, legs'));
      await tester.pump();
      await tapVisible(tester, find.text('Next'));
      await tester.pumpAndSettle();
      expect(backend.sentTo('POST $_interviews/answer').single.body, {
        'questionId': 'q1',
        'choices': ['ppl'],
      });
      expect(find.text('Got it.'), findsOneWidget);
      expect(find.text('66% covered · 1 of 1 must-haves'), findsOneWidget);
      expect(find.text('Back'), findsOneWidget);

      await tester.enterText(find.byType(TextField), '4');
      await tapVisible(tester, find.text('Next'));
      await tester.pumpAndSettle();
      expect(
        (backend.sentTo('POST $_interviews/answer').last.body!
            as Map)['number'],
        4,
      );
      // No review step: the coach writes the section and it's saved.
      expect(backend.sentTo('POST $_interviews/finish'), hasLength(1));
      expect(backend.sentTo('POST $_interviews/approve'), isEmpty);
      expect(find.text('Saved to Training'), findsOneWidget);
      expect(find.text('Structure and frequency.'), findsOneWidget);
      // Every core item is covered, so there's nothing to keep going on.
      expect(find.text('Keep going'), findsNothing);

      await tapVisible(tester, find.text('Done'));
      await tester.pumpAndSettle();
      expect(find.byType(InterviewScreen), findsNothing);
    });

    testWidgets('when the coach stops with core items open, it lists them '
        'and offers to keep going', (tester) async {
      final backend = FakeBackend();
      final training = backend.sections[3]['id'];
      var starts = 0;
      backend.handlers.addAll({
        'POST /api/v1/context/sections/$training/interview': (_) {
          starts++;
          return FakeBackend.json(
            200,
            starts == 1
                ? interview(backend, readyToDraft: true)
                : interview(backend, question: _split),
          );
        },
        'POST $_interviews/finish': (_) => FakeBackend.json(
          200,
          interview(
            backend,
            status: 'FINISHED',
            draft: {
              'bodyMd': '## Program',
              'covered': 'Not much yet.',
              'missing': 'Program structure.',
              'targets': <Object?>[],
            },
          ),
        ),
      });
      await openTraining(tester, backend);

      await tapVisible(tester, _interviewMe);
      await tester.pumpAndSettle();
      expect(find.text('Saved to Training'), findsOneWidget);
      expect(find.text('STILL OPEN'), findsOneWidget);
      expect(find.text('Program structure'), findsOneWidget);

      await tapVisible(tester, find.text('Keep going'));
      await tester.pumpAndSettle();
      expect(starts, 2);
      expect(find.text('How is your week split?'), findsOneWidget);
    });

    testWidgets('Skip and Pause are always there', (tester) async {
      final backend = FakeBackend();
      final training = backend.sections[3]['id'];
      backend.handlers.addAll({
        'POST /api/v1/context/sections/$training/interview': (_) =>
            FakeBackend.json(200, interview(backend, question: _split)),
        'POST $_interviews/control': (request) => FakeBackend.json(
          200,
          interview(
            backend,
            status: (request.body! as Map)['control'] == 'PAUSE'
                ? 'PAUSED'
                : 'ACTIVE',
            question: _sessions,
          ),
        ),
      });
      await openTraining(tester, backend);
      await tapVisible(tester, _interviewMe);
      await tester.pumpAndSettle();

      await tapVisible(tester, find.text('Skip this question'));
      await tester.pumpAndSettle();
      expect(backend.sentTo('POST $_interviews/control').single.body, {
        'control': 'SKIP',
        'questionId': 'q1',
      });
      expect(find.text('How many sessions a week?'), findsOneWidget);
      // A general question can still be not relevant, but has no item to end.
      expect(find.text('Skip this question'), findsOneWidget);
      expect(find.text('Not relevant'), findsOneWidget);
      expect(find.text("That's enough"), findsNothing);

      await tester.tap(find.byTooltip('Pause'));
      await tester.pumpAndSettle();
      expect(
        (backend.sentTo('POST $_interviews/control').last.body!
            as Map)['control'],
        'PAUSE',
      );
      expect(find.byType(InterviewScreen), findsNothing);
    });
  });

  group('list questions', () {
    testWidgets('left empty, it answers none', (tester) async {
      final backend = FakeBackend();
      final training = backend.sections[3]['id'];
      backend.handlers.addAll({
        'POST /api/v1/context/sections/$training/interview': (_) =>
            FakeBackend.json(200, interview(backend, question: _supplements)),
        'POST $_interviews/answer': (_) =>
            FakeBackend.json(200, interview(backend, question: _sessions)),
      });
      await openTraining(tester, backend);
      await tapVisible(tester, _interviewMe);
      await tester.pumpAndSettle();

      expect(find.text('Name'), findsOneWidget);
      expect(
        find.text('Nothing to list? Leave it empty and tap Next.'),
        findsOneWidget,
      );
      // No separate None to pick: an empty list is the answer.
      expect(find.widgetWithText(FilterChip, 'None'), findsNothing);

      await tapVisible(tester, find.text('Next'));
      await tester.pumpAndSettle();
      expect(backend.sentTo('POST $_interviews/answer').single.body, {
        'questionId': 'q3',
        'text': 'None',
      });
      expect(find.text('How many sessions a week?'), findsOneWidget);
    });

    testWidgets('sends the rows that are filled in', (tester) async {
      final backend = FakeBackend();
      final training = backend.sections[3]['id'];
      backend.handlers.addAll({
        'POST /api/v1/context/sections/$training/interview': (_) =>
            FakeBackend.json(200, interview(backend, question: _supplements)),
        'POST $_interviews/answer': (_) =>
            FakeBackend.json(200, interview(backend, question: _sessions)),
      });
      await openTraining(tester, backend);
      await tapVisible(tester, _interviewMe);
      await tester.pumpAndSettle();

      await tester.enterText(
        find.widgetWithText(TextField, 'Name'),
        'Creatine',
      );
      await tester.enterText(find.widgetWithText(TextField, 'Dose'), '5 g');
      await tapVisible(tester, find.text('Next'));
      await tester.pumpAndSettle();
      expect(backend.sentTo('POST $_interviews/answer').single.body, {
        'questionId': 'q3',
        'rows': ['Creatine · 5 g'],
      });
    });
  });

  group('derived targets (FR-CTX-06)', () {
    testWidgets('a suggested target can be confirmed', (tester) async {
      final backend = FakeBackend();
      final training = backend.sections[3];
      backend.sections[3]['bodyMd'] = 'Four sessions a week.';
      backend.targets.add({
        'id': 'ta000000-0000-4000-8000-000000000001',
        'sectionId': training['id'],
        'sectionType': 'training',
        'sectionTitle': 'Training',
        'name': 'Training sessions',
        'metric': 'training_sessions',
        'comparator': 'AT_LEAST',
        'value': 4,
        'valueHigh': null,
        'unit': 'sessions',
        'cadence': 'WEEKLY',
        'validFrom': null,
        'validTo': null,
        'rationale': 'Four sessions a week.',
        'status': 'PROPOSED',
        'origin': 'COACH',
        'version': 1,
        'sourceChanged': false,
        'summary': 'Training sessions: at least 4 sessions a week',
        'updatedAt': '2026-11-29T03:00:00Z',
      });
      backend.handlers['PATCH /api/v1/context/targets/ta000000-0000-4000-8000-000000000001'] =
          (request) {
            backend.targets.first.addAll({'status': 'CONFIRMED', 'version': 2});
            return FakeBackend.json(200, backend.targets.first);
          };
      await openTraining(tester, backend);

      await tester.scrollUntilVisible(
        find.text('Training sessions: at least 4 sessions a week'),
        200,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.text('Suggested'), findsOneWidget);
      await tapVisible(
        tester,
        find.text('Training sessions: at least 4 sessions a week'),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Confirm'));
      await tester.pumpAndSettle();

      expect(
        backend
            .sentTo(
              'PATCH /api/v1/context/targets/ta000000-0000-4000-8000-000000000001',
            )
            .single
            .body,
        {'expectedVersion': 1, 'status': 'CONFIRMED'},
      );
      expect(find.text('Confirmed'), findsOneWidget);
    });
  });

  group('upload (FR-INT-07)', () {
    testWidgets('pasted text comes back as proposals to accept', (
      tester,
    ) async {
      final backend = FakeBackend();
      final nutrition = backend.sections[4]['id'];
      Map<String, Object?> upload(String decision) => {
        'id': 'u1000000-0000-4000-8000-000000000001',
        'status': decision == 'PENDING' ? 'REVIEW' : 'DONE',
        'fileName': '',
        'unmapped': '',
        'createdAt': '2026-11-29T03:00:00Z',
        'proposals': [
          {
            'position': 0,
            'sectionId': nutrition,
            'sectionType': 'nutrition',
            'sectionTitle': 'Nutrition',
            'sectionHasText': false,
            'bodyMd': '- 2,400 kcal on training days',
            'summary': 'Calories on training days.',
            'items': [
              {
                'key': 'energy_approach',
                'label': 'Energy approach',
                'status': 'PARTIAL',
              },
            ],
            'decision': decision,
          },
        ],
      };
      backend.handlers.addAll({
        'POST /api/v1/context/uploads': (_) =>
            FakeBackend.json(201, upload('PENDING')),
        'POST /api/v1/context/uploads/u1000000-0000-4000-8000-000000000001/proposals/0/apply':
            (_) => FakeBackend.json(200, upload('APPLIED')),
      });
      await tester.pumpApp(backend: backend);
      await tester.skipSplash();
      await tester.tap(find.bySemanticsLabel('Profile'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Coach & AI'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Your coach'));
      await tester.pumpAndSettle();

      await tester.tap(find.byTooltip('Upload or paste'));
      await tester.pumpAndSettle();
      expect(find.byType(UploadScreen), findsOneWidget);
      await tester.enterText(find.byType(TextField), 'I eat 2,400 kcal.');
      await tester.pump();
      await tester.tap(find.text('Sort it into my sections'));
      await tester.pumpAndSettle();

      expect(backend.sentTo('POST /api/v1/context/uploads').single.body, {
        'text': 'I eat 2,400 kcal.',
      });
      expect(find.text('Covers: Energy approach'), findsOneWidget);
      await tapVisible(tester, find.text('Accept'));
      await tester.pumpAndSettle();

      expect(
        backend
            .sentTo(
              'POST /api/v1/context/uploads/u1000000-0000-4000-8000-000000000001/proposals/0/apply',
            )
            .single
            .body,
        {
          'bodyMd': '- 2,400 kcal on training days',
          'mode': 'REPLACE',
          'activate': false,
        },
      );
      expect(find.text('Added'), findsOneWidget);
      expect(find.text('Interview me about the gaps'), findsOneWidget);
    });

    testWidgets('a chosen file is sent whole, with its type', (tester) async {
      final backend = FakeBackend();
      backend.handlers['POST /api/v1/context/uploads'] = (_) =>
          FakeBackend.json(201, {
            'id': 'u2000000-0000-4000-8000-000000000001',
            'status': 'DONE',
            'fileName': 'letter.pdf',
            'unmapped': '',
            'createdAt': '2026-11-30T03:00:00Z',
            'proposals': <Object?>[],
          });
      final pdf = Uint8List.fromList(utf8.encode('%PDF-1.4 pretend'));
      var chosen = (name: 'letter.pdf', bytes: pdf);
      await tester.pumpApp(
        backend: backend,
        overrides: [
          chooseUploadFileProvider.overrideWithValue(() async => chosen),
        ],
      );
      await tester.skipSplash();
      await tester.tap(find.bySemanticsLabel('Profile'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Coach & AI'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Your coach'));
      await tester.pumpAndSettle();
      await tester.tap(find.byTooltip('Upload or paste'));
      await tester.pumpAndSettle();

      await tapVisible(tester, find.text('Choose a file'));
      await tester.pumpAndSettle();

      expect(backend.sentTo('POST /api/v1/context/uploads').single.body, {
        'contentBase64': base64Encode(pdf),
        'fileName': 'letter.pdf',
        'mediaType': 'application/pdf',
      });
      expect(
        find.text("Your coach didn't find anything for your sections in that."),
        findsOneWidget,
      );

      // A type the coach can't read never leaves the phone.
      await tester.pageBack();
      await tester.pumpAndSettle();
      await tester.tap(find.byTooltip('Upload or paste'));
      await tester.pumpAndSettle();
      chosen = (name: 'photo.png', bytes: pdf);
      await tapVisible(tester, find.text('Choose a file'));
      await tester.pumpAndSettle();
      expect(backend.sentTo('POST /api/v1/context/uploads'), hasLength(1));
      expect(
        find.text('Choose a PDF, Word, Markdown or text file.'),
        findsOneWidget,
      );
    });
  });
}
