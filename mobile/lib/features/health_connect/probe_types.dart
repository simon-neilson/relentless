import 'package:health/health.dart';

import '../../l10n/app_localizations.dart';

/// The Health Connect data types the probe checks: the defaults from the
/// data-type registry in SPEC §4.14, except nutrition, which the app never
/// imports. The probe's results decide which are on by default (M2).
///
/// Health Connect has no skeletal muscle mass record, so that type from the
/// spec's table isn't here.
enum ProbeType {
  steps(HealthDataType.STEPS, onByDefault: true),
  exercise(HealthDataType.WORKOUT, onByDefault: true),
  activeCalories(HealthDataType.ACTIVE_ENERGY_BURNED, onByDefault: true),
  totalCalories(HealthDataType.TOTAL_CALORIES_BURNED, onByDefault: true),
  distance(HealthDataType.DISTANCE_DELTA, onByDefault: true),
  floors(HealthDataType.FLIGHTS_CLIMBED, onByDefault: true),
  heartRate(HealthDataType.HEART_RATE, onByDefault: true),
  restingHeartRate(HealthDataType.RESTING_HEART_RATE, onByDefault: true),
  heartRateVariability(
    HealthDataType.HEART_RATE_VARIABILITY_RMSSD,
    onByDefault: true,
  ),
  // Systolic and diastolic come from the same Health Connect record.
  bloodPressure(HealthDataType.BLOOD_PRESSURE_SYSTOLIC, onByDefault: true),
  oxygenSaturation(HealthDataType.BLOOD_OXYGEN, onByDefault: true),
  sleep(HealthDataType.SLEEP_SESSION, onByDefault: true),
  weight(HealthDataType.WEIGHT, onByDefault: true),
  bodyFat(HealthDataType.BODY_FAT_PERCENTAGE, onByDefault: true),
  leanMass(HealthDataType.LEAN_BODY_MASS, onByDefault: true),
  basalMetabolicRate(HealthDataType.BASAL_ENERGY_BURNED, onByDefault: true),
  respiratoryRate(HealthDataType.RESPIRATORY_RATE, onByDefault: false),
  bodyTemperature(HealthDataType.BODY_TEMPERATURE, onByDefault: false),
  vo2Max(HealthDataType.VO2_MAX, onByDefault: false),
  bloodGlucose(HealthDataType.BLOOD_GLUCOSE, onByDefault: false),
  hydration(HealthDataType.WATER, onByDefault: false);

  const ProbeType(this.healthType, {required this.onByDefault});

  final HealthDataType healthType;

  /// On or off by default in the spec's registry.
  final bool onByDefault;

  String label(AppLocalizations l10n) => switch (this) {
    steps => l10n.hcSteps,
    exercise => l10n.hcExercise,
    activeCalories => l10n.hcActiveCalories,
    totalCalories => l10n.hcTotalCalories,
    distance => l10n.hcDistance,
    floors => l10n.hcFloors,
    heartRate => l10n.hcHeartRate,
    restingHeartRate => l10n.hcRestingHeartRate,
    heartRateVariability => l10n.hcHeartRateVariability,
    bloodPressure => l10n.hcBloodPressure,
    oxygenSaturation => l10n.hcOxygenSaturation,
    sleep => l10n.hcSleep,
    weight => l10n.hcWeight,
    bodyFat => l10n.hcBodyFat,
    leanMass => l10n.hcLeanMass,
    basalMetabolicRate => l10n.hcBasalMetabolicRate,
    respiratoryRate => l10n.hcRespiratoryRate,
    bodyTemperature => l10n.hcBodyTemperature,
    vo2Max => l10n.hcVo2Max,
    bloodGlucose => l10n.hcBloodGlucose,
    hydration => l10n.hcHydration,
  };
}
