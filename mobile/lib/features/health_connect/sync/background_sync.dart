import 'dart:ui';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:health/health.dart';
import 'package:workmanager/workmanager.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../core/device_store.dart';
import '../../auth/token_store.dart';
import '../../key/device_key.dart';
import '../../../core/secure_storage.dart';
import '../device_hub.dart';
import '../health_connect_gateway.dart';
import 'health_sync.dart';
import 'health_sync_source.dart';
import 'healthkit_channel.dart';
import 'healthkit_source.dart';
import 'sync_backend.dart';
import 'sync_types.dart';

/// Schedules the background sync (FR-DEV-03): every
/// `sync.backgroundIntervalMinutes`, through Android's WorkManager, which may
/// delay it to save battery. An interface, so tests don't touch WorkManager.
abstract interface class BackgroundSyncScheduler {
  Future<void> schedule(Duration every);
  Future<void> cancel();
}

const _taskName = 'app.relentless.healthConnectSync';

/// Runs in a background isolate, with no app or widgets: builds its own API
/// client from the stored tokens, then syncs. Does nothing unless the phone is
/// connected.
@pragma('vm:entry-point')
void healthSyncDispatcher() {
  Workmanager().executeTask((task, input) async {
    final run = await _backgroundRun(DeviceHub.healthConnect);
    // A failed upload is tried again by WorkManager's back-off.
    return run?.outcome != SyncOutcome.failed;
  });
}

/// Where a background run starts on iPhone (DESIGN IPHONE.md §4): Apple
/// Health wakes the app when a type it watches has new data, and Swift starts
/// a headless engine here. Swift tells iOS the run is over when this says so,
/// or at 25 seconds, whichever is first.
@pragma('vm:entry-point')
Future<void> healthKitBackgroundSync() async {
  const channel = MethodHealthKitChannel();
  try {
    await _backgroundRun(DeviceHub.appleHealth, channel: channel);
  } catch (_) {
    // A locked phone can't be read ("database inaccessible"): the next run
    // picks the work up.
  } finally {
    await channel.backgroundDone();
  }
}

/// One background sync of [hub], with no app or widgets: builds its own API
/// client from the stored tokens, then syncs. Null when the phone isn't
/// connected.
Future<SyncRun?> _backgroundRun(
  DeviceHub hub, {
  HealthKitChannel channel = const MethodHealthKitChannel(),
}) async {
  WidgetsFlutterBinding.ensureInitialized();
  DartPluginRegistrant.ensureInitialized();
  final store = await openDeviceStore();
  if (store.getBool(DeviceKeys.healthConnectConnected) != true) return null;
  final dio = buildDio(
    tokens: TokenStore(secureStorage),
    onSessionEnded: () {},
    // A Private account's data is sent with this phone's copy; while it
    // has none, the upload is locked out and waits (FR-KEY-04).
    keys: DeviceKeyStore(secureStorage),
  );
  final reread =
      (store.getInt(DeviceKeys.dailyTotalsVersion) ?? 0) <
      HealthSync.dailyTotalsVersion;
  try {
    final appleHealth = hub == DeviceHub.appleHealth;
    final run = await HealthSync(
      source: appleHealth
          ? HealthKitSyncSource(channel, DeviceSleepMemory(store))
          : PluginHealthSyncSource(Health(), HealthConnectGateway(Health())),
      backend: ApiSyncBackend(
        RelentlessApi(dio),
        appleHealth ? SyncHub.appleHealth : SyncHub.healthConnect,
      ),
      rereadDailyTotals: reread,
    ).run();
    if (reread && run.outcome == SyncOutcome.done) {
      await store.setInt(
        DeviceKeys.dailyTotalsVersion,
        HealthSync.dailyTotalsVersion,
      );
    }
    return run;
  } finally {
    dio.close();
  }
}

class WorkmanagerSyncScheduler implements BackgroundSyncScheduler {
  bool _initialised = false;

  Future<void> _init() async {
    if (_initialised) return;
    await Workmanager().initialize(healthSyncDispatcher);
    _initialised = true;
  }

  @override
  Future<void> schedule(Duration every) async {
    await _init();
    await Workmanager().registerPeriodicTask(
      _taskName,
      _taskName,
      // WorkManager runs periodic work at most every 15 minutes.
      frequency: every < const Duration(minutes: 15)
          ? const Duration(minutes: 15)
          : every,
      constraints: Constraints(networkType: NetworkType.connected),
      existingWorkPolicy: ExistingPeriodicWorkPolicy.update,
    );
  }

  @override
  Future<void> cancel() async {
    await _init();
    await Workmanager().cancelByUniqueName(_taskName);
  }
}

/// Background sync on iPhone: Apple Health wakes the app when the types it
/// reads get new data, at most hourly (IPHONE.md §4), so there's no interval
/// to set. Types the person didn't allow never wake it.
class HealthKitSyncScheduler implements BackgroundSyncScheduler {
  const HealthKitSyncScheduler(this._channel);

  final HealthKitChannel _channel;

  @override
  Future<void> schedule(Duration every) => _channel.enableBackground([
    for (final type in SyncType.values) ...type.appleHealthTypes,
  ]);

  // INTEGRATION(M10): a periodic BGAppRefreshTask through workmanager for
  // types without fresh deliveries (IPHONE.md §4), once there's an iPhone to
  // test it on.

  @override
  Future<void> cancel() => _channel.disableBackground();
}

final backgroundSyncSchedulerProvider = Provider<BackgroundSyncScheduler>(
  (ref) => ref.watch(deviceHubProvider) == DeviceHub.appleHealth
      ? HealthKitSyncScheduler(ref.watch(healthKitChannelProvider))
      : WorkmanagerSyncScheduler(),
);
