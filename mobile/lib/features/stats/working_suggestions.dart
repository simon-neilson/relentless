import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';
import 'bmr_working.dart' show workingProse;
import 'stats_format.dart';
import 'working_preview.dart';

typedef SuggestionsQuery = ({String figure, String? date});

final workingSuggestionsProvider = FutureProvider.autoDispose
    .family<WorkingSuggestions, SuggestionsQuery>(
      (ref, q) => ref
          .watch(apiProvider)
          .stats
          .getStatsWorkingSuggestions(figure: q.figure, date: q.date),
      retry: (_, _) => null,
    );

/// The Coach suggests card on a Show the working sheet (FR-TRD-10). The
/// suggestions are written when the card is opened, not every time the sheet
/// is, and kept until the figure's data or settings change. Nothing changes
/// until a suggestion is previewed and applied.
class CoachSuggestionsCard extends ConsumerStatefulWidget {
  const CoachSuggestionsCard({super.key, required this.figure, this.date});

  final String figure;
  final String? date;

  @override
  ConsumerState<CoachSuggestionsCard> createState() =>
      _CoachSuggestionsCardState();
}

class _CoachSuggestionsCardState extends ConsumerState<CoachSuggestionsCard> {
  bool _opened = false;

  SuggestionsQuery get _query => (figure: widget.figure, date: widget.date);

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 22,
                height: 22,
                decoration: const BoxDecoration(
                  gradient: TokenGradients.brand,
                  shape: BoxShape.circle,
                ),
                child: const Icon(
                  LucideIcons.sparkles,
                  size: 13,
                  color: TokenColors.textOnGradient,
                ),
              ),
              const SizedBox(width: TokenSpace.s8),
              SectionLabel(l10n.workingSuggestTitle),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.workingSuggestLead,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s12),
          if (!_opened)
            OutlinedButton.icon(
              key: const ValueKey('workingSuggestOpen'),
              onPressed: () => setState(() => _opened = true),
              icon: const Icon(LucideIcons.sparkles, size: 16),
              label: Text(l10n.workingSuggestOpen),
            )
          else
            ..._body(l10n, ref.watch(workingSuggestionsProvider(_query))),
        ],
      ),
    );
  }

  List<Widget> _body(
    AppLocalizations l10n,
    AsyncValue<WorkingSuggestions> value,
  ) {
    return switch (value) {
      AsyncData(:final value) => _ready(l10n, value),
      AsyncError(:final error) => [
        ErrorMessage(ApiProblem.from(error).message(l10n)),
        TextButton(
          onPressed: () => ref.invalidate(workingSuggestionsProvider(_query)),
          child: Text(l10n.tryAgain),
        ),
      ],
      _ => [
        Row(
          children: [
            const SizedBox(
              width: 18,
              height: 18,
              child: CircularProgressIndicator(strokeWidth: 2),
            ),
            const SizedBox(width: TokenSpace.s10),
            Text(
              l10n.workingSuggestLooking,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
      ],
    };
  }

  List<Widget> _ready(AppLocalizations l10n, WorkingSuggestions s) {
    final status = s.status ?? WorkingSuggestionsStatus.failed;
    if (status != WorkingSuggestionsStatus.ready) {
      return [
        _NoteTile(
          text: switch (status) {
            WorkingSuggestionsStatus.off => l10n.workingSuggestOff,
            WorkingSuggestionsStatus.paused => l10n.workingSuggestPaused,
            _ => l10n.workingSuggestFailed,
          },
        ),
        if (status == WorkingSuggestionsStatus.failed)
          TextButton(
            onPressed: () => ref.invalidate(workingSuggestionsProvider(_query)),
            child: Text(l10n.tryAgain),
          ),
      ];
    }
    final suggestions = s.suggestions ?? const <WorkingSuggestion>[];
    final notes = s.notes ?? const <String>[];
    return [
      for (final suggestion in suggestions) ...[
        _SuggestionTile(
          suggestion: suggestion,
          onPreview: () => _preview(suggestion),
          onNotNow: () => _notNow(suggestion),
        ),
        const SizedBox(height: TokenSpace.s10),
      ],
      for (final note in notes) ...[
        _NoteTile(text: note),
        const SizedBox(height: TokenSpace.s10),
      ],
      if (suggestions.isEmpty && notes.isEmpty)
        _NoteTile(text: s.settingsLookRight ?? l10n.workingSuggestNone)
      else if (suggestions.isEmpty && s.settingsLookRight != null)
        _NoteTile(text: s.settingsLookRight!),
    ];
  }

  Future<void> _preview(WorkingSuggestion s) async {
    await openWorkingPreview(
      context,
      figure: widget.figure,
      date: widget.date,
      change: (
        key: s.key ?? '',
        name: s.name ?? s.key ?? '',
        value: s.value,
        current: s.current,
        fromCoach: true,
      ),
    );
    if (mounted) ref.invalidate(workingSuggestionsProvider(_query));
  }

  Future<void> _notNow(WorkingSuggestion s) async {
    await ref
        .read(apiProvider)
        .stats
        .postStatsWorkingSuggestionsDismiss(
          body: DismissSuggestionRequest(
            figure: widget.figure,
            key: s.key ?? '',
            value: s.value,
          ),
        );
    if (mounted) ref.invalidate(workingSuggestionsProvider(_query));
  }
}

class _SuggestionTile extends StatelessWidget {
  const _SuggestionTile({
    required this.suggestion,
    required this.onPreview,
    required this.onNotNow,
  });

  final WorkingSuggestion suggestion;
  final VoidCallback onPreview;
  final VoidCallback onNotNow;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final s = suggestion;
    final key = s.key ?? '';
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s14),
      decoration: BoxDecoration(
        color: TokenColors.accentBlue.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(
          color: TokenColors.accentLight.withValues(alpha: 0.35),
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            s.name ?? key,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            '${settingValueText(l10n, key, s.current)} → '
            '${settingValueText(l10n, key, s.value)}',
            style: TokenText.title,
          ),
          if (s.figureNow != null && s.figureWith != null) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              l10n.workingSuggestMoves(
                StatsFormat.whole(s.figureNow),
                StatsFormat.whole(s.figureWith),
              ),
              style: TokenText.caption.copyWith(color: TokenColors.accentLight),
            ),
          ],
          const SizedBox(height: TokenSpace.s8),
          // The coach's sentence, so its figures and hyphens sit as in prose.
          Text(s.reason ?? '', style: workingProse(TokenText.bodyS)),
          const SizedBox(height: TokenSpace.s12),
          Row(
            children: [
              Expanded(
                child: GradientButton(
                  label: l10n.workingSuggestPreview,
                  onPressed: onPreview,
                ),
              ),
              const SizedBox(width: TokenSpace.s10),
              Expanded(
                child: SizedBox(
                  height: 44,
                  child: OutlinedButton(
                    onPressed: onNotNow,
                    child: Text(l10n.workingSuggestNotNow),
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _NoteTile extends StatelessWidget {
  const _NoteTile({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(TokenSpace.s14),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
      ),
      child: Text(text, style: workingProse(TokenText.bodyS)),
    );
  }
}
