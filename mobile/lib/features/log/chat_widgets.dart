import 'dart:async';

import 'package:flutter/foundation.dart' show Uint8List;
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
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
    this.queued,
  });

  final String text;
  final Object? failed;

  /// Waiting on the phone to be sent (NFR-UX-06): shown quietly, never as a
  /// failure. Tapping it offers Remove ([onRemove]).
  final QueuedState? queued;

  /// What to say about [failed], when it isn't an error from the API.
  final String? failedMessage;
  final VoidCallback? onRetry;
  final VoidCallback? onRemove;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final failed = this.failed;
    final queued = this.queued;
    if (queued != null) {
      return Align(
        alignment: AlignmentDirectional.centerEnd,
        child: ConstrainedBox(
          constraints: BoxConstraints(
            maxWidth: MediaQuery.sizeOf(context).width * 0.8,
          ),
          child: QueuedTap(
            state: queued,
            onRemove: onRemove,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.end,
              children: [
                _bubble(),
                const SizedBox(height: TokenSpace.s4),
                QueuedStatus(state: queued),
              ],
            ),
          ),
        ),
      );
    }
    return Align(
      alignment: AlignmentDirectional.centerEnd,
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: MediaQuery.sizeOf(context).width * 0.8,
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            _bubble(),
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

extension on PersonBubble {
  Widget _bubble() => Container(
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
  );
}

/// Where something kept on the phone is up to (NFR-UX-06).
enum QueuedState {
  /// Waiting for a connection.
  waiting,

  /// Waiting behind a question from the coach that needs an answer.
  behindQuestion,

  /// Online, waiting for the coach to finish the one before it.
  next,

  /// On its way now.
  sending,
}

/// The quiet status line under a log kept on the phone (DESIGN
/// `QueuedStatus`): muted, with a cloud-off icon or a small spinner. Never
/// an error colour: waiting isn't a problem.
class QueuedStatus extends StatelessWidget {
  const QueuedStatus({super.key, required this.state});

  final QueuedState state;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final style = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return Semantics(
      liveRegion: true,
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (state == QueuedState.sending)
            const SizedBox.square(
              dimension: 12,
              child: CircularProgressIndicator(
                strokeWidth: 1.5,
                color: TokenColors.textMuted,
              ),
            )
          else
            Icon(
              state == QueuedState.next
                  ? LucideIcons.clock
                  : LucideIcons.cloudOff,
              size: 14,
              color: TokenColors.textMuted,
            ),
          const SizedBox(width: TokenSpace.s4),
          Flexible(
            child: Text(switch (state) {
              QueuedState.waiting => l10n.syncQueuedWaiting,
              QueuedState.behindQuestion => l10n.syncQueuedBehindQuestion,
              QueuedState.sending => l10n.syncQueuedSending,
              QueuedState.next => l10n.syncQueuedNext,
            }, style: style),
          ),
        ],
      ),
    );
  }
}

/// Makes a queued log tappable: a sheet says it's kept on the phone and
/// offers Remove, while it isn't on its way.
class QueuedTap extends StatelessWidget {
  const QueuedTap({
    super.key,
    required this.state,
    required this.child,
    this.onRemove,
  });

  final QueuedState state;
  final Widget child;
  final VoidCallback? onRemove;

  @override
  Widget build(BuildContext context) {
    final onRemove = this.onRemove;
    if (onRemove == null || state == QueuedState.sending) return child;
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () => _open(context, onRemove),
      child: child,
    );
  }

  Future<void> _open(BuildContext context, VoidCallback onRemove) async {
    final l10n = AppLocalizations.of(context);
    final remove = await showAppSheet<bool>(
      context: context,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(
                TokenLayout.screenPaddingX,
                TokenSpace.s16,
                TokenLayout.screenPaddingX,
                TokenSpace.s8,
              ),
              child: Text(
                l10n.syncQueuedExplain,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ),
            ListTile(
              leading: const Icon(LucideIcons.trash2),
              title: Text(l10n.syncQueuedRemove),
              onTap: () => Navigator.of(context).pop(true),
            ),
          ],
        ),
      ),
    );
    if (remove == true) onRemove();
  }
}

/// A favourite tapped with no connection, waiting to be logged: a muted
/// line with its status (NFR-UX-06).
class QueuedFavouriteLine extends StatelessWidget {
  const QueuedFavouriteLine({
    super.key,
    required this.summary,
    required this.state,
    this.onRemove,
  });

  final String summary;
  final QueuedState state;
  final VoidCallback? onRemove;

  @override
  Widget build(BuildContext context) => QueuedTap(
    state: state,
    onRemove: onRemove,
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        Align(
          alignment: AlignmentDirectional.centerEnd,
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(
                LucideIcons.star,
                size: 16,
                color: TokenColors.textMuted,
              ),
              const SizedBox(width: TokenSpace.s8),
              Flexible(child: Text(summary, style: TokenText.bodyS)),
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s4),
        QueuedStatus(state: state),
      ],
    ),
  );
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
  const CoachBadge({
    super.key,
    this.icon = LucideIcons.sparkles,
    this.size = 28,
    this.colour,
  });

  final IconData icon;

  /// The disc's width; the icon is a little over half of it.
  final double size;

  /// A solid fill in place of the brand gradient, such as `status.warning`
  /// for a health note.
  final Color? colour;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Container(
        width: size,
        height: size,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: colour,
          gradient: colour == null ? TokenGradients.brand : null,
        ),
        child: Icon(
          icon,
          size: (size * 4 / 7).roundToDouble(),
          color: TokenColors.textOnGradient,
        ),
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

/// A question said in Log, handed to the coach (FR-NLI-10): Log records,
/// Coach answers. "Ask your coach" opens the answer, closing the quick-log
/// sheet first if that's where it was said.
class AskCoachLine extends StatelessWidget {
  const AskCoachLine({super.key, required this.question});

  final String question;

  void _open(BuildContext context) {
    final router = GoRouter.of(context);
    if (ModalRoute.of(context) is PopupRoute) Navigator.of(context).pop();
    unawaited(router.push(AppRoutes.coachAsk(question)));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        NoticeLine(
          icon: LucideIcons.messageCircleQuestion,
          text: l10n.logAskCoachNotice,
          color: TokenColors.accentLight,
        ),
        if (question.trim().isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(left: 26),
            child: TextButton(
              key: const ValueKey('logAskCoach'),
              onPressed: () => _open(context),
              child: Text(l10n.logAskCoach),
            ),
          ),
      ],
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
    this.queued,
  });

  final List<Uint8List> photos;
  final String? text;
  final Object? failed;
  final VoidCallback? onRetry;
  final VoidCallback? onRemove;

  /// Waiting on the phone to be sent (NFR-UX-06).
  final QueuedState? queued;

  @override
  Widget build(BuildContext context) {
    final queued = this.queued;
    if (queued == null) return _photos(context);
    return QueuedTap(
      state: queued,
      onRemove: onRemove,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          _photos(context),
          const SizedBox(height: TokenSpace.s4),
          QueuedStatus(state: queued),
        ],
      ),
    );
  }

  Widget _photos(BuildContext context) {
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
            onRemove: queued == null ? onRemove : null,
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
