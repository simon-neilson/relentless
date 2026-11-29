import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import 'interviews.dart';

/// On a section's reading view: start the guided interview, or carry on with
/// the one that's open (FR-INT-02, FR-INT-04).
class InterviewCard extends ConsumerWidget {
  const InterviewCard({
    super.key,
    required this.sectionId,
    required this.empty,
  });

  final String sectionId;

  /// The section says nothing yet, so the interview is the way in.
  final bool empty;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final open = ref
        .watch(openInterviewsProvider)
        .value
        ?.where((i) => i.sectionId == sectionId && i.focusItemKey == null)
        .firstOrNull;

    return GlassCard(
      padding: const EdgeInsets.all(TokenSpace.s14),
      child: Row(
        children: [
          const Icon(
            LucideIcons.messagesSquare,
            color: TokenColors.accentLight,
          ),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l10n.interviewCardTitle, style: TokenText.bodyS),
                if (empty || open != null) ...[
                  const SizedBox(height: TokenSpace.s4),
                  Text(
                    open == null
                        ? l10n.interviewCardBody
                        : l10n.interviewAnswered(open.answered ?? 0),
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ],
            ),
          ),
          TextButton(
            onPressed: () async {
              await context.push(AppRoutes.coachInterview(sectionId));
              ref.invalidate(openInterviewsProvider);
            },
            child: Text(
              open == null ? l10n.interviewStart : l10n.interviewResume,
            ),
          ),
        ],
      ),
    );
  }
}

/// What an open interview is waiting on, in words.
String interviewStatusLabel(AppLocalizations l10n, InterviewSummary i) =>
    switch (i.status) {
      InterviewSummaryStatus.paused => l10n.interviewPausedLabel,
      InterviewSummaryStatus.review => l10n.interviewReviewLabel,
      _ => l10n.interviewActiveLabel,
    };
