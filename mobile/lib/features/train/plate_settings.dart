import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// A step of the warm-up ramp: a share of the working weight, 0 for the
/// empty bar, and its reps (`training.warmupRamp`).
typedef RampStep = ({num percent, int reps});

/// Your plates in each unit and the warm-up ramp (FR-TRN-20), from your
/// settings, kept on the phone so the plate calculator works offline.
@immutable
class PlateSettings {
  const PlateSettings({required this.kg, required this.lb, required this.ramp});

  /// The defaults in settings/defaults.yml, until the server's are known.
  static const defaults = PlateSettings(
    kg: [25, 20, 15, 10, 5, 2.5, 1.25],
    lb: [45, 35, 25, 10, 5, 2.5],
    ramp: [
      (percent: 0, reps: 10),
      (percent: 50, reps: 5),
      (percent: 70, reps: 3),
      (percent: 85, reps: 1),
    ],
  );

  static const kgKey = 'training.plates.kg';
  static const lbKey = 'training.plates.lb';
  static const rampKey = 'training.warmupRamp';

  final List<num> kg;
  final List<num> lb;
  final List<RampStep> ramp;

  /// The plates for weights in [unit], `KG` or `LB`.
  List<num> plates(String unit) => unit == 'LB' ? lb : kg;

  /// The settings' key for the plates in [unit].
  static String keyFor(String unit) => unit == 'LB' ? lbKey : kgKey;

  PlateSettings withPlates(String unit, List<num> plates) => PlateSettings(
    kg: unit == 'LB' ? kg : plates,
    lb: unit == 'LB' ? plates : lb,
    ramp: ramp,
  );

  /// From the settings [values] by key, keeping these for any missing or
  /// not as expected.
  PlateSettings merged(Map<String, Object?> values) => PlateSettings(
    kg: _numbers(values[kgKey]) ?? kg,
    lb: _numbers(values[lbKey]) ?? lb,
    ramp: _steps(values[rampKey]) ?? ramp,
  );

  Map<String, Object?> toJson() => {
    kgKey: kg,
    lbKey: lb,
    rampKey: [
      for (final s in ramp) {'percent': s.percent, 'reps': s.reps},
    ],
  };

  static List<num>? _numbers(Object? value) =>
      value is List && value.every((v) => v is num) ? value.cast<num>() : null;

  static List<RampStep>? _steps(Object? value) {
    if (value is! List) return null;
    final steps = <RampStep>[];
    for (final v in value) {
      if (v is! Map || v['percent'] is! num || v['reps'] is! int) return null;
      steps.add((percent: v['percent'] as num, reps: v['reps'] as int));
    }
    return steps;
  }

  @override
  bool operator ==(Object other) =>
      other is PlateSettings &&
      listEquals(other.kg, kg) &&
      listEquals(other.lb, lb) &&
      listEquals(other.ramp, ramp);

  @override
  int get hashCode =>
      Object.hash(Object.hashAll(kg), Object.hashAll(lb), Object.hashAll(ramp));
}

final plateSettingsProvider =
    NotifierProvider<PlateSettingsController, PlateSettings>(
      PlateSettingsController.new,
    );

/// Your plates and ramp: the phone's copy at once, then the server's.
class PlateSettingsController extends Notifier<PlateSettings> {
  @override
  PlateSettings build() {
    unawaited(Future.microtask(_refresh));
    final raw = ref
        .read(deviceStoreProvider)
        .getString(DeviceKeys.trainingPlates);
    if (raw == null) return PlateSettings.defaults;
    try {
      return PlateSettings.defaults.merged(
        (jsonDecode(raw) as Map).cast<String, Object?>(),
      );
    } on Object {
      return PlateSettings.defaults;
    }
  }

  Future<void> _refresh() async {
    try {
      _take(await ref.read(apiProvider).settings.getSettings());
    } on Object {
      // Offline: the phone's copy stands.
    }
  }

  void _take(SettingsResponse response) {
    if (!ref.mounted) return;
    final values = {
      for (final s in response.settings ?? const <SettingValue>[])
        if (s.key != null) s.key!: s.value,
    };
    _keep(state.merged(values));
  }

  void _keep(PlateSettings settings) {
    state = settings;
    unawaited(
      ref
          .read(deviceStoreProvider)
          .setString(DeviceKeys.trainingPlates, jsonEncode(settings.toJson())),
    );
  }

  /// Changes your plates in [unit] to [plates], here at once and then in
  /// your settings.
  Future<void> setPlates(String unit, List<num> plates) async {
    final sorted = [...plates]..sort((a, b) => b.compareTo(a));
    _keep(state.withPlates(unit, sorted));
    try {
      _take(
        await ref
            .read(apiProvider)
            .settings
            .patchSettings(
              body: {PlateSettings.keyFor(unit): JsonNode(sorted)},
            ),
      );
    } on Object {
      // Offline, it's kept on the phone until your settings are next fetched.
    }
  }
}
