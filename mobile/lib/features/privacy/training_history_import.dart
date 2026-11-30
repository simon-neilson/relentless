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

  /// Loads [file] a block at a time, oldest first, so [onBlock] can say how
  /// far it has got: blocks done, of how many, and the one being saved. Each
  /// block goes in whole or not at all, and a block already loaded is left
  /// out, so loading again after a failure carries on where it stopped.
  Future<TrainingHistoryResult> load(
    Uint8List file, {
    void Function(int done, int total, String? saving)? onBlock,
  }) async {
    final body = _decode(file);
    final blocks = (body['blocks'] as List?) ?? const [];
    if (blocks.length <= 1) {
      onBlock?.call(0, blocks.length, _name(blocks.firstOrNull));
      final result = await _send(body, false);
      onBlock?.call(blocks.length, blocks.length, null);
      return result;
    }
    TrainingHistoryResult? sum;
    for (final (index, block) in blocks.indexed) {
      onBlock?.call(index, blocks.length, _name(block));
      final last = index == blocks.length - 1;
      final step = await _send({
        ...body,
        'blocks': [block],
        // Sessions already logged are given their length once, at the end.
        'lengthen': last ? body['lengthen'] : null,
      }, false);
      sum = sum == null ? step : _add(sum, step);
    }
    onBlock?.call(blocks.length, blocks.length, null);
    return sum!;
  }

  /// Has the coach estimate the burns of the sessions just loaded, as many
  /// rounds as it takes. Returns how many it estimated; [onProgress] hears
  /// how many so far and how many remain after each round.
  Future<int> estimateBurns(
    int pending, {
    void Function(int estimated, int remaining)? onProgress,
  }) => estimateSessionBurns(
    _ref,
    rounds: (pending / 10).ceil() + 2,
    onProgress: onProgress,
  );

  static String? _name(Object? block) =>
      block is Map ? block['name'] as String? : null;

  static TrainingHistoryResult _add(
    TrainingHistoryResult a,
    TrainingHistoryResult b,
  ) => (
    blocksAdded: a.blocksAdded + b.blocksAdded,
    blocksAlreadyThere: a.blocksAlreadyThere + b.blocksAlreadyThere,
    sessionsAdded: a.sessionsAdded + b.sessionsAdded,
    setsAdded: a.setsAdded + b.setsAdded,
    // The first block's call adds every exercise the file uses.
    exercisesYouHave: a.exercisesYouHave,
    exercisesFromLibrary: a.exercisesFromLibrary,
    exercisesNew: a.exercisesNew,
    lengthened: a.lengthened + b.lengthened,
    burnsPending: a.burnsPending + b.burnsPending,
  );

  static Map<String, Object?> _decode(Uint8List file) {
    final Object? body;
    try {
      body = jsonDecode(utf8.decode(file));
    } on FormatException {
      throw const FormatException('Not a JSON file');
    }
    if (body is! Map) throw const FormatException('Not a training history');
    return body.cast<String, Object?>();
  }

  Future<TrainingHistoryResult> _post(Uint8List file, bool dryRun) =>
      _send(_decode(file), dryRun);

  Future<TrainingHistoryResult> _send(
    Map<String, Object?> body,
    bool dryRun,
  ) async {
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
