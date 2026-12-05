import 'local_workout.dart';

import 'dart:async';
import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// The next session in the active block (FR-TRN-07). Retries are the Train
/// screen's Try again button, not Riverpod's.
///
/// It's kept on the phone with a preview of the session, so the Train tab
/// opens on that copy at once and refreshes behind it (NFR-PERF-03), and with
/// no connection it still shows it and the session can still start
/// (FR-TRN-15). If the server can't be had, the phone's copy stays up; with
/// no copy, the error shows.
final nextSessionProvider = StreamProvider.autoDispose<NextSession>((
  ref,
) async* {
  final store = ref.watch(deviceStoreProvider);
  final training = ref.watch(apiProvider).training;
  final kept = _keptNext(store);
  if (kept != null) yield kept;
  final NextSession next;
  try {
    next = await training.getTrainingNext();
  } on Object {
    if (kept == null) rethrow;
    return;
  }
  await store.setString(DeviceKeys.trainingNext, jsonEncode(next.toJson()));
  if (next.sessionTemplateId case final templateId?
      when next.activeWorkoutId == null) {
    unawaited(
      TrainingCache.keepPreview(store, training, templateId, next.weekNo),
    );
  }
  yield next;
}, retry: (_, _) => null);

NextSession? _keptNext(SharedPreferencesWithCache store) {
  final raw = store.getString(DeviceKeys.trainingNext);
  if (raw == null) return null;
  try {
    return NextSession.fromJson((jsonDecode(raw) as Map).cast());
  } on Object {
    return null;
  }
}

/// What the phone keeps so a session can start offline (FR-TRN-15).
abstract final class TrainingCache {
  /// Saves the session as it would start now, with its suggested weights.
  static Future<void> keepPreview(
    SharedPreferencesWithCache store,
    TrainingClient training,
    String sessionTemplateId,
    int? weekNo,
  ) async {
    try {
      final view = await training.getTrainingPreview(
        sessionTemplateId: sessionTemplateId,
        weekNo: weekNo,
      );
      await store.setString(
        DeviceKeys.trainingPreview,
        jsonEncode({
          'sessionTemplateId': sessionTemplateId,
          'weekNo': weekNo,
          'view': view.toJson(),
        }),
      );
    } on Object {
      // A preview is a nicety: without one, starting needs a connection.
    }
  }

  /// The saved preview of this session, if there is one.
  static Map<String, Object?>? preview(
    SharedPreferencesWithCache store,
    String sessionTemplateId,
    int? weekNo,
  ) {
    final saved = store.getString(DeviceKeys.trainingPreview);
    if (saved == null) return null;
    final json = (jsonDecode(saved) as Map).cast<String, Object?>();
    if (json['sessionTemplateId'] != sessionTemplateId ||
        (weekNo != null && json['weekNo'] != weekNo)) {
      return null;
    }
    return (json['view']! as Map).cast<String, Object?>();
  }

  /// Keeps a session finished offline, as the phone worked it out.
  static Future<void> keepFinished(
    SharedPreferencesWithCache store,
    Map<String, Object?> view,
  ) async {
    final all = _finished(store)..[view['id']! as String] = view;
    await store.setString(DeviceKeys.trainingFinished, jsonEncode(all));
    // The next session is no longer under way.
    final saved = store.getString(DeviceKeys.trainingNext);
    if (saved != null) {
      final next = (jsonDecode(saved) as Map).cast<String, Object?>();
      if (next['activeWorkoutId'] == view['id']) {
        next.remove('activeWorkoutId');
        await store.setString(DeviceKeys.trainingNext, jsonEncode(next));
      }
    }
  }

  /// A session finished offline that the server doesn't have yet.
  static Map<String, Object?>? finished(
    SharedPreferencesWithCache store,
    String id,
  ) => (_finished(store)[id] as Map?)?.cast<String, Object?>();

  /// The server has these now.
  static Future<void> forgetFinished(
    SharedPreferencesWithCache store,
    List<String> ids,
  ) async {
    final all = _finished(store);
    if (!ids.any(all.containsKey)) return;
    ids.forEach(all.remove);
    all.isEmpty
        ? await store.remove(DeviceKeys.trainingFinished)
        : await store.setString(DeviceKeys.trainingFinished, jsonEncode(all));
  }

  static Map<String, Object?> _finished(SharedPreferencesWithCache store) {
    final raw = store.getString(DeviceKeys.trainingFinished);
    if (raw == null) return {};
    try {
      return (jsonDecode(raw) as Map).cast<String, Object?>();
    } on Object {
      return {};
    }
  }

  /// Session [workoutId] is no longer under way: finished, discarded, or
  /// not on the server at all. The saved next session stops offering to go
  /// back to it.
  static Future<void> ended(
    SharedPreferencesWithCache store,
    String workoutId,
  ) async {
    final saved = store.getString(DeviceKeys.trainingNext);
    if (saved == null) return;
    final json = (jsonDecode(saved) as Map).cast<String, Object?>();
    if (json['activeWorkoutId'] != workoutId) return;
    json.remove('activeWorkoutId');
    await store.setString(DeviceKeys.trainingNext, jsonEncode(json));
  }

  /// Marks the saved next session as under way, so the Train tab offers to
  /// go back to it rather than start it again.
  static Future<void> started(
    SharedPreferencesWithCache store,
    String workoutId,
  ) async {
    final saved = store.getString(DeviceKeys.trainingNext);
    if (saved == null) return;
    final json = (jsonDecode(saved) as Map).cast<String, Object?>()
      ..['activeWorkoutId'] = workoutId;
    await store.setString(DeviceKeys.trainingNext, jsonEncode(json));
    await store.remove(DeviceKeys.trainingPreview);
  }
}

/// One session, finished or not, with its summary once finished. One
/// finished with no connection comes from the phone until the server has it
/// (FR-TRN-15).
final workoutProvider = FutureProvider.autoDispose.family<WorkoutView, String>((
  ref,
  id,
) async {
  final store = ref.watch(deviceStoreProvider);
  final local = TrainingCache.finished(store, id);
  if (local != null) return workoutFromLocal(local);
  return ref.watch(apiProvider).training.getWorkoutsById(id: id);
}, retry: (_, _) => null);

/// Whether a finished session is still only on the phone, waiting to sync.
final finishedOnPhoneProvider = Provider.autoDispose.family<bool, String>(
  (ref, id) =>
      TrainingCache.finished(ref.watch(deviceStoreProvider), id) != null,
);

/// The user's training settings that change how the phone behaves:
/// `training.timerSound` and `training.keepScreenAwake`.
final trainingSettingsProvider =
    FutureProvider.autoDispose<({bool sound, bool awake})>((ref) async {
      final settings = await ref.watch(apiProvider).settings.getSettings();
      bool value(String key) =>
          settings.settings.where((s) => s.key == key).firstOrNull?.value !=
          false;
      return (
        sound: value('training.timerSound'),
        awake: value('training.keepScreenAwake'),
      );
    }, retry: (_, _) => null);
