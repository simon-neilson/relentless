import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'context_sections.dart';
import 'coverage.dart';
import 'interviews.dart';
import 'section_drafts.dart';
import 'targets.dart';

/// Where a section stands, as the app shows it (FR-CTX-01, FR-CTX-10).
enum SectionState { notStarted, draft, active, archived }

extension SectionStateOf on Section {
  SectionState get state => switch (status) {
    SectionStatus.active => SectionState.active,
    SectionStatus.archived => SectionState.archived,
    _ when isEmpty => SectionState.notStarted,
    _ => SectionState.draft,
  };

  /// A draft that says something, so one tap makes it active.
  bool get canMakeActive => state == SectionState.draft;
}

/// A section's status as a colour-coded pill with an icon of its own, so it's
/// never told by colour alone (DESIGN.md §1): active in the accent, a draft
/// in amber, not started and archived muted.
class SectionStatusPill extends StatelessWidget {
  const SectionStatusPill(this.section, {super.key});

  final Section section;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final (icon, color) = switch (section.state) {
      SectionState.active => (LucideIcons.circleCheck, TokenColors.accentLight),
      SectionState.draft => (
        LucideIcons.circleDashed,
        TokenColors.statusWarning,
      ),
      SectionState.notStarted => (LucideIcons.circle, TokenColors.textMuted),
      SectionState.archived => (LucideIcons.archive, TokenColors.textMuted),
    };
    return DecoratedBox(
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.14),
        borderRadius: const BorderRadius.all(Radius.circular(TokenRadius.pill)),
      ),
      child: Padding(
        padding: const EdgeInsets.symmetric(
          horizontal: TokenSpace.s10,
          vertical: TokenSpace.s4,
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 14, color: color),
            const SizedBox(width: TokenSpace.s4),
            Text(
              // In capitals, like a section label (DESIGN.md §6).
              TokenText.labelUppercase
                  ? section.statusLabel(l10n).toUpperCase()
                  : section.statusLabel(l10n),
              style: TokenText.caption.copyWith(
                color: color,
                fontWeight: FontWeight.w600,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Makes a draft section active in one tap, and says so (FR-CTX-01).
Future<void> makeSectionActive(
  BuildContext context,
  WidgetRef ref,
  Section section,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  try {
    await ref
        .read(apiProvider)
        .context
        .patchContextSectionsById(
          id: section.id!,
          body: UpdateSectionRequest(
            expectedVersion: section.version ?? 1,
            status: UpdateSectionRequestStatus.active,
          ),
        );
    ref.invalidate(contextSectionsProvider);
    messenger.showSnackBar(
      SnackBar(content: Text(l10n.coachSectionMadeActive(section.title ?? ''))),
    );
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

/// Clears a section so it can be built again from scratch, once the person
/// confirms. The old text stays in its history (FR-CTX-04, FR-INT-09).
Future<void> clearSection(
  BuildContext context,
  WidgetRef ref,
  Section section,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final confirmed = await showDialog<bool>(
    context: context,
    builder: (context) => AlertDialog(
      title: Text(l10n.coachSectionClear),
      content: Text(l10n.coachSectionClearBody(section.title ?? '')),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context, false),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: () => Navigator.pop(context, true),
          child: Text(l10n.coachSectionClearConfirm),
        ),
      ],
    ),
  );
  if (confirmed != true) return;
  try {
    await ref
        .read(apiProvider)
        .interview
        .postContextSectionsBySectionIdClear(sectionId: section.id!);
    await ref.read(sectionDraftStoreProvider).clear(section.id!);
    ref
      ..invalidate(contextSectionsProvider)
      ..invalidate(contextCoverageProvider)
      ..invalidate(openInterviewsProvider)
      ..invalidate(sectionTargetsProvider(section.id!));
    messenger.showSnackBar(SnackBar(content: Text(l10n.coachSectionCleared)));
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}
