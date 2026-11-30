import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/health_connect/sync/health_sync_source.dart';
import 'package:relentless/features/settings/connection_health/connection_health_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_health_sync.dart';

/// The server's detailed check, everything working, with [change] applied.
Map<String, Object?> serverHealth([
  void Function(Map<String, Map<String, Object?>> byKey)? change,
]) {
  Map<String, Object?> service(
    String key, {
    String state = 'OK',
    String? reason,
    int? latencyMs = 40,
    String? model,
    int? percentUsed,
    String? resetsOn,
    String? lastSyncedAt,
  }) => {
    'key': key,
    'state': state,
    'reason': reason,
    'latencyMs': latencyMs,
    'model': model,
    'lastSyncedAt': lastSyncedAt,
    'percentUsed': percentUsed,
    'resetsOn': resetsOn,
  };
  final byKey = {
    'DATABASE': service('DATABASE', latencyMs: 12),
    'ENCRYPTION': service('ENCRYPTION', latencyMs: 85),
    'AI_SERVICE': service('AI_SERVICE', latencyMs: 310),
    'COACH': service('COACH', latencyMs: 310, model: 'Claude Opus 5.5'),
    'NUTRITIONIST': service(
      'NUTRITIONIST',
      latencyMs: 310,
      model: 'Claude Opus 5.5',
    ),
    'LOG_ASSISTANT': service(
      'LOG_ASSISTANT',
      latencyMs: 280,
      model: 'Claude Haiku 5.5',
    ),
    'AI_BUDGET': service(
      'AI_BUDGET',
      latencyMs: null,
      percentUsed: 12,
      resetsOn: '2026-12-01',
    ),
    'DEVICE_SYNC': service(
      'DEVICE_SYNC',
      state: 'OFF',
      reason: 'NEVER_SYNCED',
      latencyMs: null,
    ),
  };
  change?.call(byKey);
  return {
    'checkedAt': '2026-11-30T09:00:00Z',
    'services': byKey.values.toList(),
  };
}

void main() {
  late FakeHealthSyncSource health;

  setUp(() => health = FakeHealthSyncSource());

  Future<FakeBackend> open(
    WidgetTester tester, {
    Map<String, Object?>? details,
    void Function(FakeBackend backend)? setUpBackend,
    bool advancedTools = true,
  }) async {
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/health'] = (_) =>
        FakeBackend.json(200, details ?? serverHealth());
    setUpBackend?.call(backend);
    await tester.pumpApp(
      backend: backend,
      advancedTools: advancedTools,
      overrides: [healthSyncSourceProvider.overrideWithValue(health)],
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tapText('Settings');
    await tester.scrollUntilVisible(find.text('Connection health'), 200);
    backend.requests.clear();
    await tester.tapText('Connection health');
    expect(find.byType(ConnectionHealthScreen), findsOneWidget);
    return backend;
  }

  Future<void> show(WidgetTester tester, String text) => tester
      .scrollUntilVisible(find.textContaining(text), 200)
      .then((_) => tester.pumpAndSettle());

  testWidgets('leaves out model names and timings without advanced tools', (
    tester,
  ) async {
    await open(tester, advancedTools: false);

    await show(tester, 'Where everything you log is kept.');
    expect(find.textContaining('It answered in 12 ms.'), findsNothing);
    await show(tester, 'Reads what you type, say or photograph');
    expect(find.textContaining('Claude'), findsNothing);
  });

  testWidgets('times the server, then explains each service in plain English '
      '(FR-SET-05)', (tester) async {
    final backend = await open(tester);

    expect(backend.sentTo('GET /actuator/health'), hasLength(3));
    expect(backend.sentTo('GET /api/v1/health'), hasLength(1));
    expect(find.text("Everything's working"), findsOneWidget);
    expect(find.textContaining('Your phone reaches Relentless in'), findsOne);
    expect(
      find.text("You're signed in, so your data loads and saves."),
      findsOne,
    );
    await show(tester, 'Where everything you log is kept');
    expect(find.textContaining('It answered in 12 ms.'), findsOneWidget);
    await show(tester, 'Uses Claude Haiku 5.5');
    expect(
      find.textContaining('Reads what you type, say or photograph'),
      findsOne,
    );
    await show(tester, "12% of this month's AI budget used.");
    // Health Connect isn't connected: off, never an error, with a way in.
    await show(tester, 'Starts once Health Connect is connected.');
    expect(find.text('Not working'), findsNothing);
    expect(find.text('Connect'), findsOneWidget);
  });

  testWidgets('offline is neutral, and the server-side rows wait for it', (
    tester,
  ) async {
    final backend = await open(
      tester,
      setUpBackend: (backend) =>
          backend.handlers['GET /actuator/health'] = (request) =>
              throw DioException.connectionError(
                requestOptions: request.options,
                reason: 'No network',
              ),
    );

    expect(find.text("You're offline"), findsOneWidget);
    expect(backend.sentTo('GET /api/v1/health'), isEmpty);
    expect(find.text('Not working'), findsNothing);
    expect(find.text('Offline'), findsWidgets);
    await show(tester, 'Data encryption');
    expect(find.text("Checked when you're back online."), findsWidgets);
  });

  testWidgets('says what is waiting on the phone (NFR-UX-06)', (tester) async {
    await open(tester);

    await show(tester, 'Nothing waiting.');
    expect(find.text('Saved on phone'), findsOneWidget);
  });

  testWidgets('a paused budget and a missing model say what to do', (
    tester,
  ) async {
    await open(
      tester,
      details: serverHealth((byKey) {
        byKey['NUTRITIONIST']!
          ..['state'] = 'DOWN'
          ..['reason'] = 'MODEL_UNAVAILABLE';
        byKey['AI_BUDGET']!
          ..['state'] = 'ATTENTION'
          ..['reason'] = 'BUDGET_WARNING'
          ..['percentUsed'] = 85;
      }),
    );

    expect(find.text("Something isn't working"), findsOneWidget);
    await show(tester, "Its model, Claude Opus 5.5, isn't available");
    expect(find.text('Not working'), findsOneWidget);
    expect(find.textContaining('needs changing in the server'), findsOneWidget);
    await show(tester, "85% of this month's AI budget used.");
    expect(find.textContaining('until 1 Dec'), findsOneWidget);
    expect(find.text('Open Usage'), findsOneWidget);
  });

  testWidgets('a server in trouble is not reported as offline', (tester) async {
    await open(
      tester,
      setUpBackend: (backend) {
        backend.handlers['GET /actuator/health'] = (_) =>
            FakeBackend.json(503, {'status': 'DOWN'});
        backend.handlers['GET /api/v1/health'] = (_) =>
            FakeBackend.problem(503, 'Unavailable');
      },
    );

    expect(find.text("Something isn't working"), findsOneWidget);
    expect(
      find.text(
        'Your phone is online, but Relentless didn\'t answer properly.',
      ),
      findsOneWidget,
    );
    await show(tester, 'Data encryption');
    expect(
      find.text("Couldn't be checked, because the server didn't answer."),
      findsWidgets,
    );
  });
}
