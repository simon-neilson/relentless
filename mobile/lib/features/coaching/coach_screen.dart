import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../shell/tab_page.dart';
import '../recap/recap_today_card.dart';
import 'ask_or_log.dart';
import 'coach_data.dart';
import 'coach_output_view.dart';
import 'live_run.dart';
import 'proposals_screen.dart';

/// The Coach tab (SPEC §7.4): today's briefing, written on the first open of
/// the day (FR-COACH-01), then ask anything (FR-COACH-05), the weekly review
/// (FR-COACH-04) and recent questions.
class CoachScreen extends ConsumerWidget {
  const CoachScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final today = ref.watch(todayBriefingProvider);
    return TabPage(
      title: l10n.tabCoach,
      children: [
        if (today.value?.budget case final budget?)
          if (budget.state == BudgetStatusState.warning) _BudgetWarning(budget),
        const _SuggestedChanges(),
        const BriefingCard(),
        const _AskCard(),
        const _WeeklyCard(),
        const RecapCoachCard(),
        const _RecentQuestions(),
      ],
    );
  }
}

/// Today's briefing. If there's none yet, it's written now and streams in.
class BriefingCard extends ConsumerStatefulWidget {
  const BriefingCard({super.key});

  @override
  ConsumerState<BriefingCard> createState() => _BriefingCardState();
}

class _BriefingCardState extends ConsumerState<BriefingCard> {
  Stream<CoachRun>? _run;
  bool _started = false;

  /// Whether the run on screen writes a new briefing. Trying again keeps it,
  /// or a failed rewrite would bring back the old briefing as if it were new.
  bool _regenerate = false;

  void _write({bool regenerate = false}) {
    setState(() {
      _started = true;
      _regenerate = regenerate;
      _run = follow(
        ref.read(coachStreamsProvider).briefing(regenerate: regenerate),
      );
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final today = ref.watch(todayBriefingProvider);
    final run = _run;
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.coachBriefingTitle),
          const SizedBox(height: TokenSpace.s12),
          if (run != null)
            LiveRun(
              key: ObjectKey(run),
              run: run,
              onFinished: () => ref.invalidate(todayBriefingProvider),
              onRetry: () => _write(regenerate: _regenerate),
            )
          else
            switch (today) {
              AsyncData(:final value) => _today(value, l10n),
              AsyncError(:final error) => _Retry(
                message: ApiProblem.from(error).message(l10n),
                onRetry: () => ref.invalidate(todayBriefingProvider),
              ),
              _ => _Waiting(l10n.coachBriefingLoading),
            },
        ],
      ),
    );
  }

  Widget _today(TodayBriefing today, AppLocalizations l10n) {
    switch (today.availability) {
      case TodayBriefingAvailability.aiConsentNeeded:
        return _Unavailable(
          message: l10n.coachNeedsConsent,
          action: l10n.coachOpenPrivacy,
          onAction: () => context.push(AppRoutes.dataPrivacy),
        );
      case TodayBriefingAvailability.budgetPaused:
        return _Unavailable(
          message: l10n.coachBudgetPaused(today.budget?.resetsOn ?? ''),
        );
      default:
        break;
    }
    final briefing = briefingOf(today);
    if (briefing == null) {
      // The first open of the day: write it now.
      if (!_started) scheduleMicrotask(_write);
      return _Waiting(l10n.coachBriefingWriting);
    }
    return switch (briefing.status) {
      CoachOutputStatus.ready => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          CoachOutputView(
            output: briefing,
            onRefresh: () => _write(regenerate: true),
          ),
          Align(
            alignment: Alignment.centerRight,
            child: TextButton(
              onPressed: () => _write(regenerate: true),
              child: Text(l10n.coachWriteAgain),
            ),
          ),
        ],
      ),
      CoachOutputStatus.generating => _Retry(
        message: l10n.coachBriefingElsewhere,
        onRetry: () => ref.invalidate(todayBriefingProvider),
        action: l10n.coachRefresh,
      ),
      _ => _Retry(message: l10n.coachBriefingFailed, onRetry: _write),
    };
  }
}

/// Changes the coach has suggested to your context (FR-CTX-08), when there are any.
class _SuggestedChanges extends ConsumerWidget {
  const _SuggestedChanges();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final count = ref.watch(pendingEditsProvider).value?.length ?? 0;
    if (count == 0) return const SizedBox.shrink();
    return GlassCard(
      child: Row(
        children: [
          const Icon(LucideIcons.filePen, color: TokenColors.accentLight),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Text(l10n.proposalsWaiting(count), style: TokenText.body),
          ),
          TextButton(
            onPressed: () => context.push(AppRoutes.coachProposals),
            child: Text(l10n.proposalsReview),
          ),
        ],
      ),
    );
  }
}

class _AskCard extends ConsumerStatefulWidget {
  const _AskCard();

  @override
  ConsumerState<_AskCard> createState() => _AskCardState();
}

class _AskCardState extends ConsumerState<_AskCard> {
  final _question = TextEditingController();

  /// A send is on its way, so a second tap or Enter doesn't ask twice.
  bool _sending = false;

  @override
  void dispose() {
    _question.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    final question = _question.text.trim();
    if (question.isEmpty || _sending) return;
    _sending = true;
    try {
      // Coach answers; something to record goes to Log (FR-NLI-10).
      final ask = await askOrLog(context, ref, question);
      if (!mounted) return;
      _question.clear();
      if (ask) unawaited(context.push(AppRoutes.coachAsk(question)));
    } finally {
      _sending = false;
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.coachAskTitle),
          const SizedBox(height: TokenSpace.s8),
          TextField(
            controller: _question,
            minLines: 1,
            maxLines: 4,
            maxLength: 2000,
            textInputAction: TextInputAction.send,
            onSubmitted: (_) => _send(),
            decoration: InputDecoration(
              hintText: l10n.coachAskHint,
              counterText: '',
              suffixIcon: IconButton(
                tooltip: l10n.coachAskSend,
                icon: const Icon(LucideIcons.send),
                onPressed: _send,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _WeeklyCard extends ConsumerWidget {
  const _WeeklyCard();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final reviews = ref.watch(weeklyReviewsProvider);
    final latest = reviews.value?.firstOrNull;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.coachWeeklyTitle),
          const SizedBox(height: TokenSpace.s8),
          if (latest != null)
            _OutputTile(
              summary: latest,
              subtitle: l10n.coachWeekOf(latest.periodStart ?? ''),
              onTap: () => context.push(AppRoutes.coachReview(latest.id!)),
            )
          else if (reviews.hasValue)
            Text(
              l10n.coachWeeklyNone,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton(
              onPressed: () => context.push(AppRoutes.coachWeekly),
              child: Text(l10n.coachWeeklyWrite),
            ),
          ),
        ],
      ),
    );
  }
}

class _RecentQuestions extends ConsumerWidget {
  const _RecentQuestions();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final questions = ref.watch(recentQuestionsProvider).value ?? const [];
    if (questions.isEmpty) return const SizedBox.shrink();
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.coachRecentQuestions),
          for (final question in questions)
            _OutputTile(
              summary: question,
              onTap: () => context.push(AppRoutes.coachAnswer(question.id!)),
            ),
        ],
      ),
    );
  }
}

class _OutputTile extends StatelessWidget {
  const _OutputTile({
    required this.summary,
    required this.onTap,
    this.subtitle,
  });

  final CoachOutputSummary summary;
  final VoidCallback onTap;
  final String? subtitle;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      contentPadding: EdgeInsets.zero,
      minTileHeight: TokenLayout.minTouchTarget,
      leading: summary.hasAlert == true
          ? const Icon(
              LucideIcons.triangleAlert,
              color: TokenColors.statusError,
            )
          : null,
      title: Text(summary.title ?? '', style: TokenText.body),
      subtitle: subtitle == null
          ? null
          : Text(
              subtitle!,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
      trailing: const Icon(
        LucideIcons.chevronRight,
        color: TokenColors.textMuted,
      ),
      onTap: onTap,
    );
  }
}

class _BudgetWarning extends StatelessWidget {
  const _BudgetWarning(this.budget);

  final BudgetStatus budget;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Row(
        children: [
          const Icon(LucideIcons.gauge, color: TokenColors.statusWarning),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Text(
              l10n.coachBudgetWarning(budget.percentUsed),
              style: TokenText.bodyS,
            ),
          ),
        ],
      ),
    );
  }
}

class _Waiting extends StatelessWidget {
  const _Waiting(this.message);

  final String message;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      liveRegion: true,
      child: Row(
        children: [
          const SizedBox.square(
            dimension: 18,
            child: CircularProgressIndicator(strokeWidth: 2),
          ),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Text(
              message,
              style: TokenText.body.copyWith(color: TokenColors.textMuted),
            ),
          ),
        ],
      ),
    );
  }
}

class _Unavailable extends StatelessWidget {
  const _Unavailable({required this.message, this.action, this.onAction});

  final String message;
  final String? action;
  final VoidCallback? onAction;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(message, style: TokenText.body),
        if (action != null)
          TextButton(onPressed: onAction, child: Text(action!)),
      ],
    );
  }
}

class _Retry extends StatelessWidget {
  const _Retry({required this.message, required this.onRetry, this.action});

  final String message;
  final VoidCallback onRetry;
  final String? action;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        ErrorMessage(message),
        TextButton(
          onPressed: onRetry,
          child: Text(action ?? AppLocalizations.of(context).tryAgain),
        ),
      ],
    );
  }
}
