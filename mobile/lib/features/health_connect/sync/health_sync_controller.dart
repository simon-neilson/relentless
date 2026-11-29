import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../core/clock.dart';
import '../../../core/device_store.dart';
import 'background_sync.dart';
import 'device_days.dart';
import 'health_sync.dart';
import 'health_sync_source.dart';
import 'sync_backend.dart';
import 'sync_types.dart';

final syncBackendProvider = Provider<ApiSyncBackend>(
  (ref) => ApiSyncBackend(ref.watch(apiProvider)),
);

/// Where syncing stands, from the server (FR-DEV-07).
final syncStatusProvider = FutureProvider.autoDispose<SyncStatus>(
  (ref) => ref.watch(syncBackendProvider).status(),
);

/// Measurement types that arrive from a device, so they need no reminder
/// (FR-DEV-09). INTEGRATION(M9): measurement reminders skip these.
final syncedMeasurementTypesProvider = FutureProvider.autoDispose<Set<String>>(
  (ref) async => {
    ...?(await ref.watch(syncStatusProvider.future)).syncedMeasurementTypes,
  },
);

/// The phone's side of Health Connect: whether it's connected, and the sync in
/// progress, if any.
class HealthSyncState {
  const HealthSyncState({
    required this.connected,
    this.running = false,
    this.lastRun,
  });

  final bool connected;
  final bool running;

  /// The latest sync from this screen or on opening the app.
  final SyncRun? lastRun;

  HealthSyncState copyWith({
    bool? connected,
    bool? running,
    SyncRun? lastRun,
  }) => HealthSyncState(
    connected: connected ?? this.connected,
    running: running ?? this.running,
    lastRun: lastRun ?? this.lastRun,
  );
}

final healthSyncProvider =
    NotifierProvider<HealthSyncController, HealthSyncState>(
      HealthSyncController.new,
    );

/// Connecting, syncing and disconnecting Health Connect (FR-DEV-01, FR-DEV-03,
/// FR-DEV-08).
class HealthSyncController extends Notifier<HealthSyncState> {
  /// Opening the app syncs at most this often.
  static const openSyncGap = Duration(minutes: 5);

  @override
  HealthSyncState build() => HealthSyncState(
    connected:
        ref
            .read(deviceStoreProvider)
            .getBool(DeviceKeys.healthConnectConnected) ??
        false,
  );

  HealthSyncSource get _source => ref.read(healthSyncSourceProvider);
  ApiSyncBackend get _backend => ref.read(syncBackendProvider);

  /// Asks Health Connect for the [types] that are on, then history and
  /// background reading, and starts syncing. False if nothing was granted.
  Future<bool> connect(List<SyncType> types) async {
    final granted = await _source.requestRead(types);
    if (!granted) return false;
    await _source.requestHistory();
    await _source.requestBackground();
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.healthConnectConnected, true);
    state = state.copyWith(connected: true);
    await _schedule();
    await syncNow();
    return true;
  }

  /// Syncs now, unless a sync is already running.
  Future<SyncRun?> syncNow() async {
    if (state.running || !state.connected) return null;
    state = state.copyWith(running: true);
    try {
      final run = await HealthSync(
        source: _source,
        backend: _backend,
        clock: ref.read(clockProvider),
      ).run();
      state = state.copyWith(running: false, lastRun: run);
      return run;
    } catch (_) {
      final run = SyncRun(
        at: ref.read(clockProvider)(),
        outcome: SyncOutcome.failed,
      );
      state = state.copyWith(running: false, lastRun: run);
      return run;
    } finally {
      ref.invalidate(syncStatusProvider);
      ref.invalidate(recentDeviceDaysProvider);
    }
  }

  /// The sync when the app opens or comes back (FR-DEV-03), if the last was a
  /// while ago.
  Future<void> syncOnOpen() async {
    final last = state.lastRun?.at;
    if (last != null &&
        ref.read(clockProvider)().difference(last) < openSyncGap) {
      return;
    }
    await syncNow();
  }

  Future<void> setEnabled(SyncType type, bool enabled) async {
    await _backend.setEnabled(type.name, enabled);
    if (enabled) await _source.requestRead([type]);
    ref.invalidate(syncStatusProvider);
  }

  /// Stops reading, and keeps or deletes what came in (FR-DEV-08).
  Future<void> disconnect({required bool deleteData}) async {
    await _backend.disconnect(deleteData: deleteData);
    await ref.read(backgroundSyncSchedulerProvider).cancel();
    try {
      await _source.revoke();
    } catch (_) {
      // Health Connect's own settings can take access back too.
    }
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.healthConnectConnected, false);
    state = const HealthSyncState(connected: false);
    ref.invalidate(syncStatusProvider);
  }

  Future<void> _schedule() async {
    final minutes =
        (await ref.read(syncStatusProvider.future)).backgroundIntervalMinutes ??
        60;
    await ref
        .read(backgroundSyncSchedulerProvider)
        .schedule(Duration(minutes: minutes));
  }
}
