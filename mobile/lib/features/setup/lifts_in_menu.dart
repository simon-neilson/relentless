import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../shell/session_menu.dart';
import '../train/session_kinds_providers.dart';

/// Whether a category in the menu has a type whose sets record weight and
/// reps. Setup then offers the watch app, and Getting started offers to
/// bring in past workouts (FR-ACC-10, FR-ACC-11, D81). Read from the
/// person's own types, never a named one.
final liftsInMenuProvider = Provider.autoDispose<bool>((ref) {
  final inMenu = {
    for (final item in ref.watch(sessionMenuItemsProvider)) item.categoryId,
  };
  final categories = ref.watch(sessionCategoriesProvider).value ?? const [];
  return categories.any(
    (c) =>
        inMenu.contains(c.id) &&
        c.types.any(
          (t) => t.archived != true && recordsWeightAndReps(t.setRecords),
        ),
  );
});

/// Whether a type's sets record both weight and reps.
bool recordsWeightAndReps(List<String> setRecords) {
  final records = {for (final r in setRecords) r.toLowerCase()};
  return records.contains('weight') && records.contains('reps');
}
