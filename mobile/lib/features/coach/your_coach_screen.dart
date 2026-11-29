import 'dart:async';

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
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'coach_features.dart';
import 'context_sections.dart';
import 'coverage.dart';
import 'in_progress.dart';
import 'section_settings.dart';

/// Your coach, from Profile (SPEC §7.4, FR-CTX-10): every context section as a
/// card with its coverage meter and, when it's due for review, a flag
/// (FR-INT-05, FR-CTX-07). Tapping one opens its reading view.
class YourCoachScreen extends ConsumerWidget {
  const YourCoachScreen({super.key});

  /// Asks for a title, adds the section (FR-CTX-02), and opens it.
  Future<void> _add(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    final title = await showNewSectionDialog(context);
    if (title == null) return;
    try {
      final created = await ref
          .read(apiProvider)
          .context
          .postContextSections(body: CreateSectionRequest(title: title));
      ref.invalidate(contextSectionsProvider);
      unawaited(router.push(AppRoutes.coachSection(created.id!)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sections = ref.watch(contextSectionsProvider);
    // The meters come a moment after the cards, and the cards show without
    // them if coverage can't be loaded: the reading view says so instead.
    final coverage = ref.watch(contextCoverageProvider);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.profileYourCoach),
          actions: [
            if (CoachFeatures.upload)
              IconButton(
                icon: const Icon(LucideIcons.clipboardPaste),
                tooltip: l10n.uploadAction,
                onPressed: () => context.push(AppRoutes.coachUploadNew),
              ),
          ],
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ),
          children: [
            Text(
              l10n.coachIntro,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s16),
            const InProgress(),
            ...switch (sections) {
              AsyncData(:final value) => [
                for (final section in value) ...[
                  _SectionCard(
                    section: section,
                    coverage: coverageOf(coverage, section.id!),
                  ),
                  const SizedBox(height: TokenLayout.cardGap),
                ],
                Align(
                  alignment: Alignment.centerLeft,
                  child: TextButton.icon(
                    icon: const Icon(LucideIcons.plus),
                    label: Text(l10n.coachAddSection),
                    onPressed: () => _add(context, ref),
                  ),
                ),
              ],
              AsyncError(:final error) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(contextSectionsProvider),
                  child: Text(l10n.tryAgain),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
            const SizedBox(height: TokenSpace.s16),
            // The rest of what the coach works from (§7.4 Your coach).
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  ListTile(
                    leading: const Icon(LucideIcons.ruler),
                    title: Text(l10n.coachMeasurementDefinitions),
                    subtitle: Text(l10n.coachMeasurementDefinitionsDetail),
                    trailing: const Icon(LucideIcons.chevronRight),
                    onTap: () => context.push(AppRoutes.logMeasurementTypes),
                  ),
                  ListTile(
                    leading: const Icon(LucideIcons.heartPulse),
                    title: Text(l10n.coachConnectedData),
                    subtitle: Text(l10n.coachConnectedDataDetail),
                    trailing: const Icon(LucideIcons.chevronRight),
                    onTap: () => context.push(AppRoutes.healthConnect),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// One section on the overview: its status, title, and either what it says or,
/// while it's empty, what belongs in it; its coverage, and whether it's due
/// for review.
class _SectionCard extends StatelessWidget {
  const _SectionCard({required this.section, required this.coverage});

  final Section section;
  final SectionCoverage? coverage;

  static final _shownDate = DateFormat('d MMM yyyy');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final updatedAt = section.updatedAt;

    return GlassCard(
      padding: EdgeInsets.zero,
      child: InkWell(
        onTap: () => context.push(AppRoutes.coachSection(section.id!)),
        child: Padding(
          padding: const EdgeInsets.all(TokenSpace.s18),
          child: Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SectionLabel(
                      section.statusLabel(l10n),
                      color: section.status == SectionStatus.active
                          ? TokenColors.accentLight
                          : TokenColors.textMuted,
                    ),
                    const SizedBox(height: TokenSpace.s4),
                    Text(section.title ?? '', style: TokenText.title),
                    const SizedBox(height: TokenSpace.s4),
                    Text(
                      section.isEmpty
                          ? section.covers ?? ''
                          : section.bodyMd!.trim(),
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: muted,
                    ),
                    if (coverage case final coverage?
                        when coverage.percent != null) ...[
                      const SizedBox(height: TokenSpace.s10),
                      CoverageMeter(coverage),
                    ],
                    if (coverage?.stale ?? false) ...[
                      const SizedBox(height: TokenSpace.s8),
                      const StaleFlag(),
                    ],
                    // A section nobody has written in was only "updated" when
                    // the server created it, which isn't worth showing.
                    if (!section.isEmpty && updatedAt != null) ...[
                      const SizedBox(height: TokenSpace.s8),
                      Text(
                        l10n.coachSectionUpdated(
                          _shownDate.format(updatedAt.toLocal()),
                        ),
                        style: TokenText.caption.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              const SizedBox(width: TokenSpace.s12),
              const Icon(LucideIcons.chevronRight),
            ],
          ),
        ),
      ),
    );
  }
}
