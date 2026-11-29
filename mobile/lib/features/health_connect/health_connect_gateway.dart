import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:health/health.dart';

/// Whether Health Connect can be used on this phone.
enum HealthConnectAvailability { available, needsUpdate, notInstalled }

/// When a record started and ended, and which app wrote it. All the probe
/// needs to know about a record: never its values.
class RecordStamp {
  const RecordStamp({
    required this.start,
    required this.end,
    required this.source,
  });

  final DateTime start;
  final DateTime end;

  /// The app that wrote the record, such as com.sec.android.app.shealth.
  final String source;
}

/// The phone's Health Connect, through the `health` plugin (SPEC §8.2). A thin
/// layer, so tests can stand in for it.
class HealthConnectGateway {
  HealthConnectGateway(this._health);

  final Health _health;
  Future<Health>? _configured;

  /// Opens Health Connect's own settings. See MainActivity.kt.
  static const _settings = MethodChannel('app.relentless/health_connect');

  Future<Health> get _ready =>
      _configured ??= _health.configure().then((_) => _health);

  Future<HealthConnectAvailability> availability() async {
    final status = await (await _ready).getHealthConnectSdkStatus();
    return switch (status) {
      HealthConnectSdkStatus.sdkAvailable =>
        HealthConnectAvailability.available,
      HealthConnectSdkStatus.sdkUnavailableProviderUpdateRequired =>
        HealthConnectAvailability.needsUpdate,
      _ => HealthConnectAvailability.notInstalled,
    };
  }

  /// Opens the Play Store page for Health Connect.
  Future<void> install() async => (await _ready).installHealthConnect();

  /// Shows Health Connect's permission screen for reading [types].
  Future<bool> requestRead(List<HealthDataType> types) async =>
      (await _ready).requestAuthorization(
        types,
        permissions: [for (final _ in types) HealthDataAccess.READ],
      );

  Future<bool> canRead(HealthDataType type) async =>
      await (await _ready).hasPermissions(
        [type],
        permissions: [HealthDataAccess.READ],
      ) ??
      false;

  /// Whether this phone's Health Connect can share more than the 30 days before
  /// access was granted (FR-DEV-03).
  Future<bool> historyAvailable() async =>
      (await _ready).isHealthDataHistoryAvailable();

  Future<bool> historyGranted() async =>
      (await _ready).isHealthDataHistoryAuthorized();

  Future<bool> requestHistory() async =>
      (await _ready).requestHealthDataHistoryAuthorization();

  /// The oldest record of [type] between [from] and [to]. Reads one page.
  Future<RecordStamp?> oldest(
    HealthDataType type,
    DateTime from,
    DateTime to,
  ) async {
    final pages = (await _ready).getHealthDataPages(
      types: [type],
      startTime: from,
      endTime: to,
    );
    await for (final page in pages) {
      // Pages come oldest first. Leaving the loop stops the read.
      if (page.points.isNotEmpty) return _stamp(page.points.first);
      if (page.isLastPageForType) break;
    }
    return null;
  }

  /// The newest record of [type] between [from] and [to].
  Future<RecordStamp?> newest(
    HealthDataType type,
    DateTime from,
    DateTime to,
  ) async {
    final points = await (await _ready).getHealthDataFromTypes(
      types: [type],
      startTime: from,
      endTime: to,
      limit: 1,
    );
    return points.isEmpty ? null : _stamp(points.first);
  }

  /// Every record of [type] between [from] and [to]. For short ranges only.
  Future<List<RecordStamp>> all(
    HealthDataType type,
    DateTime from,
    DateTime to,
  ) async {
    final points = await (await _ready).getHealthDataFromTypes(
      types: [type],
      startTime: from,
      endTime: to,
    );
    return [for (final point in points) _stamp(point)];
  }

  Future<bool> openSettings() async =>
      await _settings.invokeMethod<bool>('openSettings') ?? false;

  RecordStamp _stamp(HealthDataPoint point) => RecordStamp(
    start: point.dateFrom,
    end: point.dateTo,
    source: point.sourceName,
  );
}

final healthConnectGatewayProvider = Provider<HealthConnectGateway>(
  (ref) => HealthConnectGateway(Health()),
);
