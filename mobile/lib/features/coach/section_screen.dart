import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/markdown_text.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'context_sections.dart';
import 'section_drafts.dart';

/// One context section to read (FR-CTX-10, reading view): what it says, what
/// belongs in it, which coaching it feeds (FR-CTX-05) and the dates it applies.
///
/// From here the section can be edited, and made active, a draft again, or
/// archived. Only active sections reach the coach.
class SectionScreen extends ConsumerWidget {
  const SectionScreen({super.key, required this.sectionId});

  final String sectionId;

  static final _shownDate = DateFormat('d MMM yyyy');

  void _edit(BuildContext context) =>
      context.push(AppRoutes.coachSectionEdit(sectionId));

  Future<void> _setStatus(
    BuildContext context,
    WidgetRef ref,
    Section section,
    UpdateSectionRequestStatus status,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await ref
          .read(apiProvider)
          .context
          .patchContextSectionsById(
            id: sectionId,
            body: UpdateSectionRequest(
              expectedVersion: section.version ?? 1,
              status: status,
            ),
          );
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
              PopupMenuButton<UpdateSectionRequestStatus>(
                icon: const Icon(LucideIcons.ellipsisVertical),
                tooltip: l10n.coachSectionMoreActions,
                onSelected: (status) =>
                    _setStatus(context, ref, section, status),
                itemBuilder: (_) => [
                  if (section.status != SectionStatus.active)
                    PopupMenuItem(
                      value: UpdateSectionRequestStatus.active,
                      child: Text(l10n.coachSectionMakeActive),
                    ),
                  if (section.status != SectionStatus.draft)
                    PopupMenuItem(
                      value: UpdateSectionRequestStatus.draft,
                      child: Text(l10n.coachSectionMakeDraft),
                    ),
                  if (section.status != SectionStatus.archived)
                    PopupMenuItem(
                      value: UpdateSectionRequestStatus.archived,
                      child: Text(l10n.coachSectionArchive),
                    ),
                ],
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
          ),
          children: switch (sections) {
            AsyncData() when section != null => _reading(
              l10n,
              section,
              hasDraft: hasDraft,
              onEdit: () => _edit(context),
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
    required bool hasDraft,
    required VoidCallback onEdit,
  }) {
    const gap = SizedBox(height: TokenSpace.s10);
    const sectionGap = SizedBox(height: TokenSpace.s24);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final covers = section.covers;
    final tasks = section.taskScope ?? const [];
    final active = section.status == SectionStatus.active;

    return [
      Row(
        children: [
          SectionLabel(
            section.statusLabel(l10n),
            color: active ? TokenColors.accentLight : TokenColors.textMuted,
          ),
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
      gap,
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
      GlassCard(
        child: section.isEmpty
            ? Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(l10n.coachSectionEmptyTitle, style: TokenText.title),
                  const SizedBox(height: TokenSpace.s4),
                  Text(l10n.coachSectionEmptyBody, style: muted),
                ],
              )
            : SelectionArea(child: MarkdownText(section.bodyMd!.trim())),
      ),
      if (!section.isEmpty && !active) ...[
        gap,
        Text(l10n.coachSectionActiveHint, style: muted),
      ],
      if (covers != null) ...[
        sectionGap,
        SectionLabel(l10n.coachSectionCoversHeading),
        gap,
        Text(covers, style: TokenText.bodyS),
      ],
      sectionGap,
      SectionLabel(l10n.coachSectionUsedForHeading),
      gap,
      if (tasks.isEmpty)
        Text(l10n.coachSectionUsedForNone, style: muted)
      else
        Wrap(
          spacing: TokenSpace.s8,
          runSpacing: TokenSpace.s8,
          children: [for (final task in tasks) _Pill(taskLabel(l10n, task))],
        ),
      sectionGap,
      SectionLabel(l10n.coachSectionDatesHeading),
      gap,
      Text(_activeDates(l10n, section), style: TokenText.bodyS),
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
