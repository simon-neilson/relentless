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
  }) => {
    'month': '2026-11',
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
  };

  Future<FakeBackend> openUsage(
    WidgetTester tester,
    Map<String, Object?> body,
  ) async {
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/usage'] = (_) => FakeBackend.json(200, body);
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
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
}
