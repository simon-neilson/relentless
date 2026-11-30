import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'context_sections.dart';
import 'line_diff.dart';

/// A section's versions, newest first (FR-CTX-04). The screen has its own Try
/// again button, so Riverpod doesn't retry by itself.
final sectionVersionsProvider = FutureProvider.autoDispose
    .family<List<SectionVersion>, String>((ref, sectionId) async {
      final response = await ref
          .watch(apiProvider)
          .context
          .getContextSectionsByIdVersions(id: sectionId);
      return response.versions ?? const [];
    }, retry: (_, _) => null);

/// A section's history (FR-CTX-10: history and changes): every version as a
/// card, newest first, showing what changed from the one before, with a
/// one-tap restore. Restoring makes a new version, so nothing is ever lost.
///
/// The spec asks for a side-by-side comparison. On a phone that leaves each
/// side too narrow to read, so the changes are shown in one column instead:
/// removed lines marked −, added lines marked +.
class SectionHistoryScreen extends ConsumerWidget {
  const SectionHistoryScreen({super.key, required this.sectionId});

  final String sectionId;

  Future<void> _restore(
    BuildContext context,
    WidgetRef ref,
    SectionVersion version,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final restored = await ref
          .read(apiProvider)
          .context
          .postContextSectionsByIdVersionsByVersionRestore(
            id: sectionId,
            version: version.version ?? 0,
          );
      ref.invalidate(contextSectionsProvider);
      ref.invalidate(sectionVersionsProvider(sectionId));
      messenger.showSnackBar(
        SnackBar(
          content: Text(l10n.coachHistoryRestored(restored.version ?? 0)),
        ),
      );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final versions = ref.watch(sectionVersionsProvider(sectionId));

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.coachHistoryTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: switch (versions) {
            AsyncData(:final value) => [
              for (final (index, version) in value.indexed) ...[
                _VersionCard(
                  version: version,
                  // The list is newest first, so the one before comes after.
                  previous: index + 1 < value.length ? value[index + 1] : null,
                  current: index == 0,
                  onRestore: () => _restore(context, ref, version),
                ),
                const SizedBox(height: TokenLayout.cardGap),
              ],
            ],
            AsyncError(:final error) => [
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              TextButton(
                onPressed: () =>
                    ref.invalidate(sectionVersionsProvider(sectionId)),
                child: Text(l10n.tryAgain),
              ),
            ],
            _ => [const Center(child: CircularProgressIndicator())],
          },
        ),
      ),
    );
  }
}

/// One version: its number, when and by whom, and what it changed.
class _VersionCard extends StatelessWidget {
  const _VersionCard({
    required this.version,
    required this.previous,
    required this.current,
    required this.onRestore,
  });

  final SectionVersion version;

  /// The version before this one. Null for the first.
  final SectionVersion? previous;

  /// This is the section as it is now.
  final bool current;

  final VoidCallback onRestore;

  static final _shownTime = DateFormat('d MMM yyyy, HH:mm');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final changedAt = version.changedAt;
    final by = switch (version.changedBy) {
      SectionVersionChangedBy.coachApproved => l10n.coachHistoryByCoach,
      SectionVersionChangedBy.interview => l10n.coachHistoryByInterview,
      _ => l10n.coachHistoryByYou,
    };

    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    if (current) ...[
                      SectionLabel(
                        l10n.coachHistoryCurrent,
                        color: TokenColors.accentLight,
                      ),
                      const SizedBox(height: TokenSpace.s4),
                    ],
                    Text(
                      l10n.coachHistoryVersion(version.version ?? 0),
                      style: TokenText.title,
                    ),
                    const SizedBox(height: TokenSpace.s4),
                    Text(
                      changedAt == null
                          ? by
                          : '${_shownTime.format(changedAt.toLocal())} · $by',
                      style: muted,
                    ),
                  ],
                ),
              ),
              if (!current)
                TextButton(
                  onPressed: onRestore,
                  child: Text(l10n.coachHistoryRestore),
                ),
            ],
          ),
          const SizedBox(height: TokenSpace.s12),
          ..._changes(l10n),
        ],
      ),
    );
  }

  /// What this version changed from the one before: the title, then the text
  /// line by line.
  List<Widget> _changes(AppLocalizations l10n) {
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final before = previous;
    if (before == null) {
      return [Text(l10n.coachHistoryFirst, style: muted)];
    }
    final lines = diffLines(before.bodyMd ?? '', version.bodyMd ?? '');
    final textChanged = lines.any((line) => line.kind != DiffKind.same);
    final titleChanged = before.title != version.title;

    return [
      if (titleChanged)
        Text(
          l10n.coachHistoryTitleChange(before.title ?? '', version.title ?? ''),
          style: TokenText.bodyS,
        ),
      if (textChanged)
        ..._diff(l10n, lines)
      else if (!titleChanged)
        Text(l10n.coachHistoryNoTextChange, style: muted),
    ];
  }

  /// The changed lines, with each run of unchanged lines folded into a count.
  List<Widget> _diff(AppLocalizations l10n, List<DiffLine> lines) {
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final widgets = <Widget>[];
    var unchanged = 0;
    void endUnchanged() {
      if (unchanged == 0) return;
      widgets.add(Text(l10n.coachHistoryUnchanged(unchanged), style: muted));
      unchanged = 0;
    }

    for (final line in lines) {
      if (line.kind == DiffKind.same) {
        unchanged++;
        continue;
      }
      endUnchanged();
      final added = line.kind == DiffKind.added;
      widgets.add(
        Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // The sign, not just the colour, says which way the change went.
            SizedBox(
              width: TokenSpace.s20,
              child: Text(
                added ? '+' : '−',
                semanticsLabel: added
                    ? l10n.coachHistoryAdded
                    : l10n.coachHistoryRemoved,
                style: TokenText.bodyS.copyWith(
                  color: added
                      ? TokenColors.accentLight
                      : TokenColors.statusError,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
            Expanded(
              child: Text(
                line.text.isEmpty ? ' ' : line.text,
                style: TokenText.bodyS.copyWith(
                  color: added
                      ? TokenColors.textPrimary
                      : TokenColors.textMuted,
                  decoration: added ? null : TextDecoration.lineThrough,
                ),
              ),
            ),
          ],
        ),
      );
    }
    endUnchanged();
    return widgets;
  }
}
