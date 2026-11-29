import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'context_sections.dart';

/// Every section's coverage checklist, how much of each is covered, and
/// whether a section is due for review (FR-INT-05, FR-CTX-07).
///
/// It loads again whenever the sections do, since changing a section can make
/// it due for review or not. Like the sections, it has a Try again button
/// rather than Riverpod's own retries.
final contextCoverageProvider = FutureProvider.autoDispose<CoverageResponse>((
  ref,
) async {
  await ref.watch(contextSectionsProvider.future);
  return ref.watch(apiProvider).context.getContextCoverage();
}, retry: (_, _) => null);

/// Only the overall figure, for Profile. It doesn't hold on to the sections,
/// so the overview still loads them fresh each time it opens. Profile reads
/// it again when you come back from Your coach.
final overallCoverageProvider = FutureProvider.autoDispose<int?>((ref) async {
  final response = await ref.watch(apiProvider).context.getContextCoverage();
  return response.overallPercent;
}, retry: (_, _) => null);

/// The coverage of one section, or null while it loads or if it failed.
SectionCoverage? coverageOf(AsyncValue<CoverageResponse> coverage, String id) =>
    coverage.value?.sections
        ?.where((section) => section.sectionId == id)
        .firstOrNull;

/// What the app calls each status, with an icon of its own, so the status is
/// never told by colour alone (DESIGN.md §1).
extension CoverageStatusCopy on CoverageItemStatus {
  String label(AppLocalizations l10n) => switch (this) {
    CoverageItemStatus.covered => l10n.coverageCovered,
    CoverageItemStatus.partial => l10n.coveragePartial,
    CoverageItemStatus.skipped => l10n.coverageSkipped,
    CoverageItemStatus.notRelevant => l10n.coverageNotRelevant,
    CoverageItemStatus.notCovered => l10n.coverageNotCovered,
  };

  IconData get icon => switch (this) {
    CoverageItemStatus.covered => LucideIcons.circleCheck,
    CoverageItemStatus.partial => LucideIcons.circleDot,
    CoverageItemStatus.skipped => LucideIcons.skipForward,
    CoverageItemStatus.notRelevant => LucideIcons.circleSlash,
    CoverageItemStatus.notCovered => LucideIcons.circle,
  };

  Color get color => switch (this) {
    CoverageItemStatus.covered => TokenColors.accentLight,
    CoverageItemStatus.partial => TokenColors.accentLight,
    _ => TokenColors.textMuted,
  };
}

/// A section's coverage as a thin gradient bar with the figure in words
/// beside it: "45% covered · 1 of 3 core". Nothing when there's no figure,
/// as for a section of your own with no checklist items.
class CoverageMeter extends StatelessWidget {
  const CoverageMeter(this.coverage, {super.key});

  final SectionCoverage coverage;

  @override
  Widget build(BuildContext context) {
    final percent = coverage.percent;
    if (percent == null) return const SizedBox.shrink();
    final l10n = AppLocalizations.of(context);
    final words = [
      l10n.coveragePercent(percent),
      if ((coverage.coreTotal ?? 0) > 0)
        l10n.coverageCore(coverage.coreCovered ?? 0, coverage.coreTotal!),
    ].join(' · ');

    return Semantics(
      label: words,
      excludeSemantics: true,
      child: Row(
        children: [
          SizedBox(width: 72, child: CoverageBar(percent)),
          const SizedBox(width: TokenSpace.s10),
          Flexible(
            child: Text(
              words,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
        ],
      ),
    );
  }
}

/// A 6 px bar on `surface.track`, filled with the brand gradient to
/// [percent].
class CoverageBar extends StatelessWidget {
  const CoverageBar(this.percent, {super.key});

  final int percent;

  @override
  Widget build(BuildContext context) {
    return ClipRRect(
      borderRadius: const BorderRadius.all(Radius.circular(TokenRadius.pill)),
      child: SizedBox(
        height: 6,
        child: DecoratedBox(
          decoration: const BoxDecoration(color: TokenColors.surfaceTrack),
          child: Align(
            alignment: Alignment.centerLeft,
            child: FractionallySizedBox(
              widthFactor: percent.clamp(0, 100) / 100,
              heightFactor: 1,
              child: const DecoratedBox(
                decoration: BoxDecoration(gradient: TokenGradients.brand),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// "Due for review", with a clock icon: the section is active and hasn't
/// changed for longer than its review interval (FR-CTX-07).
class StaleFlag extends StatelessWidget {
  const StaleFlag({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final style = TokenText.caption.copyWith(
      color: TokenColors.statusWarning,
      fontWeight: FontWeight.w600,
    );
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        const Icon(
          LucideIcons.clockAlert,
          size: 14,
          color: TokenColors.statusWarning,
        ),
        const SizedBox(width: TokenSpace.s4),
        Text(l10n.coverageDueForReview, style: style),
      ],
    );
  }
}
