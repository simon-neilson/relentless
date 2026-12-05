import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'hc_records.dart';

/// One Apple Health sample, as the iPhone's channel hands it over
/// (ios/Runner/HealthKitChannel.swift). Values are already in the registry's
/// units, except fractions (oxygen saturation, body fat) and glucose in
/// mg/dL, which `HealthKitSyncSource` converts.
class HkSample {
  const HkSample({
    required this.uuid,
    required this.type,
    required this.start,
    required this.end,
    this.value,
    this.value2,
    this.category,
    this.activity,
    this.distanceM,
    this.source,
    this.device,
  });

  factory HkSample.fromMap(Map<Object?, Object?> map) => HkSample(
    uuid: map['uuid']! as String,
    type: map['type']! as String,
    start: _time(map['start']),
    end: _time(map['end']),
    value: (map['value'] as num?)?.toDouble(),
    value2: (map['value2'] as num?)?.toDouble(),
    category: (map['category'] as num?)?.toInt(),
    activity: map['activity'] as String?,
    distanceM: (map['distance'] as num?)?.toDouble(),
    source: map['source'] as String?,
    device: map['device'] as String?,
  );

  static DateTime _time(Object? millis) =>
      DateTime.fromMillisecondsSinceEpoch((millis! as num).toInt());

  /// HealthKit's UUID: the record's external id (IPHONE.md §3).
  final String uuid;

  /// Its HealthKit type, as the registry names it.
  final String type;
  final DateTime start;
  final DateTime end;

  /// A quantity's value; systolic for blood pressure.
  final double? value;

  /// Diastolic, for blood pressure.
  final double? value2;

  /// A category's value, such as a sleep stage.
  final int? category;

  /// A workout's type, in Health Connect's names.
  final String? activity;
  final double? distanceM;

  /// The app that wrote it (its bundle ID) and the device's model. Never a
  /// name a person gave their phone.
  final String? source;
  final String? device;
}

/// A page of what changed in one HealthKit type since an anchor.
class HkChangePage {
  const HkChangePage({
    required this.added,
    required this.deleted,
    required this.anchor,
    required this.more,
  });

  final List<HkSample> added;
  final List<String> deleted;

  /// The anchor to read from next; null if HealthKit gave none.
  final String? anchor;

  /// Whether the page was full, so there may be more.
  final bool more;
}

/// The iPhone's reach into Apple Health (`app.relentless/healthkit`). An
/// interface, so the Linux tests run `HealthKitSyncSource` against a fake.
abstract interface class HealthKitChannel {
  Future<bool> available();

  /// Shows Apple Health's permission sheet for [types]. True once it was
  /// dealt with: iOS never says what was allowed.
  Future<bool> requestRead(List<String> types);

  /// Whether the sheet has been shown for [types].
  Future<bool> asked(List<String> types);

  /// Every sample of [type] that started between [from] and [to].
  Future<List<HkSample>> samples(String type, DateTime from, DateTime to);

  /// An anchor that reads only what arrives from now on.
  Future<String> anchor(String type);

  /// What was added and deleted in [type] since [anchor].
  Future<HkChangePage> changes(String type, String anchor);

  /// Apple Health's own hourly totals of [type] across every app, with their
  /// overlap removed (FR-DEV-11).
  Future<List<HcTotal>> hourly(String type, DateTime from, DateTime to);

  /// Apple Health's total of [type] over one period; null with no data.
  Future<double?> total(String type, DateTime from, DateTime to);

  /// Asks Apple Health to wake the app when [types] get new data.
  Future<void> enableBackground(List<String> types);

  /// Stops the wake-ups, on disconnecting.
  Future<void> disableBackground();

  /// A background run is over, so iOS can be told (IPHONE.md §4).
  Future<void> backgroundDone();

  /// Opens the Health app: iOS has no way to open Relentless's page in it.
  Future<void> openHealthApp();
}

final healthKitChannelProvider = Provider<HealthKitChannel>(
  (ref) => const MethodHealthKitChannel(),
);

class MethodHealthKitChannel implements HealthKitChannel {
  const MethodHealthKitChannel();

  static const _channel = MethodChannel('app.relentless/healthkit');

  static int _millis(DateTime at) => at.millisecondsSinceEpoch;

  @override
  Future<bool> available() async =>
      await _channel.invokeMethod<bool>('available') ?? false;

  @override
  Future<bool> requestRead(List<String> types) async =>
      await _channel.invokeMethod<bool>('requestRead', {'types': types}) ??
      false;

  @override
  Future<bool> asked(List<String> types) async =>
      await _channel.invokeMethod<bool>('asked', {'types': types}) ?? false;

  @override
  Future<List<HkSample>> samples(
    String type,
    DateTime from,
    DateTime to,
  ) async {
    final list = await _channel.invokeListMethod<Object?>('samples', {
      'type': type,
      'from': _millis(from),
      'to': _millis(to),
    });
    return [
      for (final item in list ?? const <Object?>[])
        HkSample.fromMap(item! as Map<Object?, Object?>),
    ];
  }

  @override
  Future<String> anchor(String type) async =>
      await _channel.invokeMethod<String>('anchor', {'type': type}) ?? '';

  @override
  Future<HkChangePage> changes(String type, String anchor) async {
    final page = await _channel.invokeMapMethod<String, Object?>('changes', {
      'type': type,
      'anchor': anchor,
    });
    return HkChangePage(
      added: [
        for (final item in page?['added'] as List<Object?>? ?? const [])
          HkSample.fromMap(item! as Map<Object?, Object?>),
      ],
      deleted: [
        for (final id in page?['deleted'] as List<Object?>? ?? const [])
          id! as String,
      ],
      anchor: page?['anchor'] as String?,
      more: page?['more'] as bool? ?? false,
    );
  }

  @override
  Future<List<HcTotal>> hourly(String type, DateTime from, DateTime to) async {
    final list = await _channel.invokeListMethod<Object?>('hourly', {
      'type': type,
      'from': _millis(from),
      'to': _millis(to),
    });
    return [
      for (final item in list ?? const <Object?>[])
        if (item case {'start': final num start, 'value': final num value})
          HcTotal(
            DateTime.fromMillisecondsSinceEpoch(start.toInt()),
            value.toDouble(),
          ),
    ];
  }

  @override
  Future<double?> total(String type, DateTime from, DateTime to) async =>
      (await _channel.invokeMethod<num>('total', {
        'type': type,
        'from': _millis(from),
        'to': _millis(to),
      }))?.toDouble();

  @override
  Future<void> enableBackground(List<String> types) =>
      _channel.invokeMethod<void>('enableBackground', {'types': types});

  @override
  Future<void> disableBackground() =>
      _channel.invokeMethod<void>('disableBackground');

  @override
  Future<void> backgroundDone() =>
      _channel.invokeMethod<void>('backgroundDone');

  @override
  Future<void> openHealthApp() => _channel.invokeMethod<void>('openHealthApp');
}
