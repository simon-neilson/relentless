import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:relentless/features/train/session_summary_screen.dart';
import 'package:relentless/features/train/train_screen.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';
import '../coaching/coach_fixtures.dart';

/// The finished session's summary (FR-TRN-13) with the coach's review
/// (FR-COACH-03). Made-up figures.
void main() {
  const review = 'POST /api/v1/reviews/sessions/$workoutId';

  Future<FakeBackend> openSummary(
    WidgetTester tester,
    ResponseBody Function(FakeRequest request) reply,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveTraining();
    backend.handlers['GET /api/v1/workouts/$workoutId'] = (_) =>
        FakeBackend.json(200, {
          ...pushWeek3(),
          'status': 'FINISHED',
          'endedAt': '2026-11-29T08:14:00Z',
          'summary': {
            'durationMinutes': 62,
            'sets': 18,
            'percentChange': 0.6,
            'byExercise': <Object>[],
            'records': <Object>[],
            'blockComplete': false,
          },
        });
    backend.handlers[review] = reply;
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Train').last);
    await tester.settle();
    unawaited(
      GoRouter.of(tester.element(find.byType(TrainScreen)))
          .push(AppRoutes.trainSummary(workoutId)),
    );
    await tester.settle();
    expect(find.byType(SessionSummaryScreen), findsOneWidget);
    return backend;
  }

  testWidgets('the coach reviews the session as the summary opens', (
    tester,
  ) async {
    final backend = await openSummary(
      tester,
      (_) => sse([
        ('phase', {'phase': 'CHECKING_DATA'}),
        (
          'done',
          coachOutput(
            task: 'session_review',
            body: 'Bench moved well: 98.2 × 8 beat last week.',
          ),
        ),
      ]),
    );

    await tester.scrollUntilVisible(find.text("COACH'S REVIEW"), 200);
    expect(
      find.textContaining('Bench moved well', findRichText: true),
      findsOneWidget,
    );
    expect(backend.sentTo(review), hasLength(1));
    expect(backend.sentTo(review).single.options.queryParameters, isEmpty);
  });

  testWidgets('a review that fails can be written again', (tester) async {
    var calls = 0;
    await openSummary(tester, (_) {
      calls++;
      return calls == 1
          ? sse([
              (
                'error',
                {
                  'code': 'TIMEOUT',
                  'message': 'The coach took too long. Try again.',
                },
              ),
            ])
          : sse([
              (
                'done',
                coachOutput(task: 'session_review', body: 'A solid session.'),
              ),
            ]);
    });

    await tester.scrollUntilVisible(find.text('Try again'), 200);
    await tester.tap(find.text('Try again'));
    await tester.settle();

    expect(
      find.textContaining('A solid session.', findRichText: true),
      findsOneWidget,
    );
    expect(calls, 2);
  });
}
