import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:file_selector/file_selector.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import 'session_burns.dart';

/// Bringing sessions in from another workout app's CSV export (FR-TRN-50).
/// The server reads the file, leaves out what's already here, and with a dry
/// run says what it would add before anything is written.

/// A CSV file chosen to import. Null when nothing was chosen. Tests replace it.
final chooseWorkoutCsvProvider = Provider<Future<Uint8List?> Function()>(
  (ref) => () async {
    final file = await openFile(
      acceptedTypeGroups: const [
        XTypeGroup(
          label: 'CSV',
          extensions: ['csv'],
          mimeTypes: ['text/csv', 'text/comma-separated-values'],
          uniformTypeIdentifiers: ['public.comma-separated-values-text'],
        ),
      ],
    );
    return file?.readAsBytes();
  },
);

/// The unit a file's weights are read in when its columns don't say.
enum WorkoutCsvUnit { kg, lb }

final workoutAppImportProvider = Provider<WorkoutAppImportApi>(
  (ref) => WorkoutAppImportApi(ref),
);

class WorkoutAppImportApi {
  WorkoutAppImportApi(this._ref);

  final Ref _ref;

  /// What [file] would add, writing nothing.
  Future<WorkoutCsvImportResult> check(Uint8List file, WorkoutCsvUnit unit) =>
      _send(file, unit, dryRun: true);

  /// Adds what [file] holds that isn't here yet.
  Future<WorkoutCsvImportResult> load(Uint8List file, WorkoutCsvUnit unit) =>
      _send(file, unit, dryRun: false);

  /// Has the server work out the burns of the sessions just added, following
  /// along until none remain or [stop] says to stop following.
  Future<int?> estimateBurns({
    void Function(int remaining)? onProgress,
    bool Function()? stop,
  }) => followSessionBurns(_ref, onProgress: onProgress, stop: stop);

  /// The unit your profile uses, to read a file that doesn't say.
  Future<WorkoutCsvUnit> defaultUnit() async {
    try {
      final profile = await _ref.read(apiProvider).me.getMe();
      return profile.units == ProfileResponseUnits.imperial
          ? WorkoutCsvUnit.lb
          : WorkoutCsvUnit.kg;
    } on Object {
      return WorkoutCsvUnit.kg;
    }
  }

  Future<WorkoutCsvImportResult> _send(
    Uint8List file,
    WorkoutCsvUnit unit, {
    required bool dryRun,
  }) {
    // A form can be sent once, so each call makes its own.
    final form = FormData()
      ..files.add(
        MapEntry(
          'file',
          MultipartFile.fromBytes(
            file,
            filename: 'workouts.csv',
            contentType: DioMediaType('text', 'csv'),
          ),
        ),
      );
    return _ref
        .read(apiProvider)
        .training
        .postTrainingHistoryWorkoutApp(
          dryRun: dryRun,
          weightUnit: unit == WorkoutCsvUnit.lb
              ? PostApiV1TrainingHistoryWorkoutAppWeightUnit.lb
              : PostApiV1TrainingHistoryWorkoutAppWeightUnit.kg,
          body: form,
          options: Options(receiveTimeout: const Duration(minutes: 5)),
        );
  }
}
