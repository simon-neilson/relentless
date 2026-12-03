import 'dart:ui';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:health/health.dart';
import 'package:workmanager/workmanager.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../core/device_store.dart';
import '../../auth/token_store.dart';
import '../../key/device_key.dart';
import '../health_connect_gateway.dart';
import 'health_sync.dart';
import 'health_sync_source.dart';
import 'sync_backend.dart';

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
    WidgetsFlutterBinding.ensureInitialized();
    DartPluginRegistrant.ensureInitialized();
    final store = await openDeviceStore();
    if (store.getBool(DeviceKeys.healthConnectConnected) != true) return true;
    final dio = buildDio(
      tokens: TokenStore(const FlutterSecureStorage()),
      onSessionEnded: () {},
      // A Private account's data is sent with this phone's copy; while it
      // has none, the upload is locked out and waits (FR-KEY-04).
      keys: DeviceKeyStore(const FlutterSecureStorage()),
    );
    final reread =
        (store.getInt(DeviceKeys.dailyTotalsVersion) ?? 0) <
        HealthSync.dailyTotalsVersion;
    try {
      final run = await HealthSync(
        source: PluginHealthSyncSource(
          Health(),
          HealthConnectGateway(Health()),
        ),
        backend: ApiSyncBackend(RelentlessApi(dio)),
        rereadDailyTotals: reread,
      ).run();
      if (reread && run.outcome == SyncOutcome.done) {
        await store.setInt(
          DeviceKeys.dailyTotalsVersion,
          HealthSync.dailyTotalsVersion,
        );
      }
      // A failed upload is tried again by WorkManager's back-off.
      return run.outcome != SyncOutcome.failed;
    } finally {
      dio.close();
    }
  });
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

final backgroundSyncSchedulerProvider = Provider<BackgroundSyncScheduler>(
  (ref) => WorkmanagerSyncScheduler(),
);
