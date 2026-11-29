import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../coaching/coach_output_view.dart';
import 'chat_widgets.dart';
import 'day_data.dart';
import 'draft_review_sheet.dart';
import 'entry_sheet.dart';
import 'log_chat.dart';
import 'log_settings.dart';
import 'question_card.dart';
import 'undo.dart';

/// One item of the chat, wired up: retry, Undo, editing an entry and
/// answering a question all work from here. Used by the Log tab and by the
/// type-or-talk sheet on other screens.
class ChatItemTile extends ConsumerWidget {
  const ChatItemTile({super.key, required this.item});

  final ChatItem item;

  Future<void> _edit(BuildContext context, WidgetRef ref, Entry entry) async {
    final l10n = AppLocalizations.of(context);
    final chat = ref.read(logChatProvider.notifier);
    final edit = await editEntry(context, entry);
    if (edit == null || !context.mounted) return;
    ref.read(entriesChangedProvider.notifier).changed();
    final changed = edit.changed;
    if (changed != null) chat.entryChanged(changed);
    if (edit.deletedId case final id?) chat.entryDeleted(id);
    showUndoToast(
      context,
      ref,
      message: changed != null ? l10n.logEntrySaved : l10n.logEntryDeleted,
      changesetId: edit.result.changesetId,
      seconds:
          edit.result.undoSeconds ??
          (ref.read(logSettingsProvider).value ?? const LogSettings())
              .undoSeconds,
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final chat = ref.read(logChatProvider.notifier);
    final item = this.item;
    return switch (item) {
      PersonSaid(:final text, :final failed) => PersonBubble(
        text: text,
        failed: failed,
        onRetry: () => chat.retry(item),
      ),
      CoachSaid(:final text) => CoachBubble(text: text),
      CoachReacted(:final output) => Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const CoachBadge(),
          const SizedBox(width: TokenSpace.s10),
          Expanded(child: CoachOutputView(output: output)),
        ],
      ),
      AppliedCard(:final applied, :final undone) => AppliedCardView(
        applied: applied,
        undone: undone,
        onUndo: () => undoChange(context, ref, applied.changesetId!),
        onEdit: (entry) => _edit(context, ref, entry),
      ),
      QuestionAsked(:final question, :final open) => QuestionCard(
        question: question,
        open: open,
        onAnswer: (answer) => chat.answer(
          item,
          shown: answer.shown,
          value: answer.value,
          skipped: answer.skipped,
          confirmed: answer.confirmed,
        ),
      ),
      PhotosSent(:final photos, :final text, :final failed) => PhotoBubble(
        photos: photos,
        text: text,
        failed: failed,
        onRetry: () => chat.retryPhotos(item),
      ),
      DraftProposed(:final draftId, :final summary) => DraftProposedCard(
        summary: summary,
        onReview: () => showDraftReview(context, draftId),
      ),
      Notice(kind: NoticeKind.backfill) => NoticeLine(
        icon: LucideIcons.history,
        text: l10n.logBackfilling,
        color: TokenColors.accentLight,
      ),
      Notice(kind: NoticeKind.handoff) => NoticeLine(
        icon: LucideIcons.sparkles,
        text: l10n.logHandoff,
      ),
      Notice(kind: NoticeKind.error, :final text) => NoticeLine(
        icon: LucideIcons.circleAlert,
        text: text ?? l10n.logCoachError,
        color: TokenColors.statusError,
      ),
    };
  }
}
