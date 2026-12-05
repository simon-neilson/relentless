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
import '../train/weight_units.dart';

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

  /// Where something waiting on the phone stands, or null when [id] is
  /// null: it isn't waiting.
  static QueuedState? _queued(WidgetRef ref, String? id) {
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

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final chat = ref.read(logChatProvider.notifier);
    final item = this.item;
    return switch (item) {
      PersonSaid() => _person(context, ref, chat, item),
      PhotosSent() => _photos(ref, chat, item),
      Notice() => _notice(context, item),
      FavouriteQueued(:final summary, :final queuedId) => QueuedFavouriteLine(
        summary: summary,
        state: _queued(ref, queuedId)!,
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
    };
  }

  /// What the person said: waiting on the phone, failed, or sent.
  Widget _person(
    BuildContext context,
    WidgetRef ref,
    LogChatController chat,
    PersonSaid item,
  ) {
    if (item.queuedId case final queuedId?) {
      return PersonBubble(
        text: item.text,
        queued: _queued(ref, queuedId),
        onRemove: () => chat.removeQueued(item),
      );
    }
    final failed = item.failed;
    return PersonBubble(
      text: item.text,
      failed: failed,
      failedMessage: switch (failed) {
        NoReply(:final text) => text ?? AppLocalizations.of(context).logNoReply,
        _ => null,
      },
      onRetry: item.canRetry ? () => chat.retry(item) : null,
      onRemove: () => chat.removeFailed(item),
    );
  }

  /// Photos sent: waiting on the phone, failed, or sent.
  Widget _photos(WidgetRef ref, LogChatController chat, PhotosSent item) {
    if (item.queuedId case final queuedId?) {
      return PhotoBubble(
        photos: item.photos,
        text: item.text,
        queued: _queued(ref, queuedId),
        onRemove: () => chat.removeQueued(item),
      );
    }
    return PhotoBubble(
      photos: item.photos,
      text: item.text,
      failed: item.failed,
      onRetry: () => chat.retryPhotos(item),
      onRemove: () => chat.removeFailed(item),
    );
  }

  /// A line from the app in the chat.
  Widget _notice(BuildContext context, Notice item) {
    final l10n = AppLocalizations.of(context);
    return switch (item.kind) {
      NoticeKind.backfill => NoticeLine(
        icon: LucideIcons.history,
        text: l10n.logBackfilling,
        color: TokenColors.accentLight,
      ),
      NoticeKind.askCoach => AskCoachLine(question: item.text ?? ''),
      NoticeKind.handoff => NoticeLine(
        icon: LucideIcons.sparkles,
        text: l10n.logHandoff,
      ),
      NoticeKind.error => NoticeLine(
        icon: LucideIcons.circleAlert,
        text: item.text ?? l10n.logCoachError,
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
    final view = _ProcessedView(
      item,
      drafts: drafts,
      draftViews: {
        for (final draft in drafts)
          draft.draftId: ref.watch(draftProvider(draft.draftId)).value,
      },
      entries: [
        ...item.entries,
        for (final draft in drafts)
          ...?ref.watch(draftEntriesProvider(draft.draftId)).value,
      ],
    );
    final live = view.live;
    final changesets = item.changesets;
    final summary = view.summary(l10n, ref.watch(bodyWeightUnitProvider));
    final said = item.said;
    return ProcessedCard(
      text: item.text,
      photos: said is PhotosSent ? said.photos : const [],
      status: view.status,
      summary: summary.isEmpty ? l10n.logEntrySaved : summary,
      entries: view.entries,
      notes: item.notes,
      answered: item.answered,
      drafts: [
        for (final draft in drafts)
          (
            label: view.draftLabel(l10n, draft),
            action: view.openDrafts.contains(draft)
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

/// A processed message as its card shows it: where it stands, and its one
/// line, from what it saved and the drafts it proposed.
class _ProcessedView {
  _ProcessedView(
    this.item, {
    required this.drafts,
    required this.draftViews,
    required this.entries,
  });

  final ProcessedEntry item;
  final List<DraftProposed> drafts;
  final Map<String, DraftView?> draftViews;

  /// Everything it saved, its drafts' entries too, deleted ones included.
  final List<Entry> entries;

  /// What it saved that's still there.
  late final List<Entry> live = [
    for (final entry in entries)
      if (entry.deleted != true) entry,
  ];

  /// Drafts still to review.
  late final List<DraftProposed> openDrafts = [
    for (final draft in drafts)
      if (_statusOf(draft) case null || DraftViewStatus.open) draft,
  ];

  DraftViewStatus? _statusOf(DraftProposed draft) =>
      draftViews[draft.draftId]?.status;

  bool get _discarded =>
      drafts.isNotEmpty &&
      drafts.every((draft) => _statusOf(draft) == DraftViewStatus.discarded);

  late final ProcessedStatus status = switch (live.isEmpty) {
    _ when item.undone && drafts.isEmpty => ProcessedStatus.undone,
    true when _discarded => ProcessedStatus.discarded,
    true when entries.isNotEmpty => ProcessedStatus.deleted,
    true when openDrafts.isNotEmpty => ProcessedStatus.draft,
    _ => ProcessedStatus.saved,
  };

  String _name(DraftProposed draft) =>
      draftViews[draft.draftId]?.title ?? draft.summary;

  /// The line under the person's words: the drafts, or what was saved.
  String summary(AppLocalizations l10n, WeightUnit body) {
    final updated = updateSummaries(item.outcomes);
    return switch (status) {
      ProcessedStatus.draft =>
        openDrafts.map((draft) => draft.summary).join(' · '),
      ProcessedStatus.discarded => l10n.logDraftDiscarded(_name(drafts.first)),
      _ when updated.lines.isNotEmpty => [
        ...updated.lines,
        macroSummary(l10n, [
          for (final entry in live)
            if (!updated.ids.contains(entry.id)) entry,
        ], body: body),
      ].where((part) => part.isNotEmpty).join(' · '),
      _ => macroSummary(l10n, live, body: body),
    };
  }

  /// A draft's line: saved, discarded, or to review.
  String draftLabel(AppLocalizations l10n, DraftProposed draft) =>
      switch (_statusOf(draft)) {
        DraftViewStatus.committed => l10n.logDraftSaved(_name(draft)),
        DraftViewStatus.discarded => l10n.logDraftDiscarded(_name(draft)),
        _ => l10n.logDraftToReview(_name(draft)),
      };
}
