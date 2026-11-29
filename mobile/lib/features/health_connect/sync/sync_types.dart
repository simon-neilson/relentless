import 'package:health/health.dart';

import '../probe_types.dart';

/// How a registry type is read and sent (the backend's `storedAs`).
enum SyncKind { dailyTotal, exercise, measurement, sleep, heartRate }

/// The phone's side of the data-type registry (SPEC §4.14, FR-DEV-02). The
/// registry itself is configuration on the server, which says which types are
/// on; this maps its keys to Health Connect. The keys are the same as the
/// probe's, and the backend's `sync/health-connect-types.yml`.
enum SyncType {
  steps(SyncKind.dailyTotal, [HealthDataType.STEPS]),
  exercise(SyncKind.exercise, [HealthDataType.WORKOUT]),
  totalCalories(SyncKind.dailyTotal, [HealthDataType.TOTAL_CALORIES_BURNED]),
  activeCalories(SyncKind.dailyTotal, [HealthDataType.ACTIVE_ENERGY_BURNED]),
  distance(SyncKind.dailyTotal, [HealthDataType.DISTANCE_DELTA]),
  floors(SyncKind.dailyTotal, [HealthDataType.FLIGHTS_CLIMBED]),
  heartRate(SyncKind.heartRate, [HealthDataType.HEART_RATE]),
  restingHeartRate(SyncKind.measurement, [HealthDataType.RESTING_HEART_RATE]),
  heartRateVariability(SyncKind.measurement, [
    HealthDataType.HEART_RATE_VARIABILITY_RMSSD,
  ]),
  bloodPressure(SyncKind.measurement, [
    HealthDataType.BLOOD_PRESSURE_SYSTOLIC,
    HealthDataType.BLOOD_PRESSURE_DIASTOLIC,
  ]),
  oxygenSaturation(SyncKind.measurement, [HealthDataType.BLOOD_OXYGEN]),
  sleep(SyncKind.sleep, [
    HealthDataType.SLEEP_SESSION,
    HealthDataType.SLEEP_AWAKE,
    HealthDataType.SLEEP_AWAKE_IN_BED,
    HealthDataType.SLEEP_LIGHT,
    HealthDataType.SLEEP_DEEP,
    HealthDataType.SLEEP_REM,
    HealthDataType.SLEEP_ASLEEP,
    HealthDataType.SLEEP_OUT_OF_BED,
    HealthDataType.SLEEP_UNKNOWN,
  ]),
  weight(SyncKind.measurement, [HealthDataType.WEIGHT]),
  bodyFat(SyncKind.measurement, [HealthDataType.BODY_FAT_PERCENTAGE]),
  basalMetabolicRate(SyncKind.measurement, [
    HealthDataType.BASAL_ENERGY_BURNED,
  ]),
  leanMass(SyncKind.measurement, [HealthDataType.LEAN_BODY_MASS]),
  respiratoryRate(SyncKind.measurement, [HealthDataType.RESPIRATORY_RATE]),
  bodyTemperature(SyncKind.measurement, [HealthDataType.BODY_TEMPERATURE]),
  vo2Max(SyncKind.measurement, [HealthDataType.VO2_MAX]),
  bloodGlucose(SyncKind.measurement, [HealthDataType.BLOOD_GLUCOSE]),
  hydration(SyncKind.measurement, [HealthDataType.WATER]);

  const SyncType(this.kind, this.healthTypes);

  final SyncKind kind;

  /// What to ask Health Connect for. The first is the one permission is
  /// checked on.
  final List<HealthDataType> healthTypes;

  HealthDataType get primary => healthTypes.first;

  /// The probe's entry for the same type: its label.
  ProbeType get probe => ProbeType.values.byName(name);

  /// The type for a registry key, or null for one the app doesn't read (such
  /// as nutrition).
  static SyncType? forKey(String key) {
    for (final type in values) {
      if (type.name == key) return type;
    }
    return null;
  }
}
