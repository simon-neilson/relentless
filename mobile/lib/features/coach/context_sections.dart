import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';

/// The user's context sections in display order (FR-CTX-01, FR-CTX-02). The
/// server adds an empty draft of each default type on the first read.
///
/// Riverpod would retry a failure by itself for about 40 seconds, showing a
/// spinner all the while. The screens have a Try again button instead.
final contextSectionsProvider = FutureProvider.autoDispose<List<Section>>((
  ref,
) async {
  final response = await ref.watch(apiProvider).context.getContextSections();
  return response.sections ?? const [];
}, retry: (_, _) => null);

extension SectionCopy on Section {
  /// Nothing has been written in the section yet.
  bool get isEmpty => (bodyMd ?? '').trim().isEmpty;

  /// The status in words. A draft with nothing in it reads "Not started".
  String statusLabel(AppLocalizations l10n) => switch (status) {
    SectionStatus.active => l10n.coachSectionActive,
    SectionStatus.archived => l10n.coachSectionArchived,
    _ when isEmpty => l10n.coachSectionNotStarted,
    _ => l10n.coachSectionDraft,
  };
}

/// The AI tasks a section can feed (SPEC §6.2), in the order they're offered.
/// The same keys as `tasks` in the backend's `context/section-templates.yml`.
const coachTasks = [
  'assistant',
  'photo',
  'backfill',
  'import_map',
  'interview',
  'context_extract',
  'briefing',
  'session_review',
  'weekly_review',
  'ask',
  'working_suggest',
  'working_ask',
];

/// What the app calls an AI task of SPEC §6.2. A key this build doesn't know
/// is shown as it is.
String taskLabel(AppLocalizations l10n, String task) =>
    _taskLabels(l10n)[task] ?? task;

Map<String, String> _taskLabels(AppLocalizations l10n) => {
  'assistant': l10n.coachTaskAssistant,
  'photo': l10n.coachTaskPhoto,
  'nutritionist': l10n.coachTaskNutritionist,
  'backfill': l10n.coachTaskBackfill,
  'import_map': l10n.coachTaskImportMap,
  'interview': l10n.coachTaskInterview,
  'context_extract': l10n.coachTaskContextExtract,
  'briefing': l10n.coachTaskBriefing,
  'session_review': l10n.coachTaskSessionReview,
  'session_burn': l10n.coachTaskSessionBurn,
  'block_interview': l10n.coachTaskBlockInterview,
  'block_draft': l10n.coachTaskBlockDraft,
  'weekly_review': l10n.coachTaskWeeklyReview,
  'ask': l10n.coachTaskAsk,
  'working_suggest': l10n.coachTaskWorkingSuggest,
  'working_ask': l10n.coachTaskWorkingAsk,
};
