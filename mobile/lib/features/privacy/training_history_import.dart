import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:file_selector/file_selector.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../train/session_burns.dart';

/// Loading past training from a file (FR-TRN-26), from Testing tools for now:
/// finished blocks, their sessions on the days they were done, and every set.
/// A dry run says what the file would add before anything is written.

/// A training history file chosen to load. Null when nothing was chosen.
/// Tests replace it.
final chooseTrainingHistoryFileProvider =
    Provider<Future<Uint8List?> Function()>(
      (ref) => () async {
        final file = await openFile(
          acceptedTypeGroups: const [
            XTypeGroup(
              label: 'Training history',
              extensions: ['json'],
              mimeTypes: ['application/json'],
            ),
          ],
        );
        return file?.readAsBytes();
      },
    );

/// What a training history file adds, or would add, from the API.
typedef TrainingHistoryResult = ({
  int blocksAdded,
  int blocksAlreadyThere,
  int sessionsAdded,
  int setsAdded,
  int exercisesYouHave,
  int exercisesFromLibrary,
  int exercisesNew,
  int lengthened,
  int burnsPending,
});

final trainingHistoryImportProvider = Provider<TrainingHistoryImportApi>(
  (ref) => TrainingHistoryImportApi(ref),
);

/// Plain Dio calls rather than the generated client, so the file reaches the
/// API as it was written.
class TrainingHistoryImportApi {
  TrainingHistoryImportApi(this._ref);

  final Ref _ref;

  /// What [file] would add, writing nothing. Throws [FormatException] when
  /// it isn't JSON.
  Future<TrainingHistoryResult> check(Uint8List file) => _post(file, true);

  /// Loads [file].
  Future<TrainingHistoryResult> load(Uint8List file) => _post(file, false);

  /// Has the coach estimate the burns of the sessions just loaded, as many
  /// rounds as it takes. Returns how many it estimated.
  Future<int> estimateBurns(int pending) =>
      estimateSessionBurns(_ref, rounds: (pending / 10).ceil() + 2);

  Future<TrainingHistoryResult> _post(Uint8List file, bool dryRun) async {
    final Object? body;
    try {
      body = jsonDecode(utf8.decode(file));
    } on FormatException {
      throw const FormatException('Not a JSON file');
    }
    if (body is! Map) throw const FormatException('Not a training history');
    final response = await _ref
        .read(dioProvider)
        .post<Map<String, Object?>>(
          '/api/v1/training/history/import',
          queryParameters: {'dryRun': dryRun},
          data: body,
          options: securedOptions.copyWith(
            contentType: Headers.jsonContentType,
            receiveTimeout: const Duration(minutes: 5),
          ),
        );
    final result = response.data ?? const {};
    int count(String key) => (result[key] as num?)?.toInt() ?? 0;
    final blocks = ((result['blocks'] as List?) ?? const [])
        .cast<Map<String, Object?>>();
    final exercises = ((result['exercises'] as List?) ?? const [])
        .cast<Map<String, Object?>>();
    int blocksWhere(String outcome) =>
        blocks.where((b) => b['outcome'] == outcome).length;
    int exercisesFrom(String source) =>
        exercises.where((e) => e['source'] == source).length;
    return (
      blocksAdded: blocksWhere('ADDED'),
      blocksAlreadyThere: blocksWhere('ALREADY_THERE'),
      sessionsAdded: count('sessionsAdded'),
      setsAdded: count('setsAdded'),
      exercisesYouHave: exercisesFrom('EXISTING'),
      exercisesFromLibrary: exercisesFrom('LIBRARY'),
      exercisesNew: exercisesFrom('NEW'),
      lengthened: count('lengthened'),
      burnsPending: count('burnsPending'),
    );
  }
}
