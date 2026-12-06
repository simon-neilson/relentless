import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coaching/ask_or_log.dart';
import 'package:relentless/features/log/log_screen.dart';
import 'package:relentless/features/coaching/ask_screen.dart';
import 'package:relentless/features/coaching/coach_markdown.dart';
import 'package:relentless/features/trends/body_energy_chart.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import 'coach_fixtures.dart';

void main() {
  Future<void> openCoach(WidgetTester tester, FakeBackend backend) async {
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Coach, tab 5 of 5'));
    await tester.pumpAndSettle();
  }

  group('the daily briefing (FR-COACH-01)', () {
    testWidgets('on the first open of the day it is written and streams in', (
      tester,
    ) async {
      final backend = FakeBackend();
      serveCoach(backend);
      backend.handlers['POST /api/v1/briefings/today'] = (_) {
        // Once written, today's briefing is there to read.
        serveCoach(backend, today: todayBriefing(briefing: coachOutput()));
        return sse([
          ('phase', {'phase': 'CHECKING_DATA'}),
          ('text', {'delta': '## Headline\nTrend weight is down'}),
          ('done', coachOutput()),
        ]);
      };

      await openCoach(tester, backend);

      expect(backend.sentTo('POST /api/v1/briefings/today'), hasLength(1));
      expect(find.text('Headline'), findsOneWidget);
      expect(
        find.textContaining('Trend weight is down 0.6 kg'),
        findsOneWidget,
      );
      expect(find.text('Body and energy'), findsOneWidget);
      expect(find.text('2026-11-01 to 2026-11-28'), findsOneWidget);
    });

    testWidgets('an embedded chart draws the body and energy chart for its '
        'dates (FR-TRD-05)', (tester) async {
      final backend = FakeBackend();
      serveCoach(backend, today: todayBriefing(briefing: coachOutput()));

      await openCoach(tester, backend);

      final windows = backend
          .sentTo('GET /api/v1/trends/body-energy')
          .map((r) => r.options.queryParameters['window']);
      expect(windows, contains('range:2026-11-01..2026-11-28'));
      expect(find.byType(BodyEnergyChart), findsOneWidget);
      expect(find.text('Open in Trends'), findsOneWidget);
    });

    testWidgets("the figures' sources open from under the text "
        '(FR-COACH-06)', (tester) async {
      final backend = FakeBackend();
      serveCoach(backend, today: todayBriefing(briefing: coachOutput()));

      await openCoach(tester, backend);
      expect(backend.sentTo('POST /api/v1/briefings/today'), isEmpty);
      // The markers are kept out of the text the user reads.
      expect(find.textContaining('{{'), findsNothing);
      expect(find.textContaining('0.6 kg this week'), findsOneWidget);
      expect(find.text('Protein floor is 160 g.'), findsOneWidget);
      await tester.ensureVisible(find.text('Where the figure comes from'));
      // Clear of the mic button and the tab bar.
      await tester.drag(find.byType(Scrollable).first, const Offset(0, -200));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Where the figure comes from'));
      await tester.pumpAndSettle();

      // In plain words: what it is and where it comes from, never the tool.
      expect(find.text('Weight trend, change'), findsOneWidget);
      expect(find.text('weight.trend · delta · last 7 days'), findsNothing);
      expect(find.text('-0.6 kg'), findsOneWidget);
      expect(find.text('From your scales, or logged by you'), findsOneWidget);
      expect(find.text('Data on 86% of days'), findsOneWidget);
      expect(
        find.text('Measured, weighed or recorded by a device'),
        findsOneWidget,
      );
    });

    testWidgets('figures the coach could not check are explained in the same '
        'sheet', (tester) async {
      final backend = FakeBackend();
      serveCoach(
        backend,
        today: todayBriefing(briefing: coachOutput(uncited: ['12 sessions'])),
      );

      await openCoach(tester, backend);
      final line = find.text(
        "One figure here couldn't be checked against "
        'your data.',
      );
      await tester.ensureVisible(line);
      await tester.drag(find.byType(Scrollable).first, const Offset(0, -200));
      await tester.pumpAndSettle();
      await tester.tap(line);
      await tester.pumpAndSettle();

      expect(
        find.textContaining("so the app couldn't check them"),
        findsOneWidget,
      );
      expect(find.text('• 12 sessions'), findsOneWidget);
    });

    testWidgets('says when it was written, and offers to write it again once '
        'it is old', (tester) async {
      final backend = FakeBackend();
      serveCoach(
        backend,
        today: todayBriefing(
          briefing: coachOutput(staleAt: '2026-11-29T22:01:00Z'),
        ),
      );
      backend.handlers['POST /api/v1/briefings/today'] = (_) =>
          sse([('done', coachOutput())]);

      await openCoach(tester, backend);

      expect(find.textContaining('Written '), findsOneWidget);
      expect(find.textContaining('days old'), findsOneWidget);
      await tester.tap(find.text('Refresh'));
      await tester.pumpAndSettle();

      final sent = backend.sentTo('POST /api/v1/briefings/today');
      expect(sent, hasLength(1));
      expect(sent.single.options.queryParameters['regenerate'], isTrue);
    });

    testWidgets('trying again after a failed rewrite writes a new one, not '
        'the old one', (tester) async {
      final backend = FakeBackend();
      serveCoach(
        backend,
        today: todayBriefing(
          briefing: coachOutput(staleAt: '2026-11-29T22:01:00Z'),
        ),
      );
      var calls = 0;
      backend.handlers['POST /api/v1/briefings/today'] = (_) => calls++ == 0
          // The stream ends without done or error: the connection dropped.
          ? sse([
              ('phase', {'phase': 'THINKING'}),
            ])
          : sse([('done', coachOutput())]);

      await openCoach(tester, backend);
      await tester.tap(find.text('Refresh'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Try again'));
      await tester.pumpAndSettle();

      final sent = backend.sentTo('POST /api/v1/briefings/today');
      expect(sent, hasLength(2));
      expect(
        sent.map((r) => r.options.queryParameters['regenerate']),
        everyElement(isTrue),
      );
    });

    testWidgets(
      'a briefing that is not old yet only says when it was written',
      (tester) async {
        final backend = FakeBackend();
        serveCoach(
          backend,
          today: todayBriefing(
            briefing: coachOutput(staleAt: '2999-01-01T00:00:00Z'),
          ),
        );

        await openCoach(tester, backend);

        expect(find.textContaining('Written '), findsOneWidget);
        expect(find.textContaining(' old'), findsNothing);
        expect(find.text('Refresh'), findsNothing);
      },
    );

    testWidgets('without consent to AI processing it says what to do', (
      tester,
    ) async {
      final backend = FakeBackend();
      serveCoach(
        backend,
        today: todayBriefing(availability: 'AI_CONSENT_NEEDED'),
      );

      await openCoach(tester, backend);

      expect(find.textContaining('agreement to AI processing'), findsOneWidget);
      expect(find.text('Open Data & privacy'), findsOneWidget);
      expect(backend.sentTo('POST /api/v1/briefings/today'), isEmpty);
    });

    testWidgets('a paused budget says when the coach is back (FR-SET-04)', (
      tester,
    ) async {
      final backend = FakeBackend();
      serveCoach(backend, today: todayBriefing(availability: 'BUDGET_PAUSED'));

      await openCoach(tester, backend);

      expect(find.textContaining('paused until 2026-12-01'), findsOneWidget);
    });

    testWidgets('at 80% of the budget the user is warned', (tester) async {
      final backend = FakeBackend();
      serveCoach(
        backend,
        today: todayBriefing(briefing: coachOutput(), budgetState: 'WARNING'),
      );

      await openCoach(tester, backend);

      expect(
        find.text("You've used 82% of this month's AI budget."),
        findsOneWidget,
      );
    });

    testWidgets('a medical alert comes first (FR-COACH-08)', (tester) async {
      final backend = FakeBackend();
      serveCoach(
        backend,
        today: todayBriefing(
          briefing: coachOutput(
            alerts: [
              {
                'level': 'URGENT',
                'signs': 'chest pain',
                'advice': 'Get checked before you train.',
                'careLine': 'If this is happening now, call 000.',
              },
            ],
          ),
        ),
      );

      await openCoach(tester, backend);

      expect(find.text('Get medical help'), findsOneWidget);
      expect(find.text('If this is happening now, call 000.'), findsOneWidget);
      final alertTop = tester.getTopLeft(find.text('Get medical help')).dy;
      final textTop = tester.getTopLeft(find.text('Headline')).dy;
      expect(alertTop, lessThan(textTop));
    });

    testWidgets('a failed stream offers to try again', (tester) async {
      final backend = FakeBackend();
      serveCoach(backend);
      backend.handlers['POST /api/v1/briefings/today'] = (_) => sse([
        (
          'error',
          {'code': 'TIMEOUT', 'message': 'The coach took too long. Try again.'},
        ),
      ]);

      await openCoach(tester, backend);

      expect(find.text('The coach took too long. Try again.'), findsOneWidget);
      expect(find.text('Try again'), findsOneWidget);
    });
  });

  group('ask anything (FR-COACH-05)', () {
    testWidgets('a question is answered, and a follow-up carries on', (
      tester,
    ) async {
      final backend = FakeBackend();
      serveCoach(backend, today: todayBriefing(briefing: coachOutput()));
      var asked = 0;
      backend.handlers['POST /api/v1/coach/questions'] = (_) {
        asked++;
        return sse([
          (
            'done',
            coachOutput(
              id: '7c0d1f00-0000-4000-8000-00000000000$asked',
              task: 'ask',
              question: 'Are eggs OK?',
              body: asked == 1
                  ? 'Yes, eggs suit your plan.'
                  : 'Two or three a day.',
            ),
          ),
        ]);
      };

      await openCoach(tester, backend);
      // The list builds lazily: scroll down past the briefing to the question box.
      await tester.scrollUntilVisible(
        find.byType(TextField),
        300,
        scrollable: find
            .byWidgetPredicate(
              (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
            )
            .first,
      );
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).first, 'Are eggs OK?');
      await tester.tap(find.byTooltip('Send'));
      await tester.pumpAndSettle();

      expect(find.byType(AskScreen), findsOneWidget);
      expect(find.text('Are eggs OK?'), findsOneWidget);
      expect(find.text('Yes, eggs suit your plan.'), findsOneWidget);

      await tester.enterText(find.byType(TextField).last, 'How many?');
      await tester.tap(find.byTooltip('Send').last);
      await tester.pumpAndSettle();

      expect(find.text('Two or three a day.'), findsOneWidget);
      final followUp = backend.sentTo('POST /api/v1/coach/questions').last;
      expect(followUp.options.data, {
        'question': 'How many?',
        'followUpOf': '7c0d1f00-0000-4000-8000-000000000001',
      });
    });
  });

  group('one question, one call', () {
    testWidgets('a follow-up waits for the answer it follows', (tester) async {
      final backend = FakeBackend();
      serveCoach(backend, today: todayBriefing(briefing: coachOutput()));
      final reply = Completer<void>();
      var asked = 0;
      backend.slowHandlers['POST /api/v1/coach/questions'] = (_) async {
        asked++;
        if (asked == 1) await reply.future;
        return sse([
          (
            'done',
            coachOutput(
              id: '7c0d1f00-0000-4000-8000-00000000000$asked',
              task: 'ask',
              question: 'Are eggs OK?',
              body: asked == 1
                  ? 'Yes, eggs suit your plan.'
                  : 'Two or three a day.',
            ),
          ),
        ]);
      };

      await openCoach(tester, backend);
      await tester.scrollUntilVisible(
        find.byType(TextField),
        300,
        scrollable: find
            .byWidgetPredicate(
              (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
            )
            .first,
      );
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).first, 'Are eggs OK?');
      // A double tap asks once.
      await tester.tap(find.byTooltip('Send'));
      await tester.tap(find.byTooltip('Send'), warnIfMissed: false);
      for (var i = 0; i < 10; i++) {
        await tester.pump(const Duration(milliseconds: 100));
      }
      expect(find.byType(AskScreen), findsOneWidget);
      expect(backend.sentTo('POST /api/v1/coach/questions'), hasLength(1));

      // While the answer is still being written, a follow-up isn't sent.
      await tester.enterText(find.byType(TextField).last, 'How many?');
      await tester.tap(find.byTooltip('Send').last, warnIfMissed: false);
      await tester.testTextInput.receiveAction(TextInputAction.send);
      await tester.pump(const Duration(milliseconds: 100));
      expect(backend.sentTo('POST /api/v1/coach/questions'), hasLength(1));

      reply.complete();
      await tester.pumpAndSettle();
      expect(find.text('Yes, eggs suit your plan.'), findsOneWidget);

      // Once it's written, the follow-up carries on from it.
      await tester.tap(find.byTooltip('Send').last);
      await tester.pumpAndSettle();
      expect(find.text('Two or three a day.'), findsOneWidget);
      final followUp = backend.sentTo('POST /api/v1/coach/questions').last;
      expect(followUp.options.data, {
        'question': 'How many?',
        'followUpOf': '7c0d1f00-0000-4000-8000-000000000001',
      });
    });
  });

  group('Coach answers, Log records (FR-NLI-10)', () {
    test('questions are told from things to record', () {
      for (final question in [
        'Are eggs OK',
        "how's my waist",
        'How’s my week going',
        'Should I eat more on gym days',
        'protein today?',
      ]) {
        expect(looksLikeQuestion(question), isTrue, reason: question);
      }
      for (final log in ['2 eggs and toast', 'Ran 5k', 'weighed 82.4']) {
        expect(looksLikeQuestion(log), isFalse, reason: log);
      }
    });

    Future<FakeBackend> typeToCoach(WidgetTester tester, String text) async {
      final backend = FakeBackend();
      serveCoach(backend);
      await openCoach(tester, backend);
      await tester.scrollUntilVisible(
        find.byType(TextField),
        300,
        scrollable: find
            .byWidgetPredicate(
              (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
            )
            .first,
      );
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).first, text);
      await tester.tap(find.byTooltip('Send'));
      await tester.pumpAndSettle();
      return backend;
    }

    testWidgets('something to record is offered to Log', (tester) async {
      final backend = await typeToCoach(tester, '2 eggs and toast');

      expect(find.text('Log this?'), findsOneWidget);
      await tester.tap(find.text('Log it'));
      await tester.settle();

      expect(find.byType(LogScreen), findsOneWidget);
      expect(backend.sentTo('POST /api/v1/coach/questions'), isEmpty);
    });

    testWidgets('and can still be asked', (tester) async {
      final backend = await typeToCoach(tester, '2 eggs and toast');

      await tester.tap(find.text('Ask your coach about it'));
      await tester.pumpAndSettle();

      expect(find.byType(AskScreen), findsOneWidget);
      expect(backend.sentTo('POST /api/v1/coach/questions'), hasLength(1));
    });
  });

  test('chart lines are split out of the text', () {
    final parts = CoachMarkdown.parts(
      'Intro.\n\n{{chart:body-energy from=2026-11-01 to=2026-11-28}}\n\nAfter.',
    );

    expect(parts, hasLength(3));
    expect((parts[1] as ChartMarker).from, '2026-11-01');
    expect(parts[2], 'After.');
  });
}
