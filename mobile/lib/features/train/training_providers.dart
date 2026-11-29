import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// The next session in the active block (FR-TRN-07). Retries are the Train
/// screen's Try again button, not Riverpod's.
final nextSessionProvider = FutureProvider.autoDispose<NextSession>(
  (ref) => ref.watch(apiProvider).training.getTrainingNext(),
  retry: (_, _) => null,
);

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
