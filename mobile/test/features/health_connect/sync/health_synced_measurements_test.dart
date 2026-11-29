import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/health_connect/sync/health_synced_measurements.dart';

import '../../../helpers/fake_health_sync.dart';

void main() {
  test('reminders skip the types the sync says it brings in', () async {
    final backend = FakeSyncBackend()
      ..syncedMeasurementTypes = ['weight', 'blood_pressure'];

    expect(await HealthSyncedMeasurements(backend).typeKeys(), {
      'weight',
      'blood_pressure',
    });
  });

  test(
    'when the sync status can\'t be read, no type counts as synced',
    () async {
      final backend = FakeSyncBackend()
        ..syncedMeasurementTypes = ['weight']
        ..statusFails = true;

      expect(await HealthSyncedMeasurements(backend).typeKeys(), isEmpty);
    },
  );
}
