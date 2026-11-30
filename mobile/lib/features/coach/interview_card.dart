import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import 'interviews.dart';

/// On a section's reading view: start the guided interview, or carry on with
/// the one that's open (FR-INT-02, FR-INT-04). It's the default way in
/// (FR-CTX-03), so on an empty section, or with an interview open, it's the
/// hero card with the screen's main button.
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
    final lead = empty || open != null;

    Future<void> go() async {
      await context.push(AppRoutes.coachInterview(sectionId));
      ref.invalidate(openInterviewsProvider);
    }

    final label = open == null ? l10n.interviewStart : l10n.interviewResume;
    return GlassCard(
      hero: lead,
      padding: const EdgeInsets.all(TokenSpace.s18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              const Icon(
                LucideIcons.messagesSquare,
                color: TokenColors.accentLight,
              ),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Text(l10n.interviewCardTitle, style: TokenText.title),
              ),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            open != null
                ? l10n.interviewAnswered(open.answered ?? 0)
                : empty
                ? l10n.interviewCardBody
                : l10n.interviewCardBodyMore,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s14),
          if (lead)
            GradientButton(label: label, onPressed: go)
          else
            OutlinedButton.icon(
              icon: const Icon(LucideIcons.messagesSquare),
              label: Text(label),
              onPressed: go,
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
