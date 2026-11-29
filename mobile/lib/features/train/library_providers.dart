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
