import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/markdown_text.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'coach_features.dart';
import 'context_sections.dart';
import 'coverage.dart';
import 'coverage_checklist.dart';
import 'interview_card.dart';
import 'section_drafts.dart';
import 'section_settings.dart';
import 'section_status.dart';
import 'targets.dart';

/// One context section to read (FR-CTX-10, reading view): what it says, what
/// belongs in it, its coverage checklist (FR-INT-05), which coaching it feeds
/// (FR-CTX-05) and the dates it applies. A flag says when it's due for review
/// (FR-CTX-07).
///
/// The interview is the way in (FR-CTX-03), so its card comes first; writing
/// the section yourself is the quieter choice. From here the section can be
/// made active in one tap, made a draft again, archived, or cleared to build
/// again from scratch. Only active sections reach the coach.
class SectionScreen extends ConsumerWidget {
  const SectionScreen({super.key, required this.sectionId});

  final String sectionId;

  static final _shownDate = DateFormat('d MMM yyyy');
  static final _isoDate = DateFormat('yyyy-MM-dd');

  void _edit(BuildContext context) =>
      context.push(AppRoutes.coachSectionEdit(sectionId));

  /// Saves a change to the section, and says why in a snackbar if it fails.
  Future<void> _save(
    BuildContext context,
    WidgetRef ref,
    UpdateSectionRequest change,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await ref
          .read(apiProvider)
          .context
          .patchContextSectionsById(id: sectionId, body: change);
      ref.invalidate(contextSectionsProvider);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _changeTasks(
    BuildContext context,
    WidgetRef ref,
    Section section,
  ) async {
    final tasks = await showTaskScopeDialog(
      context,
      current: section.taskScope ?? const [],
    );
    if (tasks == null || !context.mounted) return;
    await _save(
      context,
      ref,
      UpdateSectionRequest(
        expectedVersion: section.version ?? 1,
        taskScope: tasks,
      ),
    );
  }

  Future<void> _changeDates(
    BuildContext context,
    WidgetRef ref,
    Section section,
  ) async {
    DateTime? parsed(String? isoDate) =>
        isoDate == null ? null : DateTime.parse(isoDate);
    String? sent(DateTime? date) => date == null ? null : _isoDate.format(date);

    final dates = await showActiveDatesDialog(
      context,
      current: (from: parsed(section.validFrom), to: parsed(section.validTo)),
      today: DateUtils.dateOnly(ref.read(clockProvider)()),
    );
    if (dates == null || !context.mounted) return;
    await _save(
      context,
      ref,
      UpdateSectionRequest(
        expectedVersion: section.version ?? 1,
        // Both dates are sent together; one left out is cleared.
        validity: Validity(from: sent(dates.from), to: sent(dates.to)),
      ),
    );
  }

  /// Deletes a section of the user's own, once they confirm.
  Future<void> _delete(
    BuildContext context,
    WidgetRef ref,
    Section section,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.coachSectionDelete),
        content: Text(l10n.coachSectionDeleteBody(section.title ?? '')),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(l10n.coachSectionDeleteConfirm),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    try {
      await ref
          .read(apiProvider)
          .context
          .deleteContextSectionsById(id: sectionId);
      await ref.read(sectionDraftStoreProvider).clear(sectionId);
      router.pop();
      ref.invalidate(contextSectionsProvider);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // The overview already loaded every section, so this reads the same list.
    final sections = ref.watch(contextSectionsProvider);
    final section = sections.value
        ?.where((section) => section.id == sectionId)
        .firstOrNull;
    final hasDraft = ref.watch(sectionDraftProvider(sectionId)).value != null;
    final coverage = coverageOf(ref.watch(contextCoverageProvider), sectionId);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(section?.title ?? ''),
          actions: [
            if (section != null) ...[
              // An empty section starts with the interview; writing it
              // yourself is the quieter link under the text.
              if (!section.isEmpty)
                IconButton(
                  icon: const Icon(LucideIcons.pencil),
                  tooltip: l10n.coachSectionEdit,
                  onPressed: () => _edit(context),
                ),
              IconButton(
                icon: const Icon(LucideIcons.history),
                tooltip: l10n.coachSectionHistory,
                onPressed: () =>
                    context.push(AppRoutes.coachSectionHistory(sectionId)),
              ),
              PopupMenuButton<VoidCallback>(
                icon: const Icon(LucideIcons.ellipsisVertical),
                tooltip: l10n.coachSectionMoreActions,
                onSelected: (action) => action(),
                itemBuilder: (_) {
                  void setStatus(UpdateSectionRequestStatus status) => _save(
                    context,
                    ref,
                    UpdateSectionRequest(
                      expectedVersion: section.version ?? 1,
                      status: status,
                    ),
                  );
                  return [
                    if (section.status != SectionStatus.active)
                      PopupMenuItem(
                        value: () =>
                            setStatus(UpdateSectionRequestStatus.active),
                        child: Text(l10n.coachSectionMakeActive),
                      ),
                    if (section.status != SectionStatus.draft)
                      PopupMenuItem(
                        value: () =>
                            setStatus(UpdateSectionRequestStatus.draft),
                        child: Text(l10n.coachSectionMakeDraft),
                      ),
                    if (section.status != SectionStatus.archived)
                      PopupMenuItem(
                        value: () =>
                            setStatus(UpdateSectionRequestStatus.archived),
                        child: Text(l10n.coachSectionArchive),
                      ),
                    if (!section.isEmpty)
                      PopupMenuItem(
                        value: () => clearSection(context, ref, section),
                        child: Text(l10n.coachSectionClear),
                      ),
                    // Default sections can be archived, not deleted.
                    if (section.custom ?? false)
                      PopupMenuItem(
                        value: () => _delete(context, ref, section),
                        child: Text(l10n.coachSectionDelete),
                      ),
                  ];
                },
              ),
            ],
          ],
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: switch (sections) {
            AsyncData() when section != null => _reading(
              l10n,
              section,
              onMakeActive: () => makeSectionActive(context, ref, section),
              hasDraft: hasDraft,
              coverage: coverage,
              onEdit: () => _edit(context),
              onChangeTasks: () => _changeTasks(context, ref, section),
              onChangeDates: () => _changeDates(context, ref, section),
            ),
            AsyncData() => [ErrorMessage(l10n.coachSectionMissing)],
            AsyncError(:final error) => [
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              TextButton(
                onPressed: () => ref.invalidate(contextSectionsProvider),
                child: Text(l10n.tryAgain),
              ),
            ],
            _ => [const Center(child: CircularProgressIndicator())],
          },
        ),
      ),
    );
  }

  List<Widget> _reading(
    AppLocalizations l10n,
    Section section, {
    required VoidCallback onMakeActive,
    required bool hasDraft,
    required SectionCoverage? coverage,
    required VoidCallback onEdit,
    required VoidCallback onChangeTasks,
    required VoidCallback onChangeDates,
  }) {
    const gap = SizedBox(height: TokenSpace.s10);
    const sectionGap = SizedBox(height: TokenSpace.s24);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final covers = section.covers;
    final tasks = section.taskScope ?? const [];

    return [
      Row(
        children: [
          SectionStatusPill(section),
          if (section.sensitive ?? false) ...[
            const SizedBox(width: TokenSpace.s12),
            const Icon(
              LucideIcons.lock,
              size: 14,
              color: TokenColors.textMuted,
            ),
            const SizedBox(width: TokenSpace.s4),
            Text(
              l10n.coachSectionEncrypted,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ],
      ),
      if (section.canMakeActive) ...[
        gap,
        GlassCard(
          padding: const EdgeInsets.fromLTRB(
            TokenSpace.s18,
            TokenSpace.s8,
            TokenSpace.s8,
            TokenSpace.s8,
          ),
          child: Row(
            children: [
              Expanded(child: Text(l10n.coachSectionActiveHint, style: muted)),
              TextButton.icon(
                icon: const Icon(LucideIcons.circleCheck),
                label: Text(l10n.coachSectionMakeActive),
                onPressed: onMakeActive,
              ),
            ],
          ),
        ),
      ],
      gap,
      if (coverage?.stale ?? false) ...[
        GlassCard(
          padding: const EdgeInsets.all(TokenSpace.s14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const StaleFlag(),
              const SizedBox(height: TokenSpace.s4),
              Text(
                l10n.coverageDueForReviewBody(
                  coverage!.reviewIntervalDays ?? 0,
                ),
                style: TokenText.bodyS,
              ),
            ],
          ),
        ),
        gap,
      ],
      if (hasDraft) ...[
        GlassCard(
          padding: const EdgeInsets.fromLTRB(
            TokenSpace.s18,
            TokenSpace.s12,
            TokenSpace.s8,
            TokenSpace.s12,
          ),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  l10n.coachSectionDraftNotice,
                  style: TokenText.bodyS,
                ),
              ),
              TextButton(
                onPressed: onEdit,
                child: Text(l10n.coachSectionContinueEditing),
              ),
            ],
          ),
        ),
        gap,
      ],
      // The interview is the default way in, so on an empty section it comes
      // first (FR-CTX-03).
      if (CoachFeatures.interview && section.isEmpty) ...[
        InterviewCard(sectionId: sectionId, empty: true),
        gap,
      ],
      GlassCard(
        child: section.isEmpty
            ? Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(l10n.coachSectionEmptyTitle, style: TokenText.title),
                  const SizedBox(height: TokenSpace.s4),
                  Text(l10n.coachSectionEmptyBody, style: muted),
                  Align(
                    alignment: Alignment.centerLeft,
                    child: TextButton(
                      onPressed: onEdit,
                      child: Text(l10n.coachSectionWriteYourself),
                    ),
                  ),
                ],
              )
            : SelectionArea(child: MarkdownText(section.bodyMd!.trim())),
      ),
      if (CoachFeatures.interview && !section.isEmpty) ...[
        gap,
        InterviewCard(sectionId: sectionId, empty: false),
      ],
      if (covers != null) ...[
        sectionGap,
        SectionLabel(l10n.coachSectionCoversHeading),
        gap,
        Text(covers, style: TokenText.bodyS),
      ],
      sectionGap,
      _Heading(
        l10n.coachSectionUsedForHeading,
        action: l10n.coachSectionChangeTasks,
        onAction: onChangeTasks,
      ),
      if (tasks.isEmpty)
        Text(l10n.coachSectionUsedForNone, style: muted)
      else
        Wrap(
          spacing: TokenSpace.s8,
          runSpacing: TokenSpace.s8,
          children: [for (final task in tasks) _Pill(taskLabel(l10n, task))],
        ),
      sectionGap,
      _Heading(
        l10n.coachSectionDatesHeading,
        action: l10n.coachSectionChangeDates,
        onAction: onChangeDates,
      ),
      Text(_activeDates(l10n, section), style: TokenText.bodyS),
      if (CoachFeatures.targets) ...[
        sectionGap,
        TargetsPanel(sectionId: sectionId, hasText: !section.isEmpty),
      ],
      sectionGap,
      CoverageChecklist(sectionId: sectionId),
    ];
  }

  /// The days the section applies, in words. Open-ended on either side.
  String _activeDates(AppLocalizations l10n, Section section) {
    String? shown(String? isoDate) =>
        isoDate == null ? null : _shownDate.format(DateTime.parse(isoDate));

    return switch ((shown(section.validFrom), shown(section.validTo))) {
      (final from?, final to?) => l10n.coachSectionDatesRange(from, to),
      (final from?, null) => l10n.coachSectionDatesFrom(from),
      (null, final to?) => l10n.coachSectionDatesUntil(to),
      (null, null) => l10n.coachSectionDatesAlways,
    };
  }
}

/// A section label with a button at the end of its line.
class _Heading extends StatelessWidget {
  const _Heading(this.label, {required this.action, required this.onAction});

  final String label;
  final String action;
  final VoidCallback onAction;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Expanded(child: SectionLabel(label)),
        TextButton(onPressed: onAction, child: Text(action)),
      ],
    );
  }
}

/// A small rounded label on `surface.pill`.
class _Pill extends StatelessWidget {
  const _Pill(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: const BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.all(Radius.circular(TokenRadius.pill)),
      ),
      child: Padding(
        padding: const EdgeInsets.symmetric(
          horizontal: TokenSpace.s12,
          vertical: TokenSpace.s4,
        ),
        child: Text(text, style: TokenText.bodyS),
      ),
    );
  }
}
