import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coaching/usage_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

void main() {
  Map<String, Object?> usage({
    String state = 'OK',
    List<Map<String, Object?>>? tasks,
    List<Map<String, Object?>> cache = const [],
    List<Map<String, Object?>> months = const [],
    List<Map<String, Object?>> ownAi = const [],
  }) => {
    'month': '2026-11',
    'months': months,
    'totalCostAud': 3.4,
    'budget': {
      'limitAud': 80,
      'spentAud': 3.4,
      'percentUsed': 4,
      'state': state,
      'monthStart': '2026-11-01',
      'resetsOn': '2026-12-01',
    },
    'tasks':
        tasks ??
        [
          {
            'task': 'briefing',
            'calls': 4,
            'averageLatencyMs': 21000,
            'costAud': 2.1,
            'escalations': 0,
            'escalationRate': 0,
            'estimatesReused': 0,
          },
          {
            'task': 'post_log_feedback',
            'calls': 12,
            'averageLatencyMs': 2400,
            'costAud': 0.3,
            'escalations': 1,
            'escalationRate': 0.083,
            'estimatesReused': 2,
          },
        ],
    'cache': cache,
    'ownAi': ownAi,
  };

  Future<FakeBackend> openUsage(
    WidgetTester tester,
    Map<String, Object?> body,
  ) async {
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/usage'] = (_) => FakeBackend.json(200, body);
    await tester.pumpApp(backend: backend, advancedTools: true);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Help & advanced'));
    await tester.pumpAndSettle();
    // Below the fold on the test's small screen.
    await tester.ensureVisible(find.text('Usage'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Usage'));
    await tester.pumpAndSettle();
    expect(find.byType(UsageScreen), findsOneWidget);
    return backend;
  }

  testWidgets('shows the budget and spend by task (FR-AI-05, FR-SET-04)', (
    tester,
  ) async {
    await openUsage(tester, usage());

    expect(find.text('A\$3.40 of A\$80.00'), findsOneWidget);
    expect(find.text('Starts again on 2026-12-01.'), findsOneWidget);
    expect(find.text('Daily briefing'), findsOneWidget);
    expect(find.text('Reactions after logs'), findsOneWidget);
    expect(
      find.text('4 calls · 21.0 s each · 0% escalated · 0 reused'),
      findsOneWidget,
    );
    expect(
      find.text('12 calls · 2.4 s each · 8% escalated · 2 reused'),
      findsOneWidget,
    );
    expect(find.text('A\$3.40'), findsOneWidget);
  });

  testWidgets('calls on your own AI are shown apart, with no cost '
      '(FR-OWN-09)', (tester) async {
    tester.usePhoneScreen();
    await openUsage(
      tester,
      usage(
        ownAi: [
          {
            'provider': 'made-up',
            'providerLabel': 'Made-up AI',
            'model': 'made-up-large',
            'calls': 7,
            'inputTokens': 12000,
            'outputTokens': 900,
          },
        ],
      ),
    );
    final row = find.text('Made-up AI · made-up-large');
    await tester.scrollUntilVisible(
      row,
      200,
      scrollable: find
          .descendant(
            of: find.byType(UsageScreen),
            matching: find.byType(Scrollable),
          )
          .first,
    );
    expect(row, findsOneWidget);
    expect(find.text('7 calls'), findsOneWidget);
    expect(find.textContaining('Your provider bills you'), findsOneWidget);
  });

  testWidgets('a paused budget can be raised', (tester) async {
    final backend = await openUsage(tester, usage(state: 'PAUSED'));
    backend.handlers['PATCH /api/v1/settings'] = (_) =>
        FakeBackend.json(200, {'version': 1, 'settings': []});

    expect(
      find.textContaining('AI features are paused until 2026-12-01'),
      findsOneWidget,
    );
    await tester.tap(find.text('Change budget'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), '120');
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();

    final sent = backend.sentTo('PATCH /api/v1/settings').single.options.data;
    expect(sent is String ? jsonDecode(sent) : sent, {
      'ai.monthlyBudgetAud': 120,
    });
  });

  testWidgets('a month with no AI use says so', (tester) async {
    await openUsage(tester, usage(tasks: []));

    expect(find.text('No AI use this month yet.'), findsOneWidget);
  });

  testWidgets('shows what reusing estimates saved (FR-AI-05)', (tester) async {
    await openUsage(
      tester,
      usage(
        cache: [
          {
            'task': 'nutritionist',
            'hits': 0,
            'misses': 3,
            'hitRate': 0,
            'tokensSaved': 0,
            'savedAud': 0,
          },
          {
            'task': 'session_burn',
            'hits': 82,
            'misses': 79,
            'hitRate': 0.509,
            'tokensSaved': 286500,
            'savedAud': 2.68,
          },
        ],
      ),
    );

    await tester.scrollUntilVisible(
      find.text('SAVED BY REUSING ESTIMATES · THIS MONTH'),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.text('Food'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Gym session burns'),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.text('A\$2.68 saved'), findsOneWidget);
    expect(
      find.text('82 reused · 79 new · 51% reused · 287k tokens saved'),
      findsOneWidget,
    );
  });

  testWidgets('no savings card before anything could be reused', (
    tester,
  ) async {
    await openUsage(tester, usage());

    expect(find.textContaining('SAVED BY REUSING ESTIMATES'), findsNothing);
  });

  testWidgets('earlier months stay in the history when the budget starts again '
      '(FR-AI-05)', (tester) async {
    final backend = await openUsage(
      tester,
      usage(
        tasks: [],
        months: [
          {'month': '2026-12', 'calls': 0, 'costAud': 0, 'savedAud': 0},
          {'month': '2026-11', 'calls': 161, 'costAud': 12.3, 'savedAud': 2.7},
        ],
      ),
    );

    expect(find.text('BY MONTH'), findsOneWidget);
    expect(find.text('December 2026'), findsOneWidget);
    expect(find.text('November 2026'), findsOneWidget);
    expect(find.text('A\$12.30'), findsWidgets);
    expect(find.text('161 calls · A\$2.70 saved'), findsWidgets);
    expect(find.text('All time'), findsWidgets);

    await tester.tap(find.text('November 2026'));
    await tester.pumpAndSettle();
    expect(backend.sentTo('GET /api/v1/usage').last.options.queryParameters, {
      'month': '2026-11',
    });

    await tester.tap(
      find.descendant(
        of: find.byWidgetPredicate((widget) => widget is SegmentedButton),
        matching: find.text('All time'),
      ),
    );
    await tester.pumpAndSettle();
    expect(backend.sentTo('GET /api/v1/usage').last.options.queryParameters, {
      'allTime': true,
    });
  });
}
