import 'package:dio/dio.dart';
import 'package:material_ui/material_ui.dart'
    show
        LinearProgressIndicator,
        Scrollable,
        SwitchListTile,
        TextField,
        ValueKey;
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
    bool ignored = false,
    List<Map<String, Object?>> sources = const [],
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
    'ignored': ignored,
    'quietAfterHours': 36,
    'sources': sources,
  };

  Map<String, Object?> watch(String last) => {
    'device': 'SM-R960',
    'app': 'com.sec.android.app.shealth',
    'firstArrivedAt': '2026-09-01T00:00:00Z',
    'lastArrivedAt': last,
    'name': 'Galaxy Watch',
  };

  /// Serves the sync endpoints, keeping what the app sends. [days] are M4's
  /// effective values, and [overrides] the day's corrections.
  FakeBackend withSync(
    List<Map<String, Object?>> types, {
    String? synced,
    List<Map<String, Object?>> days = const [],
    List<Map<String, Object?>> overrides = const [],
  }) {
    final backend = FakeBackend();
    backend.handlers.addAll({
      'GET /api/v1/effective': (_) => FakeBackend.json(200, days),
      'GET /api/v1/overrides': (_) =>
          FakeBackend.json(200, {'overrides': overrides}),
      'POST /api/v1/overrides': (_) =>
          FakeBackend.json(201, {'changesetId': 'c-1', 'override': null}),
      for (final o in overrides)
        'DELETE /api/v1/overrides/${o['id']}': (_) =>
            FakeBackend.json(200, {'changesetId': 'c-2', 'override': null}),
    });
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
    await tester.tapText('Apps & devices');
    await tester.tapText('Health Connect');
    expect(find.byType(HealthConnectScreen), findsOneWidget);
  }

  /// Back to the top of the screen's list, where the sync's outcome shows.
  Future<void> toTop(WidgetTester tester) async {
    await tester.drag(find.byType(Scrollable).last, const Offset(0, 3000));
    await tester.pumpAndSettle();
  }

  List<RequestOptions> sent(FakeBackend backend, String key) => [
    for (final r in backend.requests)
      if (r.key == key) r.options,
  ];

  testWidgets('stays connected when asking for history fails after reading '
      'was allowed', (tester) async {
    health.historyFails = true;
    final backend = withSync([type('steps'), type('sleep')]);
    await open(tester, backend);

    await tester.tapText('Connect Health Connect');
    await tester.pumpAndSettle();

    expect(find.text('Sync now'), findsOneWidget);
    expect(scheduler.scheduled, const Duration(minutes: 60));
  });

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

      expect(
        find.textContaining("Steps hasn't come in since 28 Nov."),
        findsOneWidget,
      );
      await tester.scrollUntilVisible(
        find.textContaining("Couldn't read it (rate_limited)"),
        200,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.textContaining('12 synced, 12 this week'), findsOneWidget);

      final weight = find.widgetWithText(SwitchListTile, 'Weight');
      await tester.ensureVisible(weight);
      await tester.pumpAndSettle();
      await tester.tap(weight);
      await tester.pumpAndSettle();

      final patch = sent(backend, 'PATCH /api/v1/sync/types/weight').single;
      expect(patch.data, contains('"enabled":false'));
    },
  );

  testWidgets('says which device went quiet, and ignores it until it is back '
      '(FR-DEV-07)', (tester) async {
    final types = [
      type(
        'heartRate',
        health: 'STALE',
        count: 40,
        sources: [watch('2026-11-28T21:00:00Z')],
      ),
      type(
        'sleep',
        health: 'STALE',
        count: 30,
        sources: [watch('2026-11-28T21:00:00Z')],
      ),
      type('weight', count: 12),
    ];
    final backend = withSync(types, synced: '2026-11-28T21:00:00Z');
    Map<String, Object?> status() => {
      'lastSyncedAt': '2026-11-28T21:00:00Z',
      'registryVersion': 1,
      'types': types,
      'syncedMeasurementTypes': ['weight'],
      'backgroundIntervalMinutes': 60,
      'historyDays': 365,
      'hrRawRetentionDays': 30,
    };
    backend.handlers['POST /api/v1/sync/ignored'] = (request) {
      final keys = (request.body! as Map)['types'] as List;
      for (final t in types) {
        if (keys.contains(t['key'])) t['ignored'] = true;
      }
      return FakeBackend.json(200, status());
    };
    backend.handlers['DELETE /api/v1/sync/ignored/sleep'] = (_) {
      types[1]['ignored'] = false;
      return FakeBackend.json(200, status());
    };
    await open(tester, backend, connected: true);

    expect(
      find.textContaining(
        'Heart rate and Sleep stopped on 28 Nov. They came from Galaxy Watch',
      ),
      findsOneWidget,
    );
    expect(find.textContaining('from Galaxy Watch'), findsWidgets);

    await tester.tapText("Ignore until it's back");

    final ignored = sent(backend, 'POST /api/v1/sync/ignored').single;
    expect(ignored.data, contains('"heartRate"'));
    expect(ignored.data, contains('"sleep"'));
    expect(find.textContaining('stopped on 28 Nov'), findsNothing);
    expect(find.text("IGNORED UNTIL THEY'RE BACK"), findsOneWidget);
    expect(find.text('Warn me again'), findsNWidgets(2));
    expect(
      find.textContaining("Not arriving · ignored until it's back"),
      findsNWidgets(2),
    );

    final warnAgain = find.bySemanticsLabel('Warn me again about Sleep');
    await tester.ensureVisible(warnAgain);
    await tester.pumpAndSettle();
    await tester.tap(warnAgain);
    await tester.pumpAndSettle();

    expect(sent(backend, 'DELETE /api/v1/sync/ignored/sleep'), hasLength(1));
    await toTop(tester);
    expect(find.textContaining("Sleep hasn't come in since"), findsOneWidget);
  });

  testWidgets('a failed sync says where it stopped and why', (tester) async {
    final backend = withSync([type('steps')]);
    backend.handlers['POST /api/v1/sync/health-connect'] = (_) =>
        FakeBackend.problem(503, 'Unavailable.');
    await open(tester, backend, connected: true);

    await tester.tapText('Sync now');
    await toTop(tester);

    expect(
      find.text(
        'The last sync stopped while sending to Relentless: the server '
        'turned it down. Tap Sync now to try again.',
      ),
      findsOneWidget,
    );
  });

  testWidgets('a sync shows its step, and gives up when stuck', (tester) async {
    final backend = withSync([type('steps')]);
    await open(tester, backend, connected: true);
    health.hanging.add(SyncType.steps);

    await tester.tap(find.text('Sync now'));
    for (var i = 0; i < 5; i++) {
      await tester.pump(const Duration(milliseconds: 100));
    }

    expect(find.textContaining('Adding up Steps (1 of'), findsOneWidget);
    expect(find.byType(LinearProgressIndicator), findsOneWidget);

    await tester.pump(const Duration(seconds: 91));
    await tester.pump();

    expect(
      find.text(
        'The last sync stopped while adding up daily totals: it took too '
        'long. Tap Sync now to try again.',
      ),
      findsOneWidget,
    );
    expect(find.byType(LinearProgressIndicator), findsNothing);
  });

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

  testWidgets(
    'a phone that lost its note of the connection connects again when Health '
    'Connect still lets it read',
    (tester) async {
      final backend = withSync([
        type('weight'),
      ], synced: '2026-11-28T21:00:00Z');
      await tester.pumpApp(
        backend: backend,
        overrides: [
          healthSyncSourceProvider.overrideWithValue(health),
          backgroundSyncSchedulerProvider.overrideWithValue(scheduler),
        ],
      );
      await tester.skipSplash();

      expect(sent(backend, 'POST /api/v1/sync/health-connect'), hasLength(1));
      expect(scheduler.scheduled, isNotNull);
    },
  );

  testWidgets('a phone never connected, or whose permissions were taken '
      'back, stays off', (tester) async {
    final backend = withSync([type('weight')], synced: '2026-11-28T21:00:00Z');
    health.readable.clear();
    await tester.pumpApp(
      backend: backend,
      overrides: [
        healthSyncSourceProvider.overrideWithValue(health),
        backgroundSyncSchedulerProvider.overrideWithValue(scheduler),
      ],
    );
    await tester.skipSplash();

    expect(sent(backend, 'POST /api/v1/sync/health-connect'), isEmpty);
  });

  Map<String, Object?> value(
    num? value, {
    num? device,
    num? logged,
    bool overridden = false,
  }) => {
    'value': value,
    'device': device,
    'logged': logged,
    'overridden': overridden,
  };

  final Map<String, Object?> day = {
    'date': '2026-11-28',
    'steps': value(6500, device: 6500, logged: 3000),
    'activeKcal': value(600, device: 600),
  };

  testWidgets('a day the watch got wrong can be topped up, with a reason', (
    tester,
  ) async {
    final backend = withSync([type('steps', count: 3)], days: [day]);
    await open(tester, backend, connected: true);

    await tester.scrollUntilVisible(find.text('Sat 28 Nov'), 200);
    expect(find.textContaining('6,500 steps'), findsOneWidget);
    await tester.tapText('Sat 28 Nov');

    expect(find.text('In effect: 6,500'), findsOneWidget);
    expect(find.textContaining('From the watch: 6,500'), findsOneWidget);
    // A reason is needed.
    await tester.enterText(
      find.widgetWithText(TextField, 'Amount to add'),
      '4000',
    );
    await tester.tapText('Save');
    expect(find.text('Say why'), findsOneWidget);
    expect(sent(backend, 'POST /api/v1/overrides'), isEmpty);

    await tester.enterText(
      find.widgetWithText(TextField, 'Reason'),
      'Watch was in the golf bag',
    );
    await tester.tapText('Save');

    final post = sent(backend, 'POST /api/v1/overrides').single;
    expect(post.data, contains('"date":"2026-11-28"'));
    expect(post.data, contains('"metric":"STEPS"'));
    expect(post.data, contains('"mode":"ADD"'));
    expect(post.data, contains('"value":4000'));
    expect(
      find.text('Adjusted. It stays when the watch syncs again.'),
      findsOneWidget,
    );
  });

  testWidgets('a correction is marked, and removing it brings the watch back', (
    tester,
  ) async {
    final backend = withSync(
      [type('steps', count: 3)],
      days: [
        {
          ...day,
          'steps': value(10500, device: 6500, logged: 3000, overridden: true),
        },
      ],
      overrides: [
        {
          'id': 'o-1',
          'date': '2026-11-28',
          'metric': 'STEPS',
          'mode': 'ADD',
          'value': 4000,
          'reason': 'golf',
          'targetEntryId': null,
          'createdAt': '2026-11-28T10:00:00Z',
        },
      ],
    );
    await open(tester, backend, connected: true);

    await tester.scrollUntilVisible(find.text('Sat 28 Nov'), 200);
    expect(
      find.textContaining('10,500 steps · 600 active kcal · adjusted'),
      findsOneWidget,
    );
    await tester.tapText('Sat 28 Nov');
    expect(find.text('Added 4,000: golf'), findsOneWidget);

    await tester.tapText('Remove');

    expect(sent(backend, 'DELETE /api/v1/overrides/o-1'), hasLength(1));
    expect(find.text("Removed. The watch's value is back."), findsOneWidget);
  });

  testWidgets('What\'s coming in shows each key metric with a tick, or what '
      'is missing and its one fix (FR-MET-05)', (tester) async {
    final backend = withSync([
      type('steps', count: 40),
      type('sleep', count: 0),
    ], synced: '2026-11-28T21:00:00Z');
    backend.stats.metricStates.addAll({
      'activity.steps': {
        'label': 'Steps',
        'lastDevice': 'Galaxy Watch',
        'types': [
          {'key': 'steps', 'health': 'OK'},
        ],
        'logged': false,
      },
      'sleep.duration': {
        'label': 'Sleep',
        'state': 'NO_SOURCE',
        'cause': 'NOT_ALLOWED',
        'types': [
          {'key': 'sleep', 'health': 'ERROR', 'error': 'not_permitted'},
        ],
        'logged': false,
      },
      'heart.resting': {
        'label': 'Resting heart rate',
        'state': 'NO_SOURCE',
        'cause': 'NEVER',
        'types': [
          {'key': 'restingHeartRate', 'health': 'NO_DATA'},
        ],
        'logged': false,
      },
    });
    backend.handlers['PUT /api/v1/metrics/heart.resting/not-tracked'] = (
      request,
    ) => FakeBackend.json(200, {'metric': 'heart.resting'});
    await open(tester, backend, connected: true);
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('keyMetric-heart.resting')),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.text('1 of 3'), findsOneWidget);
    expect(
      find.text('From Galaxy Watch through Health Connect'),
      findsOneWidget,
    );
    expect(
      find.text('Allow Sleep in Health Connect to bring it in.'),
      findsOneWidget,
    );

    await tester.tap(find.byKey(const ValueKey('keyMetricFix-sleep.duration')));
    await tester.pumpAndSettle();
    expect(health.asked, [SyncType.sleep]);

    await tester.tap(
      find.byKey(const ValueKey('keyMetricNotTracked-heart.resting')),
    );
    await tester.pumpAndSettle();
    expect(
      (backend
              .sentTo('PUT /api/v1/metrics/heart.resting/not-tracked')
              .single
              .body!
          as Map)['notTracked'],
      true,
    );
  });
}
