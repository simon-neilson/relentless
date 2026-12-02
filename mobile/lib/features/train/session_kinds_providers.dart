import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// Your session categories with their types, archived ones too (FR-TRN-39).
/// Their names are your data, from the server, never from the app.
final sessionCategoriesProvider =
    FutureProvider.autoDispose<List<SessionCategoryView>>(
      (ref) async =>
          (await ref
                  .watch(apiProvider)
                  .sessionCategories
                  .getSessionCategories())
              .categories ??
          const [],
      retry: (_, _) => null,
    );

/// Categories and types the coach or Log proposed, waiting for your answer.
final sessionProposalsProvider =
    FutureProvider.autoDispose<List<SessionProposalView>>(
      (ref) async =>
          (await ref
                  .watch(apiProvider)
                  .sessionCategories
                  .getSessionCategoriesProposals())
              .proposals ??
          const [],
      retry: (_, _) => null,
    );

/// Live categories, in the server's order.
List<SessionCategoryView> liveCategories(List<SessionCategoryView> all) => [
  for (final category in all)
    if (category.archived != true) category,
];

/// A type with the category it sits in.
typedef SessionKind = ({SessionCategoryView category, SessionTypeView type});

/// The kind whose type has [typeId], archived or not, or null.
SessionKind? kindOf(List<SessionCategoryView> categories, String? typeId) {
  if (typeId == null) return null;
  for (final category in categories) {
    for (final type in category.types ?? const <SessionTypeView>[]) {
      if (type.id == typeId) return (category: category, type: type);
    }
  }
  return null;
}
