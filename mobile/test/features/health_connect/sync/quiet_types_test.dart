import 'dart:ui';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/health_connect/sync/quiet_types.dart';
import 'package:relentless/features/health_connect/sync/sync_types.dart';
import 'package:relentless/l10n/app_localizations.dart';

/// Grouping quiet types by where they came from, and what probably happened
/// (FR-DEV-07). Device models and figures are made up.
void main() {
  final l10n = lookupAppLocalizations(const Locale('en'));

  // The server names devices and apps from its own list; these stand in.
  const names = {
    'SM-R960': 'Galaxy Watch',
    'SM-S918B': 'Galaxy phone',
    'SM-S911B': 'Galaxy phone',
    'SM-S931B': 'Galaxy phone',
    'com.withings.wiscale2': 'Withings',
  };

  TypeSource source(String? device, String? app, String first, String last) =>
      TypeSource(
        device: device,
        app: app,
        firstArrivedAt: DateTime.parse(first),
        lastArrivedAt: DateTime.parse(last),
        name: names[device] ?? names[app] ?? device ?? app,
      );

  TypeAndStatus type(
    SyncType type, {
    String health = 'OK',
    bool ignored = false,
    String? arrived,
    List<TypeSource> sources = const [],
  }) => (
    type,
    TypeStatus(
      aggregation: TypeStatusAggregation.sum,
      claudeSees: false,
      count: 0,
      countLast7Days: 0,
      defaultState: TypeStatusDefaultState.enabled,
      enabled: false,
      importable: false,
      record: '',
      storedAs: TypeStatusStoredAs.dailyActivity,
      key: type.name,
      health: TypeStatusHealth.fromJson(health),
      ignored: ignored,
      lastArrivedAt: arrived == null ? null : DateTime.parse(arrived),
      sources: sources,
    ),
  );

  const samsung = 'com.sec.android.app.shealth';

  test('types from one watch that stopped together are one group', () {
    final groups = quietGroups([
      type(
        SyncType.heartRate,
        health: 'STALE',
        arrived: '2026-11-28T09:00:00Z',
        // Heart rate comes as daily summaries, with no device.
      ),
      type(
        SyncType.sleep,
        health: 'STALE',
        arrived: '2026-11-28T07:00:00Z',
        sources: [
          source(
            'SM-R960',
            samsung,
            '2026-09-01T00:00:00Z',
            '2026-11-28T07:00:00Z',
          ),
        ],
      ),
      type(
        SyncType.oxygenSaturation,
        health: 'STALE',
        arrived: '2026-11-28T08:00:00Z',
        sources: [
          source(
            'SM-R960',
            samsung,
            '2026-09-01T00:00:00Z',
            '2026-11-28T08:00:00Z',
          ),
        ],
      ),
      // The phone counts steps too, all along: it didn't replace the watch.
      type(
        SyncType.steps,
        arrived: '2026-12-01T08:00:00Z',
        sources: [
          source(
            'SM-S918B',
            samsung,
            '2026-09-01T00:00:00Z',
            '2026-12-01T08:00:00Z',
          ),
          source(
            'SM-R960',
            samsung,
            '2026-09-01T00:00:00Z',
            '2026-11-28T08:00:00Z',
          ),
        ],
      ),
    ]);

    final group = groups.single;
    expect(group.source?.name, 'Galaxy Watch');
    expect(group.replacedBy, isNull);
    expect(group.types.map((e) => e.$1), [
      SyncType.sleep,
      SyncType.oxygenSaturation,
      SyncType.heartRate,
    ]);
    expect(
      group.insight(l10n),
      startsWith('Sleep, Oxygen saturation and Heart rate stopped on 28 Nov.'),
    );
    expect(group.insight(l10n), contains('They came from Galaxy Watch'));
  });

  test('scales on their own get their own line, by app when no device', () {
    final groups = quietGroups([
      type(
        SyncType.weight,
        health: 'STALE',
        arrived: '2026-11-02T07:00:00Z',
        sources: [
          source(
            null,
            'com.withings.wiscale2',
            '2026-09-01T00:00:00Z',
            '2026-11-02T07:00:00Z',
          ),
        ],
      ),
    ]);

    expect(
      groups.single.insight(l10n),
      "Weight hasn't come in since 2 Nov. It came from Withings, so it looks "
      "like that hasn't been used or synced since.",
    );
  });

  test('a new phone that took over is named as the replacement', () {
    final groups = quietGroups([
      type(
        SyncType.floors,
        health: 'STALE',
        arrived: '2026-11-20T10:00:00Z',
        sources: [
          source(
            'Phone One',
            null,
            '2026-09-01T00:00:00Z',
            '2026-11-20T10:00:00Z',
          ),
        ],
      ),
      type(
        SyncType.steps,
        arrived: '2026-12-01T08:00:00Z',
        sources: [
          source(
            'Phone Two',
            null,
            '2026-11-20T12:00:00Z',
            '2026-12-01T08:00:00Z',
          ),
          source(
            'Phone One',
            null,
            '2026-09-01T00:00:00Z',
            '2026-11-20T10:00:00Z',
          ),
        ],
      ),
    ]);

    expect(groups.single.replacedBy?.name, 'Phone Two');
    expect(
      groups.single.insight(l10n),
      'Floors climbed stopped on 20 Nov, and Phone Two now sends what Phone One used '
      'to, so it looks like it replaced Phone One.',
    );
  });

  test('one Galaxy phone replacing another is told apart by model', () {
    final groups = quietGroups([
      type(
        SyncType.floors,
        health: 'STALE',
        arrived: '2026-11-20T10:00:00Z',
        sources: [
          source(
            'SM-S911B',
            null,
            '2026-09-01T00:00:00Z',
            '2026-11-20T10:00:00Z',
          ),
        ],
      ),
      type(
        SyncType.steps,
        arrived: '2026-12-01T08:00:00Z',
        sources: [
          source(
            'SM-S931B',
            null,
            '2026-11-19T12:00:00Z',
            '2026-12-01T08:00:00Z',
          ),
          source(
            'SM-S911B',
            null,
            '2026-09-01T00:00:00Z',
            '2026-11-20T10:00:00Z',
          ),
        ],
      ),
    ]);

    expect(
      groups.single.insight(l10n),
      contains('SM-S931B now sends what SM-S911B used to'),
    );
  });

  test('ignored types are left out, and listed on their own', () {
    final all = [
      type(
        SyncType.sleep,
        health: 'STALE',
        ignored: true,
        arrived: '2026-11-28T07:00:00Z',
      ),
      type(SyncType.weight, health: 'STALE', arrived: '2026-11-02T07:00:00Z'),
    ];

    expect(quietGroups(all).single.types.single.$1, SyncType.weight);
    expect(
      quietGroups(all, which: isIgnored).single.types.single.$1,
      SyncType.sleep,
    );
  });

  test('the server\'s name where it gave one, else as Health Connect said', () {
    final named = TypeSource(
      device: 'SM-R960',
      app: samsung,
      firstArrivedAt: DateTime.parse('2026-09-01T00:00:00Z'),
      lastArrivedAt: DateTime.parse('2026-11-28T07:00:00Z'),
      name: 'Galaxy Watch',
    );
    final unnamed = TypeSource(
      app: 'com.example.scale',
      firstArrivedAt: DateTime.parse('2026-09-01T00:00:00Z'),
      lastArrivedAt: DateTime.parse('2026-11-28T07:00:00Z'),
    );
    expect(DataSource.of(named).name, 'Galaxy Watch');
    expect(DataSource.of(unnamed).name, 'com.example.scale');
  });
}
