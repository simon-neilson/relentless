import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/settings/sources/app_usage.dart';
import 'package:relentless/features/settings/sources/app_usage_screens.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_app_usage.dart';
import '../../helpers/fake_backend.dart';

// The phone's record of time in apps you name (FR-SRC-06). Made-up apps,
// names and times.

Map<String, Object?> _source(Map<String, Object?>? connection) => {
  'key': appUsageSource,
  'name': 'Time in apps you name',
  'route': 'PHONE_RECORD',
  'records': ['SESSIONS'],
  'coachSees': true,
  'platforms': ['android'],
  'reads': 'When each app you name was open.',
  'why': 'So it becomes sessions.',
  'mapped': true,
  'termsReadOn': null,
  'termsAllow': null,
  'connection': connection,
};

void main() {
  testWidgets('only the apps you choose are read, each as the type you '
      'chose', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    final catalog = FakeBackend.starterSessionCatalog();
    final category = (catalog['categories']! as List).first as Map;
    final type = (category['types']! as List).first as Map;
    type['name'] = 'Shimmer drills';
    backend.handlers['GET /api/v1/session-categories'] = (_) =>
        FakeBackend.json(200, catalog);
    Map<String, Object?>? connection;
    backend.handlers['GET /api/v1/sources'] = (_) => FakeBackend.json(200, {
      'sources': [_source(connection)],
    });
    backend.handlers['PUT /api/v1/sources/$appUsageSource/connection'] =
        (request) {
          connection = {
            'status': 'CONNECTED',
            'mapping': (request.body! as Map)['mapping'],
            'connectedAt': '2026-03-02T00:00:00Z',
            'lastSyncedAt': null,
            'lastError': null,
          };
          return FakeBackend.json(200, {
            'sources': [_source(connection)],
          });
        };
    backend.handlers['POST /api/v1/sources/$appUsageSource/records'] = (_) =>
        FakeBackend.json(200, {
          'created': 1,
          'updated': 0,
          'unchanged': 0,
          'joined': 0,
          'skipped': 0,
        });
    final start = DateTime.now().subtract(const Duration(hours: 2));
    final usage = FakeAppUsage(
      installed: [
        (package: 'app.example.reader', name: 'Made-up reader'),
        (package: 'app.example.other', name: 'Made-up other'),
      ],
      recorded: [
        (
          package: 'app.example.reader',
          start: start,
          end: start.add(const Duration(minutes: 25)),
        ),
        (
          package: 'app.example.other',
          start: start,
          end: start.add(const Duration(minutes: 40)),
        ),
      ],
    );
    await tester.pumpApp(
      backend: backend,
      // On by default on Android, which widget tests run as.
      overrides: [appUsageProvider.overrideWithValue(usage)],
    );
    await tester.skipSplash();
    // Nothing is connected, so nothing has been read.
    expect(usage.reads, isEmpty);
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    await tester.tap(find.text('Apps & devices'));
    await tester.settle();
    await tester.tapText('Connected sources');
    await tester.tap(find.text('Time in apps you name'));
    await tester.settle();
    expect(find.text('When each app you name was open.'), findsOneWidget);
    await tester.tapText('Choose apps');
    expect(find.byType(AppUsageAppsScreen), findsOneWidget);

    await tester.tap(find.byType(DropdownButton<String?>).first);
    await tester.settle();
    await tester.tap(find.text('Shimmer drills').last);
    await tester.settle();
    await tester.tap(find.text('Save'));
    await tester.settle();

    final put =
        backend.requests
                .lastWhere(
                  (r) =>
                      r.key == 'PUT /api/v1/sources/$appUsageSource/connection',
                )
                .body!
            as Map;
    expect(put['mapping'], [
      {
        'label': 'app.example.reader',
        'name': 'Made-up reader',
        'sessionTypeId': type['id'],
      },
    ]);
    // Read straight away: only the chosen app, never the other.
    expect(usage.reads.last, {'app.example.reader'});
    final records =
        backend.requests
                .lastWhere(
                  (r) =>
                      r.key == 'POST /api/v1/sources/$appUsageSource/records',
                )
                .body!
            as Map;
    expect(records['records'], hasLength(1));
    expect((records['records'] as List).single['label'], 'app.example.reader');
    expect(find.text('Made-up reader'), findsOneWidget);
    expect(find.text('Shimmer drills'), findsOneWidget);
  });

  testWidgets('switched off, the source is never shown or read', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/sources'] = (_) => FakeBackend.json(200, {
      'sources': [
        _source({
          'status': 'CONNECTED',
          'mapping': [
            {
              'label': 'app.example.reader',
              'name': 'Made-up reader',
              'sessionTypeId': 'type-x',
            },
          ],
          'connectedAt': '2026-03-02T00:00:00Z',
          'lastSyncedAt': null,
          'lastError': null,
        }),
      ],
    });
    final usage = FakeAppUsage();
    await tester.pumpApp(
      backend: backend,
      overrides: [
        phoneAppUsageEnabledProvider.overrideWithValue(false),
        appUsageProvider.overrideWithValue(usage),
      ],
    );
    await tester.skipSplash();
    expect(usage.reads, isEmpty);
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    await tester.tap(find.text('Apps & devices'));
    await tester.settle();
    await tester.tapText('Connected sources');
    expect(find.text('Time in apps you name'), findsNothing);
  });
}
