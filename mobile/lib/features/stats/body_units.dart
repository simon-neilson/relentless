import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../profile/profile_setup.dart';
import '../train/weight_units.dart';

/// The body-weight unit from the profile (FR-MEAS-02, D63): kg until it says
/// otherwise.
final bodyWeightUnitProvider = Provider.autoDispose<WeightUnit>((ref) {
  final profile = ref.watch(profileProvider).value;
  return WeightUnit.from(profile?.bodyWeightUnit) ?? WeightUnit.kg;
});

/// Body figures in the body-weight unit (FR-MEAS-02, D63). The server works
/// them out in kg; where body weight is in lb, a figure in kg shows in lb.
/// Anything in another unit stays as it is.
abstract final class BodyUnits {
  /// [value], given in [unit], as shown where body weight is in [body].
  static num? value(num? value, String? unit, WeightUnit body) =>
      value == null || unit != 'kg' || body == WeightUnit.kg
      ? value
      : body.fromKg(value);

  /// [unit] as shown where body weight is in [body]: lb for kg.
  static String? unit(String? unit, WeightUnit body) =>
      unit == 'kg' && body == WeightUnit.lb ? 'lb' : unit;

  /// A response as the API gives it, with the figures it gives in kg
  /// converted for [body]: [fields] of the object itself, [lists] by key to
  /// the fields of each of their items, and [objects] by key to the fields
  /// of that object. Its `unit`, when it has one, reads lb.
  static Map<String, Object?> convert(
    Map<String, Object?> json,
    WeightUnit body, {
    Set<String> fields = const {},
    Map<String, Set<String>> lists = const {},
    Map<String, Set<String>> objects = const {},
  }) {
    if (body == WeightUnit.kg) return json;
    Map<String, Object?> some(Map<String, Object?> from, Set<String> keys) => {
      for (final MapEntry(:key, :value) in from.entries)
        key: keys.contains(key) && value is num
            ? body.fromKg(value)
            : key == 'unit' && value == 'kg'
            ? 'lb'
            : value,
    };
    final out = some(json, fields);
    for (final MapEntry(key: name, value: keys) in lists.entries) {
      final items = json[name];
      if (items is List) {
        out[name] = [
          for (final item in items)
            item is Map ? some(item.cast<String, Object?>(), keys) : item,
        ];
      }
    }
    for (final MapEntry(key: name, value: keys) in objects.entries) {
      final item = json[name];
      if (item is Map) out[name] = some(item.cast<String, Object?>(), keys);
    }
    return out;
  }

  /// [items] as the API gives them, each with its own `unit`: those in kg
  /// get their [fields] converted for [body] and read lb; the rest stay.
  static List<Map<String, Object?>> items(
    Iterable<Map<String, Object?>> items,
    WeightUnit body,
    Set<String> fields,
  ) => [
    for (final item in items)
      item['unit'] == 'kg' ? convert(item, body, fields: fields) : item,
  ];
}

/// A goal as the API gives it, with its figures in [body]'s unit when the
/// goal is in kg (FR-MEAS-02): its value, start, target and pace, its
/// milestones and its parts.
Map<String, Object?> goalIn(Map<String, Object?> goal, WeightUnit body) {
  if (body == WeightUnit.kg || goal['unit'] != 'kg') return goal;
  final out = BodyUnits.convert(
    goal,
    body,
    fields: const {
      'value',
      'start',
      'target',
      'targetHigh',
      'expected',
      'neededPerWeek',
      'recentChange',
    },
    lists: const {
      'parts': {'value', 'target', 'expected'},
    },
  );
  final milestones = goal['milestones'];
  if (milestones is Map) {
    out['milestones'] = BodyUnits.convert(
      milestones.cast<String, Object?>(),
      body,
      fields: const {'nextNeededPerWeek', 'plannedFrom', 'toGo'},
      lists: const {
        'items': {'value'},
      },
    );
  }
  return out;
}
