import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../core/clock.dart';
import '../../../core/device_store.dart';
import '../../../core/sync/sync_status.dart';
import '../../health_connect/health_connect_gateway.dart';
import '../../health_connect/sync/health_sync_controller.dart';
import '../../health_connect/sync/health_sync_source.dart';
import '../../health_connect/sync/quiet_types.dart';
import '../../health_connect/sync/sync_types.dart';

/// How a check of the phone's connection to the server went (FR-SET-05).
enum Reach {
  /// The server answered.
  reached,

  /// The phone couldn't get a connection: no Wi-Fi or mobile data, or the
  /// network is down.
  offline,

  /// The phone connected, but the server didn't answer properly: a time-out
  /// or a server error.
  serverTrouble,
}

/// The phone's round trips to the public `/actuator/health`.
class ServerReach {
  const ServerReach({
    required this.reach,
    this.medianMs,
    this.firstMs,
    this.wokeUp = false,
  });

  final Reach reach;

  /// The typical round trip, leaving out a first call that woke the server.
  final int? medianMs;

  /// The first round trip, which includes a cold start when the server was
  /// asleep (NFR-PERF-03).
  final int? firstMs;

  /// The first call took much longer than the rest: the server was asleep
  /// and started. Normal after a quiet spell, not a fault.
  final bool wokeUp;
}

/// Health Connect on this phone.
class PhoneHealthConnect {
  const PhoneHealthConnect({
    this.availability,
    required this.connected,
    this.background,
    this.backgroundWarningOff = false,
  });

  /// Null if it couldn't be asked.
  final HealthConnectAvailability? availability;
  final bool connected;

  /// Whether reading in the background is allowed; null if not connected or
  /// it couldn't be asked.
  final bool? background;

  /// The user chose not to be warned that background reading isn't allowed
  /// (FR-SET-05). Forgotten once it's allowed.
  final bool backgroundWarningOff;
}

/// Why the detailed check from the server is missing.
enum DetailsMissing {
  /// The phone is offline, so it wasn't asked.
  offline,

  /// The server didn't answer it.
  noAnswer,

  /// The server refused the sign-in.
  signedOut,
}

/// One full check: the phone's own findings and the server's.
class HealthReport {
  const HealthReport({
    required this.checkedAt,
    required this.server,
    required this.healthConnect,
    this.services = const {},
    this.detailsMissing,
    this.waitingOnPhone,
    this.syncTypes,
  });

  final DateTime checkedAt;
  final ServerReach server;
  final PhoneHealthConnect healthConnect;

  /// The server's detailed check, by service; empty when [detailsMissing].
  final Map<ServiceHealthKey, ServiceHealth> services;
  final DetailsMissing? detailsMissing;

  /// Logs and workout changes saved on the phone, waiting to send; null when
  /// the phone doesn't know.
  final int? waitingOnPhone;

  /// Each data type's sync status, for which are quiet and which are
  /// ignored (FR-DEV-07); null when it couldn't be fetched.
  final List<TypeAndStatus>? syncTypes;
}

/// The last check this run, and whether one is running.
class ConnectionHealthState {
  const ConnectionHealthState({this.report, this.running = false});

  final HealthReport? report;
  final bool running;
}

/// How many items are saved on the phone, waiting to send (NFR-UX-06).
final waitingOnPhoneProvider = Provider<int?>(
  (ref) => ref.watch(pendingSyncProvider.select((s) => s.waiting)),
);

final connectionHealthProvider =
    NotifierProvider<ConnectionHealthController, ConnectionHealthState>(
      ConnectionHealthController.new,
    );

/// Runs the connection health check (FR-SET-05): the phone's round trips to
/// the server, then the server's check of what's behind it, then Health
/// Connect on the phone.
class ConnectionHealthController extends Notifier<ConnectionHealthState> {
  /// How many round trips to time.
  static const pings = 3;

  /// A first round trip this much slower than the rest, and over
  /// [wakeUpAtLeast], means the server was asleep.
  static const wakeUpFactor = 3;
  static const wakeUpAtLeast = Duration(milliseconds: 1500);

  /// The longest a ping may take. Generous, for a cold start.
  static const pingTimeout = Duration(seconds: 20);

  /// The longest a question to Health Connect may take.
  static const phoneTimeout = Duration(seconds: 5);

  @override
  ConnectionHealthState build() => const ConnectionHealthState();

  /// Checks everything again, unless a check is running.
  Future<void> check() async {
    if (state.running) return;
    state = ConnectionHealthState(report: state.report, running: true);
    try {
      final server = await _ping();
      final (services, missing) = server.reach == Reach.offline
          ? (const <ServiceHealthKey, ServiceHealth>{}, DetailsMissing.offline)
          : await _details();
      final healthConnect = await _healthConnect();
      final report = HealthReport(
        checkedAt: ref.read(clockProvider)(),
        server: server,
        healthConnect: healthConnect,
        services: services,
        detailsMissing: missing,
        waitingOnPhone: ref.read(waitingOnPhoneProvider),
        syncTypes: missing == null && healthConnect.connected
            ? await _syncTypes()
            : null,
      );
      state = ConnectionHealthState(report: report);
    } on Object {
      state = ConnectionHealthState(report: state.report);
      rethrow;
    }
  }

  Future<ServerReach> _ping() async {
    final dio = ref.read(dioProvider);
    final times = <int>[];
    for (var i = 0; i < pings; i++) {
      final watch = Stopwatch()..start();
      try {
        await dio.get<void>(
          '/actuator/health',
          options: Options(
            sendTimeout: pingTimeout,
            receiveTimeout: pingTimeout,
          ),
        );
      } on DioException catch (e) {
        // Only the first call can tell offline from a server that's in
        // trouble; a later failure means the line dropped part-way.
        return ServerReach(
          reach: _offline(e) ? Reach.offline : Reach.serverTrouble,
        );
      }
      times.add(watch.elapsedMilliseconds);
    }
    final first = times.first;
    final rest = [...times.skip(1)]..sort();
    final restMedian = rest[rest.length ~/ 2];
    final wokeUp =
        first >= wakeUpAtLeast.inMilliseconds &&
        first >= restMedian * wakeUpFactor;
    final all = [...times]..sort();
    return ServerReach(
      reach: Reach.reached,
      medianMs: wokeUp ? restMedian : all[all.length ~/ 2],
      firstMs: first,
      wokeUp: wokeUp,
    );
  }

  static bool _offline(DioException e) => switch (e.type) {
    DioExceptionType.connectionError ||
    DioExceptionType.connectionTimeout => true,
    DioExceptionType.unknown => e.response == null,
    _ => false,
  };

  Future<(Map<ServiceHealthKey, ServiceHealth>, DetailsMissing?)>
  _details() async {
    try {
      final health = await ref.read(apiProvider).connectionHealth.getHealth();
      return (
        {
          for (final service in health.services ?? const <ServiceHealth>[])
            if (service.key != null) service.key!: service,
        },
        null,
      );
    } on DioException catch (e) {
      final missing = e.response?.statusCode == 401
          ? DetailsMissing.signedOut
          : _offline(e)
          ? DetailsMissing.offline
          : DetailsMissing.noAnswer;
      return (const <ServiceHealthKey, ServiceHealth>{}, missing);
    }
  }

  Future<List<TypeAndStatus>?> _syncTypes() async {
    try {
      final status = await ref.read(syncBackendProvider).status();
      return [
        for (final s in status.types ?? const <TypeStatus>[])
          if (s.importable == true)
            if (SyncType.forKey(s.key ?? '') case final type?) (type, s),
      ];
    } on Object {
      // The row still says what the server's check found.
      return null;
    }
  }

  /// Stops or starts warning that Health Connect can't read in the
  /// background (FR-SET-05), then checks again.
  Future<void> setBackgroundWarningOff(bool off) async {
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.hcBackgroundWarningOff, off);
    await check();
  }

  Future<PhoneHealthConnect> _healthConnect() async {
    final connected = ref.read(healthSyncProvider).connected;
    final source = ref.read(healthSyncSourceProvider);
    HealthConnectAvailability? availability;
    bool? background;
    try {
      availability = await source.availability().timeout(phoneTimeout);
      if (connected && availability == HealthConnectAvailability.available) {
        background = await source.backgroundGranted().timeout(phoneTimeout);
      }
    } on Object {
      // Not an Android phone, or Health Connect didn't answer: unknown.
    }
    final store = ref.read(deviceStoreProvider);
    // Allowed now: forget the choice, so turning it off again warns again.
    if (background == true &&
        (store.getBool(DeviceKeys.hcBackgroundWarningOff) ?? false)) {
      await store.remove(DeviceKeys.hcBackgroundWarningOff);
    }
    return PhoneHealthConnect(
      availability: availability,
      connected: connected,
      background: background,
      backgroundWarningOff:
          store.getBool(DeviceKeys.hcBackgroundWarningOff) ?? false,
    );
  }
}
