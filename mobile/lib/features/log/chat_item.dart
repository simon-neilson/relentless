import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/sync/connection.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../coaching/coach_output_view.dart';
import 'chat_widgets.dart';
import 'day_data.dart';
import 'draft_review_sheet.dart';
import 'entry_sheet.dart';
import 'log_chat.dart';
import 'log_queue.dart';
import 'processed_card.dart';
import 'question_card.dart';
import 'undo.dart';
import '../stats/body_units.dart';

/// One item of the chat, wired up: retry, Undo, editing an entry and
/// answering a question all work from here. Used by the Log tab and by the
/// type-or-talk sheet on other screens.
class ChatItemTile extends ConsumerWidget {
  const ChatItemTile({super.key, required this.item});

  final ChatItem item;

  Future<void> _edit(BuildContext context, WidgetRef ref, Entry entry) async {
    final l10n = AppLocalizations.of(context);
    final chat = ref.read(logChatProvider.notifier);
    final entriesChanged = ref.read(entriesChangedProvider.notifier);
    final edit = await editEntry(context, entry);
    if (edit == null) return;
    entriesChanged.changed();
    final changed = edit.changed;
    if (changed != null) chat.entryChanged(changed);
    // The card goes once nothing on it is left, so the screen shows the toast.
    if (edit.deletedId case final id?) chat.entryDeleted(id);
    chat.changed(changed != null ? l10n.logEntrySaved : l10n.logEntryDeleted, [
      ?edit.result.changesetId,
    ], undoSeconds: edit.result.undoSeconds);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final chat = ref.read(logChatProvider.notifier);
    final item = this.item;
    QueuedState? queued(String? id) {
      if (id == null) return null;
      final queue = ref.watch(logQueueProvider);
      if (queue.sendingId == id) return QueuedState.sending;
      if (ref.watch(logChatProvider.select((c) => c.openQuestion != null))) {
        return QueuedState.behindQuestion;
      }
      // Online, behind the one the coach is working on now.
      final working =
          queue.sendingId != null ||
          ref.watch(logChatProvider.select((c) => c.sending));
      return ref.watch(onlineProvider) && working
          ? QueuedState.next
          : QueuedState.waiting;
    }

    return switch (item) {
      PersonSaid(:final text, :final queuedId?) => PersonBubble(
        text: text,
        queued: queued(queuedId),
        onRemove: () => chat.removeQueued(item),
      ),
      PersonSaid(:final text, :final failed, :final canRetry) => PersonBubble(
        text: text,
        failed: failed,
        failedMessage: switch (failed) {
          NoReply(:final text) => text ?? l10n.logNoReply,
          _ => null,
        },
        onRetry: canRetry ? () => chat.retry(item) : null,
        onRemove: () => chat.removeFailed(item),
      ),
      FavouriteQueued(:final summary, :final queuedId) => QueuedFavouriteLine(
        summary: summary,
        state: queued(queuedId)!,
        onRemove: () => chat.removeQueued(item),
      ),
      CoachSaid(:final text) => CoachBubble(text: text),
      CareAlert(:final alert) => MedicalAlertCard(alert: alert),
      ProcessedEntry() => _ProcessedTile(
        item: item,
        onEdit: (entry) => _edit(context, ref, entry),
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
      PhotosSent(:final photos, :final text, :final queuedId?) => PhotoBubble(
        photos: photos,
        text: text,
        queued: queued(queuedId),
        onRemove: () => chat.removeQueued(item),
      ),
      PhotosSent(:final photos, :final text, :final failed) => PhotoBubble(
        photos: photos,
        text: text,
        failed: failed,
        onRetry: () => chat.retryPhotos(item),
        onRemove: () => chat.removeFailed(item),
      ),
      DraftProposed(:final draftId, :final summary) => Consumer(
        builder: (context, ref, _) {
          final draft = ref.watch(draftProvider(draftId)).value;
          return DraftProposedCard(
            summary: summary,
            status: draft?.status,
            title: draft?.title,
            onReview: () => showDraftReview(context, draftId),
          );
        },
      ),
      Notice(kind: NoticeKind.backfill) => NoticeLine(
        icon: LucideIcons.history,
        text: l10n.logBackfilling,
        color: TokenColors.accentLight,
      ),
      Notice(kind: NoticeKind.askCoach, :final text) => AskCoachLine(
        question: text ?? '',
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

/// A processed message (§7.4 Log): its entries, drafts and the coach's
/// explanation in one card, with Edit, Delete and Undo.
class _ProcessedTile extends ConsumerWidget {
  const _ProcessedTile({required this.item, required this.onEdit});

  final ProcessedEntry item;
  final ValueChanged<Entry> onEdit;

  Future<void> _delete(
    BuildContext context,
    WidgetRef ref,
    List<Entry> entries,
  ) async {
    final l10n = AppLocalizations.of(context);
    final sure = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.logDeleteProcessedTitle(entries.length)),
        content: Text(
          [for (final entry in entries) entry.description ?? ''].join('\n'),
          style: TokenText.bodyS,
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.logDeleteAction),
          ),
        ],
      ),
    );
    if (sure != true || !context.mounted) return;
    final api = ref.read(apiProvider).entries;
    final chat = ref.read(logChatProvider.notifier);
    final entriesChanged = ref.read(entriesChangedProvider.notifier);
    final messenger = ScaffoldMessenger.of(context);
    final changesets = <String>[];
    int? seconds;
    Object? failed;
    for (final entry in entries) {
      try {
        final result = await api.deleteEntriesById(id: entry.id!);
        if (result.changesetId case final id?) changesets.add(id);
        seconds ??= result.undoSeconds;
        chat.entryDeleted(entry.id!);
      } on Object catch (error) {
        failed = error;
        break;
      }
    }
    if (changesets.isNotEmpty) entriesChanged.changed();
    if (failed != null) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(failed).message(l10n))),
      );
      return;
    }
    // The card has gone with its entries, so the screen shows the toast.
    chat.changed(
      l10n.logEntriesDeleted(entries.length),
      changesets,
      undoSeconds: seconds,
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final drafts = [
      for (final outcome in item.outcomes)
        if (outcome is DraftProposed) outcome,
    ];
    final draftViews = {
      for (final draft in drafts)
        draft.draftId: ref.watch(draftProvider(draft.draftId)).value,
    };
    final entries = [
      ...item.entries,
      for (final draft in drafts)
        ...?ref.watch(draftEntriesProvider(draft.draftId)).value,
    ];
    final live = [
      for (final entry in entries)
        if (entry.deleted != true) entry,
    ];
    final openDrafts = [
      for (final draft in drafts)
        if (draftViews[draft.draftId]?.status case null || DraftViewStatus.open)
          draft,
    ];
    final discarded =
        drafts.isNotEmpty &&
        drafts.every(
          (draft) =>
              draftViews[draft.draftId]?.status == DraftViewStatus.discarded,
        );
    final changesets = item.changesets;
    final status = item.undone && drafts.isEmpty
        ? ProcessedStatus.undone
        : discarded && live.isEmpty
        ? ProcessedStatus.discarded
        : live.isEmpty && entries.isNotEmpty
        ? ProcessedStatus.deleted
        : live.isEmpty && openDrafts.isNotEmpty
        ? ProcessedStatus.draft
        : ProcessedStatus.saved;
    String draftName(DraftProposed draft) =>
        draftViews[draft.draftId]?.title ?? draft.summary;
    final updated = updateSummaries(item.outcomes);
    final body = ref.watch(bodyWeightUnitProvider);
    final summary = switch (status) {
      ProcessedStatus.draft =>
        openDrafts.map((draft) => draft.summary).join(' · '),
      ProcessedStatus.discarded => l10n.logDraftDiscarded(
        draftName(drafts.first),
      ),
      _ when updated.lines.isNotEmpty => [
        ...updated.lines,
        macroSummary(l10n, [
          for (final entry in live)
            if (!updated.ids.contains(entry.id)) entry,
        ], body: body),
      ].where((part) => part.isNotEmpty).join(' · '),
      _ => macroSummary(l10n, live, body: body),
    };
    final said = item.said;
    return ProcessedCard(
      text: item.text,
      photos: said is PhotosSent ? said.photos : const [],
      status: status,
      summary: summary.isEmpty ? l10n.logEntrySaved : summary,
      entries: entries,
      notes: item.notes,
      answered: item.answered,
      drafts: [
        for (final draft in drafts)
          (
            label: switch (draftViews[draft.draftId]?.status) {
              DraftViewStatus.committed => l10n.logDraftSaved(draftName(draft)),
              DraftViewStatus.discarded => l10n.logDraftDiscarded(
                draftName(draft),
              ),
              _ => l10n.logDraftToReview(draftName(draft)),
            },
            action: openDrafts.contains(draft)
                ? l10n.logReviewDraft
                : l10n.logViewDraft,
            onTap: () => showDraftReview(context, draft.draftId),
          ),
      ],
      onEdit: live.isEmpty ? null : onEdit,
      onDelete: live.isEmpty ? null : () => _delete(context, ref, live),
      onUndo: changesets.isEmpty || item.undone
          ? null
          : () => undoChanges(context, ref, changesets),
    );
  }
}
