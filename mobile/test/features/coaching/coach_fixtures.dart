import 'dart:convert';

import 'package:dio/dio.dart';

import '../../helpers/fake_backend.dart';

/// A coaching output as the backend sends it. Synthetic, not anyone's data.
Map<String, Object?> coachOutput({
  String id = '7c0d1f00-0000-4000-8000-000000000001',
  String task = 'briefing',
  String status = 'READY',
  String body =
      '## Headline\nTrend weight is down 0.6 kg {{stat:s1}} this week.\n\n'
      '{{chart:body-energy from=2026-11-01 to=2026-11-28}}\n\n'
      'Protein floor is 160 g {{ctx:nutrition}}.',
  String? question,
  List<Map<String, Object?>> alerts = const [],
  List<String> uncited = const [],
  String? staleAt,
}) => {
  'id': id,
  'task': task,
  'status': status,
  'periodStart': '2026-11-29',
  'periodEnd': '2026-11-29',
  'subjectId': null,
  'question': question,
  'bodyMd': body,
  'stats': [
    {
      'id': 's1',
      'tool': 'get_stats',
      'label': 'weight.trend · delta · last 7 days',
      'input': {'metric': 'weight.trend'},
      'value': -0.6,
      'unit': 'kg',
      'from': '2026-11-22',
      'to': '2026-11-28',
      'coverage': 0.86,
      'provenanceMix': {'precise': 1.0, 'estimated': 0.0, 'reconstructed': 0.0},
      'result': {'value': -0.6, 'label': 'Weight trend'},
      'name': 'Weight trend, change',
      'origin': 'From your scales, or logged by you',
      'quality': 'MEASURED',
    },
  ],
  'alerts': alerts,
  'charts': [
    {'kind': 'body-energy', 'from': '2026-11-01', 'to': '2026-11-28'},
  ],
  'proposals': <String>[],
  'uncitedFigures': uncited,
  'failure': null,
  'startedAt': '2026-11-29T20:00:00Z',
  'finishedAt': '2026-11-29T20:01:00Z',
  'staleAt': staleAt,
};

Map<String, Object?> todayBriefing({
  Map<String, Object?>? briefing,
  String availability = 'AVAILABLE',
  String budgetState = 'OK',
}) => {
  'date': '2026-11-29',
  'briefing': briefing,
  'availability': availability,
  'budget': {
    'limitAud': 80,
    'spentAud': budgetState == 'WARNING' ? 66 : 4,
    'percentUsed': budgetState == 'WARNING' ? 82 : 5,
    'state': budgetState,
    'monthStart': '2026-11-01',
    'resetsOn': '2026-12-01',
  },
};

/// A Server-Sent Events response: each event is (name, data).
ResponseBody sse(List<(String, Object)> events) => ResponseBody.fromString(
  [
    for (final (name, data) in events)
      'event:$name\ndata:${jsonEncode(data)}\n\n',
  ].join(),
  200,
  headers: {
    Headers.contentTypeHeader: ['text/event-stream'],
  },
);

/// The coach's endpoints, with nothing written yet.
void serveCoach(
  FakeBackend backend, {
  Map<String, Object?>? today,
  List<Map<String, Object?>> questions = const [],
  List<Map<String, Object?>> reviews = const [],
}) {
  backend.handlers.addAll({
    'GET /api/v1/briefings/today': (_) =>
        FakeBackend.json(200, today ?? todayBriefing()),
    'GET /api/v1/reviews': (_) => FakeBackend.json(200, {'outputs': reviews}),
    'GET /api/v1/coach/questions': (_) =>
        FakeBackend.json(200, {'outputs': questions}),
  });
}
