import 'package:health/health.dart';

import '../../../l10n/app_localizations.dart';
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

  String label(AppLocalizations l10n) => probe.label(l10n);

  /// Why the app wants it, for the connect screen (FR-DEV-01).
  String why(AppLocalizations l10n) => switch (this) {
    steps => l10n.syncWhySteps,
    exercise => l10n.syncWhyExercise,
    totalCalories => l10n.syncWhyTotalCalories,
    activeCalories => l10n.syncWhyActiveCalories,
    distance => l10n.syncWhyDistance,
    floors => l10n.syncWhyFloors,
    heartRate => l10n.syncWhyHeartRate,
    restingHeartRate => l10n.syncWhyRestingHeartRate,
    heartRateVariability => l10n.syncWhyHeartRateVariability,
    bloodPressure => l10n.syncWhyBloodPressure,
    oxygenSaturation => l10n.syncWhyOxygenSaturation,
    sleep => l10n.syncWhySleep,
    weight => l10n.syncWhyWeight,
    bodyFat => l10n.syncWhyBodyFat,
    basalMetabolicRate => l10n.syncWhyBasalMetabolicRate,
    leanMass => l10n.syncWhyLeanMass,
    respiratoryRate => l10n.syncWhyRespiratoryRate,
    bodyTemperature => l10n.syncWhyBodyTemperature,
    vo2Max => l10n.syncWhyVo2Max,
    bloodGlucose => l10n.syncWhyBloodGlucose,
    hydration => l10n.syncWhyHydration,
  };

  /// The type for a registry key, or null for one the app doesn't read (such
  /// as nutrition).
  static SyncType? forKey(String key) {
    for (final type in values) {
      if (type.name == key) return type;
    }
    return null;
  }
}
