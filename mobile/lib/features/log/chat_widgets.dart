import 'package:flutter/foundation.dart' show Uint8List;
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/markdown_text.dart';
import '../../ui/section_label.dart';
import 'conversation.dart';
import 'entry_view.dart';

/// What the person said, on the right in the `user.bubble` style. A message
/// that didn't get through, or got no reply, says so, with Try again and
/// Remove.
class PersonBubble extends StatelessWidget {
  const PersonBubble({
    super.key,
    required this.text,
    this.failed,
    this.failedMessage,
    this.onRetry,
    this.onRemove,
  });

  final String text;
  final Object? failed;

  /// What to say about [failed], when it isn't an error from the API.
  final String? failedMessage;
  final VoidCallback? onRetry;
  final VoidCallback? onRemove;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final failed = this.failed;
    return Align(
      alignment: AlignmentDirectional.centerEnd,
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: MediaQuery.sizeOf(context).width * 0.8,
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            Container(
              padding: const EdgeInsets.symmetric(
                horizontal: TokenSpace.s14,
                vertical: TokenSpace.s10,
              ),
              decoration: BoxDecoration(
                color: TokenColors.userBubbleFill,
                border: Border.all(
                  color: TokenColors.userBubbleBorder,
                  width: TokenColors.userBubbleBorderWidth,
                ),
                borderRadius: const BorderRadius.only(
                  topLeft: Radius.circular(TokenRadius.tile),
                  topRight: Radius.circular(TokenRadius.tile),
                  bottomLeft: Radius.circular(TokenRadius.tile),
                  bottomRight: Radius.circular(TokenSpace.s4),
                ),
              ),
              child: Text(text, style: TokenText.body),
            ),
            if (failed != null) ...[
              const SizedBox(height: TokenSpace.s4),
              Semantics(
                liveRegion: true,
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Icon(
                      LucideIcons.circleAlert,
                      size: 16,
                      color: TokenColors.statusError,
                    ),
                    const SizedBox(width: TokenSpace.s4),
                    Flexible(
                      child: Text(
                        failedMessage ?? ApiProblem.from(failed).message(l10n),
                        style: TokenText.caption.copyWith(
                          color: TokenColors.statusError,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  if (onRemove != null)
                    TextButton.icon(
                      onPressed: onRemove,
                      icon: const Icon(LucideIcons.trash2, size: 16),
                      label: Text(l10n.logRemoveFailed),
                    ),
                  if (onRetry != null)
                    TextButton.icon(
                      onPressed: onRetry,
                      icon: const Icon(LucideIcons.rotateCcw, size: 16),
                      label: Text(l10n.tryAgain),
                    ),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// The coach's reply, on the left, with a small spark badge.
class CoachBubble extends StatelessWidget {
  const CoachBubble({super.key, required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const CoachBadge(),
        const SizedBox(width: TokenSpace.s10),
        Expanded(child: MarkdownText(text)),
      ],
    );
  }
}

/// A gradient disc with a spark: the coach (DESIGN.md §6, CoachCard).
class CoachBadge extends StatelessWidget {
  const CoachBadge({super.key, this.icon = LucideIcons.sparkles});

  final IconData icon;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Container(
        width: 28,
        height: 28,
        decoration: const BoxDecoration(
          shape: BoxShape.circle,
          gradient: TokenGradients.brand,
        ),
        child: Icon(icon, size: 16, color: TokenColors.textOnGradient),
      ),
    );
  }
}

/// A line from the app: passing a request on, or a polite error.
class NoticeLine extends StatelessWidget {
  const NoticeLine({
    super.key,
    required this.icon,
    required this.text,
    this.color,
  });

  final IconData icon;
  final String text;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final color = this.color ?? TokenColors.textMuted;
    return Semantics(
      liveRegion: true,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(icon, size: 18, color: color),
          const SizedBox(width: TokenSpace.s8),
          Expanded(
            child: Text(text, style: TokenText.bodyS.copyWith(color: color)),
          ),
        ],
      ),
    );
  }
}

/// Shown while the coach works on a message.
class CoachThinking extends StatelessWidget {
  const CoachThinking({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      liveRegion: true,
      label: l10n.logThinking,
      child: Row(
        children: [
          const CoachBadge(),
          const SizedBox(width: TokenSpace.s10),
          Text(
            l10n.logThinking,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

/// What was saved, as an editable confirmation card (DESIGN.md §6,
/// ConfirmCard; FR-NLI-06): a gradient check, the one-line summary, Undo,
/// and each entry with its amount, provenance and time. Tapping an entry
/// opens it to edit.
class AppliedCardView extends StatelessWidget {
  const AppliedCardView({
    super.key,
    required this.applied,
    required this.undone,
    required this.onUndo,
    required this.onEdit,
  });

  final CoachApplied applied;
  final bool undone;
  final VoidCallback onUndo;
  final ValueChanged<Entry> onEdit;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final canUndo = applied.changesetId != null && !undone;
    return AnimatedOpacity(
      opacity: undone ? 0.55 : 1,
      duration: TokenMotion.base,
      child: GlassCard(
        padding: const EdgeInsets.fromLTRB(
          TokenSpace.s16,
          TokenSpace.s14,
          TokenSpace.s10,
          TokenSpace.s10,
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                CoachBadge(
                  icon: undone ? LucideIcons.undo2 : LucideIcons.check,
                ),
                const SizedBox(width: TokenSpace.s10),
                Expanded(
                  child: Text(
                    applied.summary,
                    style: TokenText.bodyS.copyWith(
                      fontWeight: FontWeight.w600,
                      decoration: undone ? TextDecoration.lineThrough : null,
                    ),
                  ),
                ),
                if (canUndo)
                  _UndoPill(onTap: onUndo)
                else if (undone)
                  Padding(
                    padding: const EdgeInsets.only(right: TokenSpace.s8),
                    child: SectionLabel(l10n.logUndoneLabel),
                  ),
              ],
            ),
            if (applied.entries.isNotEmpty && !undone) ...[
              const SizedBox(height: TokenSpace.s4),
              for (final entry in applied.entries)
                if (entry.deleted != true)
                  Padding(
                    padding: const EdgeInsets.only(right: TokenSpace.s8),
                    child: EntryRow(entry: entry, onTap: () => onEdit(entry)),
                  ),
            ],
          ],
        ),
      ),
    );
  }
}

class _UndoPill extends StatelessWidget {
  const _UndoPill({required this.onTap});

  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      label: l10n.logUndo,
      excludeSemantics: true,
      child: InkWell(
        onTap: onTap,
        customBorder: const StadiumBorder(),
        child: Container(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
            minWidth: TokenLayout.minTouchTarget,
          ),
          alignment: Alignment.center,
          padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s12),
          child: Container(
            padding: const EdgeInsets.symmetric(
              horizontal: TokenSpace.s12,
              vertical: TokenSpace.s4,
            ),
            decoration: ShapeDecoration(
              color: TokenColors.surfacePill,
              shape: StadiumBorder(
                side: BorderSide(color: TokenColors.borderGlass),
              ),
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                const Icon(LucideIcons.undo2, size: 14),
                const SizedBox(width: TokenSpace.s4),
                Text(l10n.logUndo, style: TokenText.caption),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Photos the person sent, as thumbnails on their side of the chat, with
/// what they said about them.
class PhotoBubble extends StatelessWidget {
  const PhotoBubble({
    super.key,
    required this.photos,
    this.text,
    this.failed,
    this.onRetry,
    this.onRemove,
  });

  final List<Uint8List> photos;
  final String? text;
  final Object? failed;
  final VoidCallback? onRetry;
  final VoidCallback? onRemove;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final text = this.text;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        Semantics(
          label: l10n.logPhotosSemantics(photos.length),
          child: Wrap(
            alignment: WrapAlignment.end,
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s8,
            children: [
              for (final photo in photos)
                ClipRRect(
                  borderRadius: BorderRadius.circular(TokenRadius.tile),
                  child: Image.memory(
                    photo,
                    width: 96,
                    height: 96,
                    fit: BoxFit.cover,
                    excludeFromSemantics: true,
                    errorBuilder: (_, _, _) => Container(
                      width: 96,
                      height: 96,
                      color: TokenColors.surfacePill,
                      child: const Icon(LucideIcons.image),
                    ),
                  ),
                ),
            ],
          ),
        ),
        if ((text != null && text.isNotEmpty) || failed != null) ...[
          const SizedBox(height: TokenSpace.s8),
          PersonBubble(
            text: text ?? '',
            failed: failed,
            onRetry: onRetry,
            onRemove: onRemove,
          ),
        ],
      ],
    );
  }
}

/// A draft the coach proposed from a back-fill, with Review (FR-BACK-03).
/// Once it's saved the card says so, and Review becomes View.
class DraftProposedCard extends StatelessWidget {
  const DraftProposedCard({
    super.key,
    required this.summary,
    required this.onReview,
    this.status,
    this.title,
  });

  final String summary;
  final VoidCallback onReview;

  /// The draft's state now; null while it's being fetched, or if it can't be.
  final DraftViewStatus? status;
  final String? title;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = title ?? summary;
    final (icon, text) = switch (status) {
      DraftViewStatus.committed => (
        LucideIcons.circleCheck,
        l10n.logDraftSaved(name),
      ),
      DraftViewStatus.discarded => (
        LucideIcons.circleMinus,
        l10n.logDraftDiscarded(name),
      ),
      _ => (LucideIcons.listChecks, summary),
    };
    final open = status == null || status == DraftViewStatus.open;
    return GlassCard(
      padding: const EdgeInsets.fromLTRB(
        TokenSpace.s16,
        TokenSpace.s10,
        TokenSpace.s8,
        TokenSpace.s10,
      ),
      child: Row(
        children: [
          CoachBadge(icon: icon),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Text(
              text,
              style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
            ),
          ),
          TextButton(
            onPressed: onReview,
            child: Text(open ? l10n.logReviewDraft : l10n.logViewDraft),
          ),
        ],
      ),
    );
  }
}
