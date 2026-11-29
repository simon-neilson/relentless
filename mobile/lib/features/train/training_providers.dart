import 'dart:async';
import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// The next session in the active block (FR-TRN-07). Retries are the Train
/// screen's Try again button, not Riverpod's.
///
/// It's kept on the phone with a preview of the session, so with no
/// connection the Train tab still shows it and it can still start
/// (FR-TRN-15).
final nextSessionProvider = FutureProvider.autoDispose<NextSession>((
  ref,
) async {
  final store = ref.watch(deviceStoreProvider);
  final training = ref.watch(apiProvider).training;
  try {
    final next = await training.getTrainingNext();
    await store.setString(DeviceKeys.trainingNext, jsonEncode(next.toJson()));
    if (next.sessionTemplateId case final templateId?
        when next.activeWorkoutId == null) {
      unawaited(
        TrainingCache.keepPreview(store, training, templateId, next.weekNo),
      );
    }
    return next;
  } on Object catch (error) {
    final cached = store.getString(DeviceKeys.trainingNext);
    if (cached == null ||
        ApiProblem.from(error).kind != ApiProblemKind.offline) {
      rethrow;
    }
    return NextSession.fromJson((jsonDecode(cached) as Map).cast());
  }
}, retry: (_, _) => null);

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

/// One session, finished or not, with its summary once finished.
final workoutProvider = FutureProvider.autoDispose.family<WorkoutView, String>(
  (ref, id) => ref.watch(apiProvider).training.getWorkoutsById(id: id),
  retry: (_, _) => null,
);

/// The user's training settings that change how the phone behaves:
/// `training.timerSound` and `training.keepScreenAwake`.
final trainingSettingsProvider =
    FutureProvider.autoDispose<({bool sound, bool awake})>((ref) async {
      final settings = await ref.watch(apiProvider).settings.getSettings();
      bool value(String key) =>
          settings.settings?.where((s) => s.key == key).firstOrNull?.value !=
          false;
      return (
        sound: value('training.timerSound'),
        awake: value('training.keepScreenAwake'),
      );
    }, retry: (_, _) => null);
