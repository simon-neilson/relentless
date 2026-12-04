import 'package:flutter_test/flutter_test.dart';
import 'package:health/health.dart';
import 'package:relentless/features/health_connect/sync/health_sync_source.dart';

/// How raw Health Connect points become each app's hourly totals (FR-DEV-06).
void main() {
  const samsung = 'com.sec.android.app.shealth';
  const phone = 'android';
  final today = DateTime(2026, 11, 29);

  // As the plugin gives them on Android: `sourceId` empty, the package in
  // `sourceName`.
  HealthDataPoint steps(
    String id,
    String app,
    DateTime from,
    DateTime to,
    int count,
  ) => HealthDataPoint(
    uuid: id,
    value: NumericHealthValue(numericValue: count),
    type: HealthDataType.STEPS,
    unit: HealthDataUnit.COUNT,
    dateFrom: from,
    dateTo: to,
    sourcePlatform: HealthPlatformType.googleHealthConnect,
    sourceDeviceId: 'device',
    sourceId: '',
    sourceName: app,
  );

  test('the app is the package, which Android gives as the source name', () {
    final point = steps('a', samsung, today, today, 1);
    expect(PluginHealthSyncSource.appOf(point), samsung);
  });

  test('two apps counting the same steps stay apart, not added up', () {
    final eight = today.add(const Duration(hours: 8));
    final totals = PluginHealthSyncSource.hourlyTotals([
      steps(
        's-1',
        samsung,
        eight,
        eight.add(const Duration(minutes: 30)),
        2387,
      ),
      steps('p-1', phone, eight, eight.add(const Duration(minutes: 30)), 2387),
    ]);

    expect(totals, hasLength(2));
    for (final total in totals) {
      expect(total.value, 2387);
      expect(total.start, eight);
    }
    expect(totals.map((t) => t.origins.single).toSet(), {samsung, phone});
  });

  test('a record that comes twice counts once', () {
    final eight = today.add(const Duration(hours: 8));
    final record = steps(
      's-1',
      samsung,
      eight,
      eight.add(const Duration(minutes: 10)),
      500,
    );
    final totals = PluginHealthSyncSource.hourlyTotals([record, record]);

    expect(totals.single.value, 500);
  });

  test('a record across an hour is shared out by time', () {
    final start = today.add(const Duration(hours: 8, minutes: 30));
    final totals = PluginHealthSyncSource.hourlyTotals([
      steps('s-1', samsung, start, start.add(const Duration(hours: 1)), 1000),
    ]);

    expect({for (final t in totals) t.start.hour: t.value}, {8: 500, 9: 500});
  });

  test('what Relentless wrote is never counted (FR-DEV-13)', () {
    final eight = today.add(const Duration(hours: 8));
    final own = steps('r-1', 'app.relentless', eight, eight, 900);
    expect(PluginHealthSyncSource.isOwn(own), isTrue);
    expect(
      PluginHealthSyncSource.isOwn(steps('s', samsung, eight, eight, 1)),
      isFalse,
    );
    final totals = PluginHealthSyncSource.hourlyTotals([
      own,
      steps('s-1', samsung, eight, eight, 500),
    ]);

    expect(totals.single.value, 500);
  });
}
