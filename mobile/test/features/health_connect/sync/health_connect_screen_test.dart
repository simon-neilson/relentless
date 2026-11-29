import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';
import 'package:relentless/features/health_connect/sync/background_sync.dart';
import 'package:relentless/features/health_connect/sync/hc_records.dart';
import 'package:relentless/features/health_connect/sync/health_connect_screen.dart';
import 'package:relentless/features/health_connect/sync/health_sync_source.dart';
import 'package:relentless/features/health_connect/sync/sync_types.dart';
import 'package:relentless/ui/section_label.dart';

import '../../../helpers/app_harness.dart';
import '../../../helpers/fake_backend.dart';
import '../../../helpers/fake_health_sync.dart';

/// The Health Connect screen in Settings (FR-DEV-01, FR-DEV-02, FR-DEV-07,
/// FR-DEV-08), against a fake Health Connect and a fake API.
void main() {
  late FakeHealthSyncSource health;
  late FakeSyncScheduler scheduler;

  setUp(() {
    health = FakeHealthSyncSource();
    scheduler = FakeSyncScheduler();
  });

  Map<String, Object?> type(
    String key, {
    bool enabled = true,
    String health = 'OK',
    int count = 0,
    String? error,
    String? token,
  }) => {
    'key': key,
    'record': '${key}Record',
    'storedAs': 'MEASUREMENT',
    'aggregation': 'LATEST',
    'defaultState': 'ENABLED',
    'enabled': enabled,
    'importable': true,
    'claudeSees': true,
    'retentionDays': null,
    'unit': null,
    'measurementType': null,
    'health': health,
    'lastSyncedAt': null,
    'lastArrivedAt': count > 0 ? '2026-11-28T21:00:00Z' : null,
    'count': count,
    'countLast7Days': count,
    'lastError': error,
    'lastErrorAt': null,
    'changeToken': token,
  };

  /// Serves the sync endpoints, keeping what the app sends.
  FakeBackend withSync(List<Map<String, Object?>> types, {String? synced}) {
    final backend = FakeBackend();
    Map<String, Object?> status() => {
      'lastSyncedAt': synced,
      'registryVersion': 1,
      'types': types,
      'syncedMeasurementTypes': ['weight'],
      'backgroundIntervalMinutes': 60,
      'historyDays': 365,
      'hrRawRetentionDays': 30,
    };
    backend.handlers.addAll({
      'GET /api/v1/sync/status': (_) => FakeBackend.json(200, status()),
      'POST /api/v1/sync/health-connect': (_) => FakeBackend.json(200, {
        'created': 3,
        'updated': 1,
        'unchanged': 0,
        'deleted': 0,
        'merged': 0,
        'attached': 0,
        'skipped': 0,
      }),
      'DELETE /api/v1/sync/health-connect': (_) =>
          FakeBackend.json(200, {'dataDeleted': true, 'deletedRecords': 4}),
    });
    for (final t in types) {
      backend.handlers['PATCH /api/v1/sync/types/${t['key']}'] = (request) {
        t['enabled'] = (request.body! as Map)['enabled'];
        return FakeBackend.json(200, status());
      };
    }
    return backend;
  }

  Future<void> open(
    WidgetTester tester,
    FakeBackend backend, {
    bool connected = false,
  }) async {
    await tester.pumpApp(
      backend: backend,
      healthConnected: connected,
      overrides: [
        healthSyncSourceProvider.overrideWithValue(health),
        backgroundSyncSchedulerProvider.overrideWithValue(scheduler),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tapText('Settings');
    await tester.tapText('Health Connect');
    expect(find.byType(HealthConnectScreen), findsOneWidget);
  }

  List<RequestOptions> sent(FakeBackend backend, String key) => [
    for (final r in backend.requests)
      if (r.key == key) r.options,
  ];

  testWidgets('explains each type it wants, then asks for just those', (
    tester,
  ) async {
    final backend = withSync([
      type('steps'),
      type('weight'),
      type('hydration', enabled: false, health: 'OFF'),
    ]);
    await open(tester, backend);

    expect(find.byType(SectionLabel), findsOneWidget);
    expect(find.text('Weigh-ins from a connected scale'), findsOneWidget);
    expect(find.text('Water you log in other apps'), findsNothing);

    await tester.tapText('Connect Health Connect');

    expect(health.asked, [SyncType.steps, SyncType.weight]);
    expect(scheduler.scheduled, const Duration(minutes: 60));
    expect(sent(backend, 'POST /api/v1/sync/health-connect'), isNotEmpty);
    expect(find.text('Sync now'), findsOneWidget);
    expect(find.text('3 new and 1 changed in the last sync'), findsOneWidget);
  });

  testWidgets(
    'shows each type, warns when one stops arriving, and switches them',
    (tester) async {
      final backend = withSync([
        type('steps', health: 'STALE', count: 40),
        type('sleep', health: 'ERROR', error: 'rate_limited', count: 2),
        type('weight', count: 12),
      ], synced: '2026-11-28T21:00:00Z');
      await open(tester, backend, connected: true);

      expect(find.textContaining('Steps usually arrive'), findsOneWidget);
      expect(
        find.textContaining("Couldn't read it (rate_limited)"),
        findsOneWidget,
      );
      expect(find.textContaining('12 synced, 12 this week'), findsOneWidget);

      await tester.tap(find.text('Weight'));
      await tester.pumpAndSettle();

      final patch = sent(backend, 'PATCH /api/v1/sync/types/weight').single;
      expect(patch.data, contains('"enabled":false'));
    },
  );

  testWidgets('disconnecting can delete the data, and stops reading', (
    tester,
  ) async {
    final backend = withSync([type('steps', count: 3)]);
    await open(tester, backend, connected: true);

    await tester.scrollUntilVisible(
      find.text('Disconnect Health Connect'),
      200,
    );
    await tester.tapText('Disconnect Health Connect');
    await tester.tapText('Disconnect and delete it');

    final delete = sent(backend, 'DELETE /api/v1/sync/health-connect').single;
    expect(delete.queryParameters['deleteData'], true);
    expect(health.revoked, isTrue);
    expect(scheduler.cancelled, isTrue);
    expect(find.text('Connect Health Connect'), findsOneWidget);
  });

  testWidgets('offers Health Connect when the phone does not have it', (
    tester,
  ) async {
    health.available = HealthConnectAvailability.notInstalled;
    await open(tester, withSync([type('steps')]));

    expect(find.text('Get Health Connect'), findsOneWidget);
    expect(find.text('Connect Health Connect'), findsNothing);
  });

  testWidgets('a connected phone syncs when the app opens', (tester) async {
    final backend = withSync([type('weight')]);
    health.readings.add(
      HcReading(
        id: 'w-1',
        type: 'weight',
        at: DateTime(2026, 11, 29, 7),
        value: 101.4,
      ),
    );
    await tester.pumpApp(
      backend: backend,
      healthConnected: true,
      overrides: [
        healthSyncSourceProvider.overrideWithValue(health),
        backgroundSyncSchedulerProvider.overrideWithValue(scheduler),
      ],
    );
    await tester.skipSplash();

    final posts = sent(backend, 'POST /api/v1/sync/health-connect');
    expect(posts, hasLength(1));
    expect(posts.single.data, contains('"externalId":"w-1"'));
  });
}
