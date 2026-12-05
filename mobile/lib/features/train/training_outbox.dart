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

  /// Sends what's waiting, in order, until it's all gone or one has to wait.
  /// What each answer does is the rule every queue shares
  /// ([ApiProblem.queued], D80): with no connection or trouble on the
  /// server the change stays, with everything after it, to go again later;
  /// anything else lets it go, and the run says the session should be read
  /// again. A change refused for good, or one that clashed with a change made
  /// elsewhere, is reported to [refused]; [sent] hears how many are still
  /// waiting after each one.
  ///
  /// [versions] are the logged sets' versions as last seen from the server,
  /// by id: a change to one is sent as made from that version, so a set
  /// changed on another device since isn't written over (FR-SYNC-05). Each
  /// answer brings them up to date for the changes after it.
  Future<OutboxRun> send(
    Dio dio, {
    required void Function(int waiting) sent,
    required void Function(ApiProblem problem) refused,
    Map<String, int> versions = const {},
  }) async {
    final known = {...versions};
    var outbox = read();
    Map<String, Object?>? latest;
    final finished = <String>[];
    var reload = false;
    while (outbox.isNotEmpty) {
      final first = outbox.first;
      final op = first.madeFrom(known[first.setId]);
      try {
        final response = await dio.request<Object?>(
          op.path,
          data: op.body,
          options: securedOptions.copyWith(method: op.method),
        );
        if (response.data case final Map<dynamic, dynamic> body
            when body.containsKey('exercises')) {
          latest = body.cast<String, Object?>();
          known.addAll(setVersions(latest));
        }
        if (op.finishes case final id?) finished.add(id);
      } on DioException catch (error) {
        final problem = ApiProblem.from(error);
        switch (problem.queued) {
          case QueuedAnswer.retry:
            return (
              latest: latest,
              finished: finished,
              waitingWith: outbox.length,
              offline: problem.kind == ApiProblemKind.offline,
              reload: reload,
            );
          case QueuedAnswer.gone:
            // What it changed isn't there any more. Reading the session
            // again shows what is, or lets the session go if it's that.
            break;
          case QueuedAnswer.conflict:
            refused(ApiProblem.changedElsewhere);
          case QueuedAnswer.refused:
            refused(problem);
        }
        reload = true;
        if (op.finishes case final id?) finished.add(id);
      }
      // Read it again: changes made while this one was on its way were added.
      outbox = read().sublist(1);
      save(outbox);
      sent(outbox.length);
    }
    return (
      latest: latest,
      finished: finished,
      waitingWith: null,
      offline: false,
      reload: reload,
    );
  }

  void clear() => unawaited(_store.remove(DeviceKeys.trainingOutbox));
}

/// How a run of [TrainingOutbox.send] went: the last session view the server
/// sent back, the sessions whose finish reached it, how many changes still
/// wait when one had to wait ([offline] when that was for want of a
/// connection rather than trouble on the server), and whether a change was
/// let go, so the session should be read again.
typedef OutboxRun = ({
  Map<String, Object?>? latest,
  List<String> finished,
  int? waitingWith,
  bool offline,
  bool reload,
});

/// The logged sets' versions in session [view], by id (FR-SYNC-02).
Map<String, int> setVersions(Map<String, Object?>? view) => {
  for (final exercise in (view?['exercises'] as List<Object?>?) ?? const [])
    for (final set
        in ((exercise as Map<String, Object?>?)?['sets'] as List<Object?>?) ??
            const [])
      if (set case {'id': final String id, 'version': final int version})
        id: version,
};
