import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// Interviews that are still open, to resume from Your coach and from each
/// section (FR-INT-04, Pause).
final openInterviewsProvider =
    FutureProvider.autoDispose<List<InterviewSummary>>((ref) async {
      final response = await ref
          .watch(apiProvider)
          .interview
          .getContextInterviews();
      return response.interviews ?? const [];
    }, retry: (_, _) => null);

/// Uploads still waiting for review (FR-INT-07).
final openUploadsProvider = FutureProvider.autoDispose<List<UploadView>>((
  ref,
) async {
  final response = await ref.watch(apiProvider).uploads.getContextUploads();
  return response.uploads ?? const [];
}, retry: (_, _) => null);

/// Parts of the context worth bringing up to date (FR-CTX-07).
final refreshSuggestionsProvider = FutureProvider.autoDispose<List<Suggestion>>(
  (ref) async {
    final response = await ref.watch(apiProvider).context.getContextRefresh();
    return response.suggestions ?? const [];
  },
  retry: (_, _) => null,
);
