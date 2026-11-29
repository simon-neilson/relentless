/// Records read from Health Connect, in the shapes sync needs: values and
/// times, Health Connect's record id, and the app and device that wrote them
/// (FR-DEV-05). Independent of the `health` plugin, so the sync engine can be
/// tested with a fake Health Connect.
library;

/// One reading of a type stored as a measurement.
class HcReading {
  const HcReading({
    required this.id,
    required this.type,
    required this.at,
    required this.value,
    this.value2,
    this.origin,
    this.device,
  });

  final String id;

  /// The registry key, such as `weight`.
  final String type;
  final DateTime at;

  /// In the registry's unit; systolic for blood pressure.
  final double value;

  /// Diastolic, for blood pressure.
  final double? value2;
  final String? origin;
  final String? device;
}

class HcExercise {
  const HcExercise({
    required this.id,
    required this.start,
    required this.end,
    required this.exerciseType,
    this.title,
    this.distanceM,
    this.origin,
    this.device,
  });

  final String id;
  final DateTime start;
  final DateTime end;

  /// Health Connect's exercise type, such as STRENGTH_TRAINING.
  final String exerciseType;
  final String? title;
  final double? distanceM;
  final String? origin;
  final String? device;
}

class HcSleepStage {
  const HcSleepStage(this.stage, this.start, this.end);

  /// awake, light, deep, rem, sleeping, outOfBed, awakeInBed or unknown.
  final String stage;
  final DateTime start;
  final DateTime end;
}

class HcSleep {
  const HcSleep({
    required this.id,
    required this.start,
    required this.end,
    this.stages = const [],
    this.origin,
    this.device,
  });

  final String id;
  final DateTime start;
  final DateTime end;
  final List<HcSleepStage> stages;
  final String? origin;
  final String? device;
}

/// A heart-rate sample.
class HcSample {
  const HcSample(this.at, this.bpm);

  final DateTime at;
  final int bpm;
}

/// Health Connect's total of a cumulative type over one interval.
class HcTotal {
  const HcTotal(this.start, this.value, {this.origins = const []});

  final DateTime start;
  final double value;
  final List<String> origins;
}

/// Records of one type, changed or read.
class HcRecords {
  const HcRecords({
    this.readings = const [],
    this.exercises = const [],
    this.sleep = const [],
    this.samples = const [],
    this.touched = const [],
  });

  final List<HcReading> readings;
  final List<HcExercise> exercises;
  final List<HcSleep> sleep;
  final List<HcSample> samples;

  /// When records of a daily-total type started, to know which days to
  /// recount: Health Connect's totals, not these records, become the days.
  final List<DateTime> touched;

  bool get isEmpty =>
      readings.isEmpty &&
      exercises.isEmpty &&
      sleep.isEmpty &&
      samples.isEmpty &&
      touched.isEmpty;
}

/// What changed in Health Connect since a changes token (FR-DEV-04).
class HcChanges {
  const HcChanges({
    required this.records,
    required this.deletedIds,
    required this.nextToken,
    required this.hasMore,
    required this.expired,
  });

  final HcRecords records;
  final List<String> deletedIds;
  final String nextToken;
  final bool hasMore;

  /// The token can no longer be used: read the type again from the history.
  final bool expired;
}
