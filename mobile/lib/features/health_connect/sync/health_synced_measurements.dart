import '../../reminders/reminder_facts.dart';
import 'sync_backend.dart';

/// The measurement types Health Connect brings in, so measurement reminders
/// skip them (FR-DEV-09). The server works these out: types that are turned on
/// and have synced readings. After a disconnect there are none.
class HealthSyncedMeasurements implements DeviceSyncedMeasurements {
  HealthSyncedMeasurements(this._backend);

  final SyncBackend _backend;

  /// Empty when the sync status can't be read. Reminders then fall back to
  /// counting a type as synced when its recent readings came from Health
  /// Connect.
  @override
  Future<Set<String>> typeKeys() async {
    try {
      return {...?(await _backend.status()).syncedMeasurementTypes};
    } on Object {
      return const {};
    }
  }
}
