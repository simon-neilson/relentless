import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'coach_features.dart';
import 'interview_card.dart';
import 'interviews.dart';

/// At the top of Your coach: interviews to pick up again (FR-INT-04), uploads
/// waiting for review (FR-INT-07), and parts of the context worth bringing up
/// to date (FR-CTX-07). Nothing shows when there's nothing to do, or when it
/// can't be loaded: the sections below still work.
class InProgress extends ConsumerWidget {
  const InProgress({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final interviews = _interviews(ref);
    final uploads = _uploads(ref);
    final suggestions =
        ref.watch(refreshSuggestionsProvider).value ?? const <Suggestion>[];
    if (interviews.isEmpty && uploads.isEmpty && suggestions.isEmpty) {
      return const SizedBox.shrink();
    }

    Future<void> open(String route) async {
      await context.push(route);
      ref
        ..invalidate(openInterviewsProvider)
        ..invalidate(openUploadsProvider)
        ..invalidate(refreshSuggestionsProvider);
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (interviews.isNotEmpty || uploads.isNotEmpty) ...[
          SectionLabel(l10n.interviewOpenHeading),
          const SizedBox(height: TokenSpace.s8),
          ..._openRows(l10n, interviews, uploads, open),
          const SizedBox(height: TokenSpace.s8),
        ],
        if (suggestions.isNotEmpty) ...[
          SectionLabel(l10n.refreshHeading),
          const SizedBox(height: TokenSpace.s8),
          for (final suggestion in suggestions) ...[
            _Row(
              icon: LucideIcons.clockAlert,
              iconColor: TokenColors.statusWarning,
              title: suggestion.sectionTitle ?? '',
              detail: suggestion.message ?? '',
              onTap: () => open(AppRoutes.coachSection(suggestion.sectionId!)),
            ),
            const SizedBox(height: TokenSpace.s8),
          ],
          const SizedBox(height: TokenSpace.s8),
        ],
      ],
    );
  }

  static List<InterviewSummary> _interviews(WidgetRef ref) =>
      CoachFeatures.interview
      ? ref.watch(openInterviewsProvider).value ?? const <InterviewSummary>[]
      : const <InterviewSummary>[];

  static List<UploadView> _uploads(WidgetRef ref) => CoachFeatures.upload
      ? ref.watch(openUploadsProvider).value ?? const <UploadView>[]
      : const <UploadView>[];

  /// The interviews and uploads still open.
  List<Widget> _openRows(
    AppLocalizations l10n,
    List<InterviewSummary> interviews,
    List<UploadView> uploads,
    Future<void> Function(String route) open,
  ) => [
    for (final interview in interviews) ...[
      _Row(
        icon: LucideIcons.messagesSquare,
        title: interview.sectionTitle ?? '',
        detail: interviewStatusLabel(l10n, interview),
        onTap: () => open(
          AppRoutes.coachInterview(
            interview.sectionId!,
            itemKey: interview.focusItemKey,
          ),
        ),
      ),
      const SizedBox(height: TokenSpace.s8),
    ],
    for (final upload in uploads) ...[
      _Row(
        icon: LucideIcons.fileUp,
        title: (upload.fileName ?? '').isEmpty
            ? l10n.uploadPending
            : upload.fileName!,
        detail: l10n.uploadPending,
        onTap: () => open(AppRoutes.coachUpload(upload.id!)),
      ),
      const SizedBox(height: TokenSpace.s8),
    ],
  ];
}

class _Row extends StatelessWidget {
  const _Row({
    required this.icon,
    required this.title,
    required this.detail,
    required this.onTap,
    this.iconColor = TokenColors.accentLight,
  });

  final IconData icon;
  final Color iconColor;
  final String title;
  final String detail;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GlassCard(
      padding: EdgeInsets.zero,
      child: InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.all(TokenSpace.s14),
          child: Row(
            children: [
              Icon(icon, color: iconColor),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(title, style: TokenText.bodyS),
                    const SizedBox(height: TokenSpace.s4),
                    Text(
                      detail,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              const Icon(LucideIcons.chevronRight, size: 18),
            ],
          ),
        ),
      ),
    );
  }
}
