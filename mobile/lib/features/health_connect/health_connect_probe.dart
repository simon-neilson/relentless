import 'package:intl/intl.dart';

import 'health_connect_gateway.dart';
import 'probe_types.dart';

enum ProbeStatus {
  /// Health Connect doesn't let the app read this type.
  notShared,

  /// Readable, but there are no records.
  noData,

  /// Readable, with records.
  hasData,

  /// Reading it failed.
  failed,
}

/// What the probe found for one data type.
class ProbeResult {
  const ProbeResult({
    required this.type,
    required this.status,
    this.oldest,
    this.newest,
    this.lastWeek = 0,
    this.sources = const {},
    this.error,
  });

  final ProbeType type;
  final ProbeStatus status;

  /// When the oldest and newest records started.
  final DateTime? oldest;
  final DateTime? newest;

  /// How many records there are from the last seven days.
  final int lastWeek;

  /// The apps that wrote the last week's records.
  final Set<String> sources;
  final String? error;
}

/// The M2 Health Connect probe (SPEC §4.14, §13): which data types this phone
/// shares, and how much history each has.
///
/// It reads only record times and sources, never values, and keeps nothing:
/// the results stay on screen until you leave it.
class HealthConnectProbe {
  HealthConnectProbe(this._gateway, {DateTime Function() clock = DateTime.now})
    : _now = clock;

  final HealthConnectGateway _gateway;
  final DateTime Function() _now;

  /// How far back to look for the oldest record.
  static const lookBack = Duration(days: 3653);
  static const recent = Duration(days: 7);

  /// Probes each type in turn. One failing type doesn't stop the others.
  Stream<ProbeResult> run([List<ProbeType> types = ProbeType.values]) async* {
    for (final type in types) {
      yield await probe(type);
    }
  }

  Future<ProbeResult> probe(ProbeType type) async {
    final now = _now();
    try {
      if (!await _gateway.canRead(type.healthType)) {
        return ProbeResult(type: type, status: ProbeStatus.notShared);
      }
      final oldest = await _gateway.oldest(
        type.healthType,
        now.subtract(lookBack),
        now,
      );
      if (oldest == null) {
        return ProbeResult(type: type, status: ProbeStatus.noData);
      }
      final newest = await _gateway.newest(
        type.healthType,
        now.subtract(lookBack),
        now,
      );
      final lastWeek = await _gateway.all(
        type.healthType,
        now.subtract(recent),
        now,
      );
      return ProbeResult(
        type: type,
        status: ProbeStatus.hasData,
        oldest: oldest.start,
        newest: newest?.start ?? oldest.start,
        lastWeek: lastWeek.length,
        sources: {for (final record in lastWeek) record.source},
      );
    } on Object catch (error) {
      return ProbeResult(
        type: type,
        status: ProbeStatus.failed,
        error: '$error',
      );
    }
  }

  /// Plain text to paste into a chat or an issue. Dates, counts and app names
  /// only: no health values.
  static String summary(
    List<ProbeResult> results, {
    required DateTime at,
    required bool historyGranted,
  }) {
    final date = DateFormat('d MMM yyyy');
    final time = DateFormat('d MMM yyyy HH:mm');
    final lines = [
      'Relentless Health Connect probe, ${time.format(at)}',
      'History beyond 30 days: ${historyGranted ? 'granted' : 'not granted'}',
      '',
      for (final result in results)
        '${result.type.name} (default ${result.type.onByDefault ? 'on' : 'off'}): ${switch (result.status) {
          ProbeStatus.notShared => 'not shared',
          ProbeStatus.noData => 'shared, no records',
          ProbeStatus.failed => 'failed: ${result.error}',
          ProbeStatus.hasData => 'since ${date.format(result.oldest!)}, '
              'latest ${time.format(result.newest!)}, '
              '${result.lastWeek} in the last 7 days'
              '${result.sources.isEmpty ? '' : ', from ${(result.sources.toList()..sort()).join(', ')}'}',
        }}',
    ];
    return lines.join('\n');
  }
}
