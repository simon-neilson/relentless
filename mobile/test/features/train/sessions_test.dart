import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/train/session_edit_sheet.dart';
import 'package:relentless/features/train/session_range.dart';
import 'package:relentless/features/train/session_summary_screen.dart';
import 'package:relentless/features/train/sessions_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import '../../helpers/fake_training.dart';
import '../coaching/coach_fixtures.dart';

typedef Json = Map<String, Object?>;

/// Wednesday 2 December 2026, mid-morning.
DateTime _now() => DateTime(2026, 12, 2, 10);

const _pushId = '7a000000-0000-4000-8000-0000000000a1';

/// A finished session as `GET /workouts` lists it. Made-up figures.
Json _item(
  String id,
  String name,
  int week,
  String on, {
  required num volume,
  num? previous,
  int? kcal,
}) => {
  'id': id,
  'name': name,
  'weekNo': week,
  'status': 'FINISHED',
  'occurredOn': on,
  'startedAt': '${on}T07:00:00Z',
  'endedAt': '${on}T08:05:00Z',
  'volume': volume,
  'previousVolume': previous,
  'activeKcal': kcal,
};

final _sessions = [
  _item(
    _pushId,
    'Push',
    3,
    '2026-12-01',
    volume: 5300,
    previous: 5000,
    kcal: 312,
  ),
  _item(
    'pull-3',
    'Pull',
    3,
    '2026-11-27',
    volume: 4000,
    previous: 4100,
    kcal: 280,
  ),
  _item('push-2', 'Push', 2, '2026-11-24', volume: 5000, kcal: 300),
  _item('legs-2', 'Legs', 2, '2026-11-20', volume: 7000, kcal: 350),
];

/// Push in week 3, finished, with its summary and the log entry it made.
Json _finishedPush(String entryId) => pushWeek3()
  ..['id'] = _pushId
  ..['status'] = 'FINISHED'
  ..['startedAt'] = '2026-12-01T07:00:00Z'
  ..['endedAt'] = '2026-12-01T08:05:00Z'
  ..['occurredOn'] = '2026-12-01'
  ..['summary'] = {
    'durationMinutes': 65,
    'sets': 2,
    'percentChange': 6,
    'byExercise': [
      {
        'exerciseId': pushExercise(0)['exerciseId'],
        'name': 'Unilateral Bench Machine',
        'volume': 1403,
        'previousVolume': 2163.2,
        'percentChange': -35.1,
      },
    ],
    'records': <Object?>[],
    'activeKcal': 312,
    'kcalSource': 'WATCH',
    'activityEntryId': entryId,
    'blockComplete': false,
  };

void main() {
  group('the ranges (FR-TRN-25)', () {
    final wednesday = DateTime(2026, 12, 2);
    String days(SessionRange range, {int weekStart = DateTime.monday}) {
      final d = sessionDays(range, wednesday, weekStart: weekStart);
      return d == null
          ? 'all'
          : '${d.start.toIso8601String().substring(0, 10)} '
                '${d.end.toIso8601String().substring(0, 10)}';
    }

    test('weeks start on the week-start day', () {
      expect(days(SessionRange.thisWeek), '2026-11-30 2026-12-02');
      expect(days(SessionRange.lastWeek), '2026-11-23 2026-11-29');
      expect(
        days(SessionRange.thisWeek, weekStart: DateTime.sunday),
        '2026-11-29 2026-12-02',
      );
    });

    test('months, 90 days, the year and all', () {
      expect(days(SessionRange.thisMonth), '2026-12-01 2026-12-02');
      expect(days(SessionRange.lastMonth), '2026-11-01 2026-11-30');
      expect(days(SessionRange.last90Days), '2026-09-04 2026-12-02');
      expect(days(SessionRange.thisYear), '2026-01-01 2026-12-02');
      expect(days(SessionRange.all), 'all');
    });

    test('last month in January is December', () {
      final d = sessionDays(SessionRange.lastMonth, DateTime(2027, 1, 15))!;
      expect(d.start, DateTime(2026, 12));
      expect(d.end, DateTime(2026, 12, 31));
    });
  });

  group('Train → Sessions (FR-TRN-25)', () {
    late FakeLogBackend log;
    late Json entry;

    Future<FakeBackend> openSessionsWith(
      WidgetTester tester,
      FakeBackend backend,
    ) async {
      tester.usePhoneScreen();
      backend.serveLibrary();
      log = FakeLogBackend(backend);
      entry = log.food('Push · Week 3', kcal: 312, on: '2026-12-01')
        ..['kind'] = 'ACTIVITY'
        ..['source'] = 'WORKOUT';
      backend.handlers['GET /api/v1/workouts'] = (request) {
        final from = request.options.queryParameters['from'] as String?;
        final to = request.options.queryParameters['to'] as String?;
        return FakeBackend.json(200, {
          'workouts': [
            for (final s in _sessions)
              if (entry['deleted'] != true || s['id'] != _pushId)
                if ((from == null ||
                        (s['occurredOn']! as String).compareTo(from) >= 0) &&
                    (to == null ||
                        (s['occurredOn']! as String).compareTo(to) <= 0))
                  s,
          ],
        });
      };
      backend.handlers['GET /api/v1/workouts/$_pushId'] = (_) =>
          FakeBackend.json(200, _finishedPush(entry['id']! as String));
      backend.handlers['PATCH /api/v1/sets/${benchSetId(1)}'] = (_) =>
          FakeBackend.json(200, _finishedPush(entry['id']! as String));
      await tester.pumpApp(
        backend: backend,
        overrides: [clockProvider.overrideWithValue(_now)],
      );
      await tester.skipSplash();
      await tester.tap(find.text('Workout').last);
      await tester.settle();
      await tester.tapText('Sessions');
      expect(find.byType(SessionsScreen), findsOneWidget);
      return backend;
    }

    Future<FakeBackend> openSessions(WidgetTester tester) =>
        openSessionsWith(tester, FakeBackend());

    testWidgets('opens on this month, and the chips change the range', (
      tester,
    ) async {
      final backend = await openSessions(tester);

      expect(find.text('1 session'), findsOneWidget);
      expect(find.text('Push · Week 3'), findsOneWidget);
      // The row and the total.
      expect(find.text('5,300 kg'), findsNWidgets(2));
      expect(find.text('+6.0%'), findsOneWidget);
      expect(find.text('WEEK OF 30 NOV'), findsOneWidget);
      expect(
        backend.sentTo('GET /api/v1/workouts').last.options.queryParameters,
        {'from': '2026-12-01', 'to': '2026-12-02'},
      );

      await tester.ensureVisible(find.text('Last month'));
      await tester.pump();
      await tester.tap(find.text('Last month'));
      await tester.settle();
      expect(
        backend.sentTo('GET /api/v1/workouts').last.options.queryParameters,
        {'from': '2026-11-01', 'to': '2026-11-30'},
      );
      expect(find.text('3 sessions'), findsOneWidget);
      expect(find.text('WEEK OF 23 NOV'), findsOneWidget);
      expect(find.text('2 sessions · 9,000 kg'), findsOneWidget);
      expect(find.text('WEEK OF 16 NOV'), findsOneWidget);
      expect(find.text('−2.4%'), findsOneWidget);
      // 3 × 65 minutes, and the burns added up.
      expect(find.text('3:15 h'), findsOneWidget);
      expect(find.text('930 kcal'), findsOneWidget);

      await tester.ensureVisible(find.text('Last week'));
      await tester.pump();
      await tester.tap(find.text('Last week'));
      await tester.settle();
      expect(find.text('2 sessions'), findsWidgets);
    });

    testWidgets('a set of a past session can be fixed from its summary', (
      tester,
    ) async {
      final backend = await openSessions(tester);
      await tester.tap(find.text('Push · Week 3'));
      await tester.settle();

      final summary = tester.widget<SessionSummaryScreen>(
        find.byType(SessionSummaryScreen),
      );
      expect(summary.fromList, isTrue);
      expect(find.text('TUE 1 DEC'), findsOneWidget);
      expect(find.text('Edit session'), findsOneWidget);

      await tester.ensureVisible(find.text('98.2 × 8'));
      await tester.tap(find.text('98.2 × 8'));
      await tester.settle();
      expect(find.text('Set 1 · Unilateral Bench Machine'), findsOneWidget);
      expect(find.text('Last time: 98.2 × 7'), findsOneWidget);

      await tester.tap(find.bySemanticsLabel('Increase weight by 10 kg'));
      await tester.pump();
      await tester.tap(find.bySemanticsLabel('Decrease reps'));
      await tester.pump();
      await tester.tap(find.text('Save'));
      await tester.settle();

      expect(
        backend.sentTo('PATCH /api/v1/sets/${benchSetId(1)}').single.body,
        // From the version the server gave the set (D80).
        {'expectedVersion': 0, 'loadEntered': 108.2, 'reps': 7},
      );
      expect(find.text('Set saved'), findsOneWidget);

      // Every set change can be undone (FR-TRN-48, D61).
      await tester.tap(find.text('Undo'));
      await tester.settle();
      final back =
          backend.sentTo('PATCH /api/v1/sets/${benchSetId(1)}').last.body!
              as Map;
      expect(back['loadEntered'], 98.2);
      expect(back['reps'], 8);
    });

    testWidgets('a past session shows the review the coach already wrote, '
        'without asking again (FR-COACH-03)', (tester) async {
      final backend = FakeBackend();
      const reviewId = '7c0d1f00-0000-4000-8000-0000000000e1';
      backend.handlers['GET /api/v1/reviews'] = (request) {
        expect(request.options.queryParameters['sessionId'], _pushId);
        expect(request.options.queryParameters['task'], 'session_review');
        return FakeBackend.json(200, {
          'outputs': [
            {
              'id': reviewId,
              'task': 'session_review',
              'periodStart': '2026-12-01',
              'periodEnd': '2026-12-01',
              'subjectId': _pushId,
              'title': 'Push, week 3',
              'hasAlert': false,
              'startedAt': '2026-12-01T08:06:00Z',
            },
          ],
        });
      };
      backend.handlers['GET /api/v1/reviews/$reviewId'] = (_) =>
          FakeBackend.json(
            200,
            coachOutput(
              id: reviewId,
              task: 'session_review',
              body: '## Push, week 3\nBench moved up a rep {{stat:s1}}.',
            ),
          );
      await openSessionsWith(tester, backend);
      await tester.tap(find.text('Push · Week 3'));
      await tester.settle();

      expect(find.text("COACH'S REVIEW"), findsOneWidget);
      expect(find.textContaining('Bench moved up a rep'), findsOneWidget);
      expect(backend.sentTo('POST /api/v1/reviews/sessions/$_pushId'), isEmpty);
    });

    testWidgets('a past session with no review offers to ask for one', (
      tester,
    ) async {
      final backend = FakeBackend();
      backend.handlers['GET /api/v1/reviews'] = (_) =>
          FakeBackend.json(200, {'outputs': <Object?>[]});
      backend.handlers['POST /api/v1/reviews/sessions/$_pushId'] = (_) => sse([
        (
          'done',
          coachOutput(
            task: 'session_review',
            body: 'Steady session. Add a rep on the bench next time.',
          ),
        ),
      ]);
      await openSessionsWith(tester, backend);
      await tester.tap(find.text('Push · Week 3'));
      await tester.settle();

      expect(backend.sentTo('POST /api/v1/reviews/sessions/$_pushId'), isEmpty);
      await tester.ensureVisible(find.text('Ask your coach to review it'));
      await tester.tap(find.text('Ask your coach to review it'));
      await tester.settle();

      expect(
        backend.sentTo('POST /api/v1/reviews/sessions/$_pushId'),
        hasLength(1),
      );
      expect(find.textContaining('Add a rep on the bench'), findsOneWidget);
      expect(find.text('Ask your coach to review it'), findsNothing);
    });

    testWidgets(
      'Edit session deletes it through its log entry, after asking, with Undo',
      (tester) async {
        final backend = await openSessions(tester);
        await tester.tap(find.text('Push · Week 3'));
        await tester.settle();

        await tester.tap(find.text('Edit session'));
        await tester.settle();
        // Its name, type, times and notes, and Delete, which asks first.
        expect(find.byType(SessionEditSheet), findsOneWidget);
        await tester.scrollUntilVisible(
          find.byKey(const ValueKey('trainDeleteSession')),
          200,
          scrollable: find
              .descendant(
                of: find.byType(SessionEditSheet),
                matching: find.byType(Scrollable),
              )
              .first,
        );
        await tester.tap(find.byKey(const ValueKey('trainDeleteSession')));
        await tester.settle();
        expect(
          backend.sentTo('DELETE /api/v1/entries/${entry['id']}'),
          isEmpty,
        );
        await tester.tap(
          find.byKey(const ValueKey('trainConfirmDeleteSession')),
        );
        await tester.settle();

        expect(
          backend.sentTo('DELETE /api/v1/entries/${entry['id']}'),
          hasLength(1),
        );
        expect(find.byType(SessionsScreen), findsOneWidget);
        expect(find.text('Session deleted'), findsOneWidget);
        expect(find.text('Push · Week 3'), findsNothing);
        expect(find.text('No sessions in this range.'), findsOneWidget);

        // Undo brings the entry back, and the session with it.
        await tester.tap(find.text('Undo'));
        await tester.settle();
        expect(entry['deleted'], isFalse);
        expect(find.text('Push · Week 3'), findsOneWidget);
      },
    );
  });
}
