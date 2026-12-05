import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../core/device_store.dart';
import 'training_op.dart';

/// The changes made to a live session that are still to reach the server
/// (FR-TRN-15), kept on the phone in the order they were made, so a session
/// logged with no connection is sent as it was done once there is one.
///
/// It holds no session state: what it sends and how far it got goes back to
/// the caller, which shows it.
class TrainingOutbox {
  TrainingOutbox(this._store);

  final SharedPreferencesWithCache _store;

  /// What's waiting, oldest first.
  List<TrainingOp> read() {
    final raw = _store.getString(DeviceKeys.trainingOutbox);
    if (raw == null) return [];
    return (jsonDecode(raw) as List)
        .map((e) => TrainingOp.fromJson((e as Map).cast<String, Object?>()))
        .toList();
  }

  void save(List<TrainingOp> outbox) {
    unawaited(
      _store.setString(
        DeviceKeys.trainingOutbox,
        jsonEncode([for (final op in outbox) op.toJson()]),
      ),
    );
  }

  /// Queues [op], and says how many are waiting.
  int add(TrainingOp op) {
    final outbox = [...read(), op];
    save(outbox);
    return outbox.length;
  }

  /// Queues [op] in place of the last change still waiting if it changes the
  /// same thing the same way, unless that one is already on its way
  /// ([sending] and it's the only one). Says how many are waiting.
  int replaceOrAdd(TrainingOp op, {required bool sending}) {
    final outbox = read();
    if (outbox.isNotEmpty &&
        (!sending || outbox.length > 1) &&
        outbox.last.sameChangeAs(op)) {
      save(outbox.sublist(0, outbox.length - 1));
    }
    return add(op);
  }

  /// Sends what's waiting, in order, until it's all gone or the phone is
  /// offline. A change the server refuses is dropped and reported to
  /// [refused]; [sent] hears how many are still waiting after each one.
  Future<OutboxRun> send(
    Dio dio, {
    required void Function(int waiting) sent,
    required void Function(ApiProblem problem) refused,
  }) async {
    var outbox = read();
    Map<String, Object?>? latest;
    final finished = <String>[];
    while (outbox.isNotEmpty) {
      final op = outbox.first;
      try {
        final response = await dio.request<Object?>(
          op.path,
          data: op.body,
          options: securedOptions.copyWith(method: op.method),
        );
        if (response.data case final Map<dynamic, dynamic> body
            when body.containsKey('exercises')) {
          latest = body.cast<String, Object?>();
        }
        if (op.finishes case final id?) finished.add(id);
      } on DioException catch (error) {
        final problem = ApiProblem.from(error);
        if (problem.kind == ApiProblemKind.offline) {
          return (
            latest: latest,
            finished: finished,
            offlineWith: outbox.length,
          );
        }
        // The server refused it: drop it, say why, and take the server's view.
        refused(problem);
        if (op.finishes case final id?) finished.add(id);
      }
      // Read it again: changes made while this one was on its way were added.
      outbox = read().sublist(1);
      save(outbox);
      sent(outbox.length);
    }
    return (latest: latest, finished: finished, offlineWith: null);
  }

  void clear() => unawaited(_store.remove(DeviceKeys.trainingOutbox));
}

/// How a run of [TrainingOutbox.send] went: the last session view the server
/// sent back, the sessions whose finish reached it, and, when the phone went
/// offline part-way, how many changes are still waiting.
typedef OutboxRun = ({
  Map<String, Object?>? latest,
  List<String> finished,
  int? offlineWith,
});
