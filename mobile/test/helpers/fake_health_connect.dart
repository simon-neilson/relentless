import 'package:health/health.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';

/// Health Connect, answered by the test: which types are readable, and the
/// records each has.
class FakeHealthConnect extends HealthConnectGateway {
  FakeHealthConnect({
    this.available = HealthConnectAvailability.available,
    Set<HealthDataType>? readable,
    Map<HealthDataType, List<RecordStamp>>? records,
    this.failing = const {},
    this.granted = true,
  }) : readable = readable ?? {},
       records = records ?? {},
       super(Health());

  HealthConnectAvailability available;
  final Set<HealthDataType> readable;
  final Map<HealthDataType, List<RecordStamp>> records;
  final Set<HealthDataType> failing;

  /// Whether access was already given, before this run asks. Until then (or
  /// until [requestRead]), nothing is readable.
  bool granted;
  bool historyAsked = false;
  List<HealthDataType>? asked;

  @override
  Future<HealthConnectAvailability> availability() async => available;

  @override
  Future<bool> requestRead(List<HealthDataType> types) async {
    asked = types;
    granted = true;
    return true;
  }

  @override
  Future<bool> canRead(HealthDataType type) async =>
      granted && readable.contains(type);

  @override
  Future<bool> historyAvailable() async => true;

  @override
  Future<bool> historyGranted() async => historyAsked;

  @override
  Future<bool> requestHistory() async => historyAsked = true;

  List<RecordStamp> _in(HealthDataType type, DateTime from, DateTime to) {
    if (failing.contains(type)) throw StateError('rate limited');
    return [
      for (final record in records[type] ?? const <RecordStamp>[])
        if (!record.start.isBefore(from) && record.start.isBefore(to)) record,
    ]..sort((a, b) => a.start.compareTo(b.start));
  }

  @override
  Future<RecordStamp?> oldest(
    HealthDataType type,
    DateTime from,
    DateTime to,
  ) async {
    final found = _in(type, from, to);
    return found.isEmpty ? null : found.first;
  }

  @override
  Future<RecordStamp?> newest(
    HealthDataType type,
    DateTime from,
    DateTime to,
  ) async {
    final found = _in(type, from, to);
    return found.isEmpty ? null : found.last;
  }

  @override
  Future<List<RecordStamp>> all(
    HealthDataType type,
    DateTime from,
    DateTime to,
  ) async => _in(type, from, to);

  @override
  Future<bool> openSettings() async => true;
}
