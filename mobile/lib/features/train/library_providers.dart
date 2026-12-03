import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// The exercise library (FR-TRN-01), archived exercises left out.
final exercisesProvider = FutureProvider.autoDispose<List<ExerciseItem>>(
  (ref) async =>
      (await ref.watch(apiProvider).training.getExercises()).exercises ??
      const [],
  retry: (_, _) => null,
);

/// Exercises in the library that look like the same one (FR-TRN-02), to
/// offer a merge. Watches the library so it refreshes after any change.
final exerciseDuplicatesProvider =
    FutureProvider.autoDispose<List<List<ExerciseItem>>>((ref) async {
      await ref.watch(exercisesProvider.future);
      final groups =
          (await ref.watch(apiProvider).training.getExercisesDuplicates())
              .groups ??
          const [];
      return [for (final g in groups) g.exercises ?? const []];
    }, retry: (_, _) => null);

/// The starter exercises you haven't added yet (FR-TRN-02). Without a
/// connection the picker just shows your own library.
final catalogProvider = FutureProvider.autoDispose<CatalogExercisesResponse>(
  (ref) => ref.watch(apiProvider).training.getExercisesCatalog(),
  retry: (_, _) => null,
);

/// The standard splits a new block can start from (FR-TRN-23).
final splitTemplatesProvider =
    FutureProvider.autoDispose<List<SplitTemplateItem>>(
      (ref) async =>
          (await ref.watch(apiProvider).training.getBlocksTemplates())
              .templates ??
          const [],
      retry: (_, _) => null,
    );

/// Muscle groups with their muscles (FR-TRN-03).
final musclesProvider = FutureProvider.autoDispose<List<MuscleGroupItem>>(
  (ref) async =>
      (await ref.watch(apiProvider).training.getMuscles()).groups ?? const [],
  retry: (_, _) => null,
);

/// The blocks, newest first (FR-TRN-04).
final blocksProvider = FutureProvider.autoDispose<List<BlockItem>>(
  (ref) async =>
      (await ref.watch(apiProvider).training.getBlocks()).blocks ?? const [],
  retry: (_, _) => null,
);

/// Equipment as the API names it, with a three-letter tile (canvas: MCH, SMT…).
const equipmentKinds = [
  ('MACHINE', 'MCH'),
  ('CABLE', 'CBL'),
  ('BARBELL', 'BAR'),
  ('DUMBBELL', 'DB'),
  ('SMITH', 'SMT'),
  ('BODYWEIGHT', 'BW'),
  ('OTHER', 'OTH'),
];

/// What each exercise's history comes to (FR-TRN-47), by exercise id: for
/// the exercises list and merging. Exercises never done aren't in it.
final exerciseSummariesProvider =
    FutureProvider.autoDispose<Map<String, ExerciseSummary>>((ref) async {
      final summaries =
          (await ref.watch(apiProvider).training.getTrainingReportsExercises())
              .exercises ??
          const [];
      return {
        for (final s in summaries)
          if (s.exerciseId != null) s.exerciseId!: s,
      };
    }, retry: (_, _) => null);
