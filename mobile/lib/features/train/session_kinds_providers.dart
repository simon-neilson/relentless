import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// Your session categories with their types, archived ones too, their
/// metrics, older names for them, and which one attendance shows
/// (FR-TRN-39). Names are your data, from the server, never from the app.
final sessionCatalogProvider =
    FutureProvider.autoDispose<SessionCategoriesResponse>(
      (ref) => ref.watch(apiProvider).sessionCategories.getSessionCategories(),
      retry: (_, _) => null,
    );

/// Your session categories with their types, archived ones too.
final sessionCategoriesProvider =
    FutureProvider.autoDispose<List<SessionCategoryView>>(
      (ref) async =>
          (await ref.watch(sessionCatalogProvider.future)).categories ??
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

/// A session metric with the category and type it counts; no type for a
/// whole category's.
typedef SessionMetricOf = ({
  SessionMetricView metric,
  SessionCategoryView category,
  SessionTypeView? type,
});

/// The metrics of every live category and type (FR-GOAL-11, FR-TRD-09), in
/// the server's order: a category's, then each of its types'.
List<SessionMetricOf> liveSessionMetrics(
  SessionCategoriesResponse? catalog,
) => [
  for (final category in catalog?.categories ?? const <SessionCategoryView>[])
    if (category.archived != true) ...[
      for (final m in category.metrics ?? const <SessionMetricView>[])
        (metric: m, category: category, type: null),
      for (final type in category.types ?? const <SessionTypeView>[])
        if (type.archived != true)
          for (final m in type.metrics ?? const <SessionMetricView>[])
            (metric: m, category: category, type: type),
    ],
];

/// What [metric] means: itself, or the figure an older name stands for.
String sessionMetricMeaning(SessionCategoriesResponse? catalog, String metric) {
  for (final alias in catalog?.olderMetrics ?? const <SessionMetricAlias>[]) {
    if (alias.metric == metric && alias.means != null) return alias.means!;
  }
  return metric;
}

/// The category and type [metric] counts, archived or not, following an
/// older name; null if it isn't one of yours.
SessionMetricOf? sessionMetricOf(
  SessionCategoriesResponse? catalog,
  String metric,
) {
  final meaning = sessionMetricMeaning(catalog, metric);
  for (final category in catalog?.categories ?? const <SessionCategoryView>[]) {
    for (final m in category.metrics ?? const <SessionMetricView>[]) {
      if (m.metric == meaning) {
        return (metric: m, category: category, type: null);
      }
    }
    for (final type in category.types ?? const <SessionTypeView>[]) {
      for (final m in type.metrics ?? const <SessionMetricView>[]) {
        if (m.metric == meaning) {
          return (metric: m, category: category, type: type);
        }
      }
    }
  }
  return null;
}

/// Whether [metric] is a session count or a count of days, which read as
/// "how often" (FR-TRD-02).
bool isSessionCount(SessionCategoriesResponse? catalog, String metric) {
  final meaning = sessionMetricMeaning(catalog, metric);
  return meaning.startsWith('sessions.') &&
      (meaning.endsWith('.count') || meaning.endsWith('.days'));
}
