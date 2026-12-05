import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../core/clock.dart';
import '../../../core/device_store.dart';
import '../../auth/demo_account.dart';
import '../device_hub.dart';
import '../health_connect_gateway.dart';
import 'background_sync.dart';
import 'device_data_changed.dart';
import 'device_days.dart';
import 'health_sync.dart';
import 'health_sync_source.dart';
import 'session_writes.dart';
import 'sync_backend.dart';
import 'sync_types.dart';

final syncBackendProvider = Provider<ApiSyncBackend>(
  (ref) => ApiSyncBackend(
    ref.watch(apiProvider),
    ref.watch(deviceHubProvider) == DeviceHub.appleHealth
        ? SyncHub.appleHealth
        : SyncHub.healthConnect,
  ),
);

/// Where syncing stands, from the server (FR-DEV-07).
final syncStatusProvider = FutureProvider.autoDispose<SyncStatus>(
  (ref) => ref.watch(syncBackendProvider).status(),
);

/// The phone's side of Health Connect: whether it's connected, and the sync in
/// progress, if any.
class HealthSyncState {
  const HealthSyncState({
    required this.connected,
    this.running = false,
    this.progress,
    this.lastRun,
  });

  final bool connected;
  final bool running;

  /// How far the running sync has got, if one is running.
  final SyncProgress? progress;

  /// The latest sync from this screen or on opening the app.
  final SyncRun? lastRun;

  /// A copy. [progress] is the running sync's, so it's cleared unless given.
  HealthSyncState copyWith({
    bool? connected,
    bool? running,
    SyncProgress? progress,
    SyncRun? lastRun,
  }) => HealthSyncState(
    connected: connected ?? this.connected,
    running: running ?? this.running,
    progress: progress,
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

  /// The longest a whole sync may take before it's given up as timed out. The
  /// first sync reads a year, so it's generous. Each
  /// call has its own, shorter limit too ([HealthSync.stepTimeout]).
  static const runTimeout = Duration(minutes: 30);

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
    // A demo account is shared and made up: nothing real goes in (FR-ACC-12).
    if (ref.read(demoAccountProvider)) return false;
    final granted = await _source.requestRead(types);
    if (!granted) return false;
    // Reading is allowed, so it's connected: noted before the history and
    // background asks, so one that fails or is closed can't leave Health
    // Connect allowed while this phone says it's off (5 Dec 2026).
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.healthConnectConnected, true);
    state = state.copyWith(connected: true);
    try {
      await _source.requestHistory();
      await _source.requestBackground();
    } catch (_) {
      // Both are optional: without them a sync reads the last 30 days, and
      // only while the app is open.
    }
    await _schedule();
    await syncNow();
    return true;
  }

  /// Puts the connection back when this phone has lost its note of it
  /// (5 Dec 2026): the note lives in the app's own storage, which can be
  /// cleared while Health Connect keeps its permissions, and then nothing
  /// synced while Settings said Health Connect was off. Health Connect's
  /// permissions are the truth: when this account has synced before and
  /// Health Connect still lets the app read a type, it's connected again.
  /// Disconnecting takes the permissions back, so it never comes back after
  /// that. True if it reconnected.
  Future<bool> reconcile() async {
    if (state.connected || ref.read(demoAccountProvider)) return false;
    try {
      if (await _source.availability() != HealthConnectAvailability.available) {
        return false;
      }
      final status = await ref.read(syncStatusProvider.future);
      if (status.lastSyncedAt == null) return false;
      var readable = false;
      for (final type in SyncType.values) {
        if (await _source.canRead(type)) {
          readable = true;
          break;
        }
      }
      if (!readable) return false;
    } catch (_) {
      // Offline, or Health Connect didn't answer: try again next time.
      return false;
    }
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.healthConnectConnected, true);
    state = state.copyWith(connected: true);
    try {
      await _schedule();
    } catch (_) {
      // The background sync is set up again the next time this runs.
    }
    return true;
  }

  /// Turns [types] on and asks Health Connect to allow them, then syncs
  /// (FR-MET-04, FR-MET-05): the one fix for a metric that isn't allowed or
  /// is switched off. Connects first when the phone isn't connected.
  Future<bool> allow(List<SyncType> types) async {
    if (ref.read(demoAccountProvider) || types.isEmpty) return false;
    if (!state.connected) return connect(types);
    for (final type in types) {
      await _backend.setEnabled(type.name, true);
    }
    final granted = await _source.requestRead(types);
    ref.invalidate(syncStatusProvider);
    if (granted) await syncNow();
    return granted;
  }

  /// Syncs now, unless a sync is already running.
  Future<SyncRun?> syncNow() => _go(todayOnly: false);

  /// Reads just today's totals, such as steps, and sends them: seconds, where
  /// a full sync can take minutes the first time. Null if a sync is running.
  Future<SyncRun?> refreshToday() => _go(todayOnly: true);

  Future<SyncRun?> _go({required bool todayOnly}) async {
    if (state.running || !state.connected || ref.read(demoAccountProvider)) {
      return null;
    }
    state = state.copyWith(
      running: true,
      progress: const SyncProgress(SyncStep.starting),
    );
    SyncStep? step = SyncStep.starting;
    final store = ref.read(deviceStoreProvider);
    final reread =
        !todayOnly &&
        (store.getInt(DeviceKeys.dailyTotalsVersion) ?? 0) <
            HealthSync.dailyTotalsVersion;
    try {
      final sync = HealthSync(
        source: _source,
        backend: _backend,
        clock: ref.read(clockProvider),
        rereadDailyTotals: reread,
        onProgress: (progress) {
          step = progress.step;
          if (state.running) state = state.copyWith(progress: progress);
        },
      );
      final run = await (todayOnly ? sync.refreshToday() : sync.run()).timeout(
        runTimeout,
      );
      if (reread && run.outcome == SyncOutcome.done) {
        await store.setInt(
          DeviceKeys.dailyTotalsVersion,
          HealthSync.dailyTotalsVersion,
        );
      }
      state = state.copyWith(running: false, lastRun: run);
      // Then finished sessions go the other way, if this phone writes them.
      if (!todayOnly && run.outcome == SyncOutcome.done) {
        await ref.read(sessionWritesOnProvider.notifier).write();
      }
      if (run.created + run.updated + run.deleted > 0) {
        ref.read(deviceDataChangedProvider.notifier).changed();
      }
      return run;
    } catch (error) {
      final run = SyncRun(
        at: ref.read(clockProvider)(),
        outcome: SyncOutcome.failed,
        failedAt: step,
        reason: error is TimeoutException ? 'timed_out' : 'failed',
        todayOnly: todayOnly,
      );
      state = state.copyWith(running: false, lastRun: run);
      // Some of it may have been stored before it failed.
      ref.read(deviceDataChangedProvider.notifier).changed();
      return run;
    } finally {
      ref.invalidate(syncStatusProvider);
      ref.invalidate(recentDeviceDaysProvider);
    }
  }

  /// The sync when the app opens or comes back (FR-DEV-03), if the last was a
  /// while ago.
  Future<void> syncOnOpen() async {
    // A quick refresh of today doesn't count: the full sync still has to run.
    final last = state.lastRun?.todayOnly ?? true ? null : state.lastRun?.at;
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

  /// Stops warning about [types] while they're quiet, until their data comes
  /// back (FR-DEV-07).
  Future<void> ignoreQuiet(List<SyncType> types) async {
    await _backend.ignoreQuiet([for (final t in types) t.name]);
    ref.invalidate(syncStatusProvider);
  }

  /// Warns about [types] again while they're quiet.
  Future<void> stopIgnoring(List<SyncType> types) async {
    for (final type in types) {
      await _backend.stopIgnoring(type.name);
    }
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
        180;
    await ref
        .read(backgroundSyncSchedulerProvider)
        .schedule(Duration(minutes: minutes));
  }
}
