import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'day_data.dart';
import 'log_date.dart';
import 'undo.dart';

/// A day's history (FR-HIST-01 to FR-HIST-03): every change, newest first,
/// each with Undo, and "put this day back as it was at…", which shows what
/// would change before it does.
class DayHistoryScreen extends ConsumerWidget {
  const DayHistoryScreen({super.key, required this.date});

  final DateTime date;

  Future<void> _revert(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final now = ref.read(clockProvider)();
    final picked = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(now),
      helpText: l10n.historyRevertPickTime,
    );
    if (picked == null || !context.mounted) return;
    var at = DateTime(
      date.year,
      date.month,
      date.day,
      picked.hour,
      picked.minute,
    );
    // The day as it is now is already "as it was"; anything later is too.
    if (at.isAfter(now)) at = now;
    final history = ref.read(apiProvider).history;
    RevertRequest request({
      required bool dryRun,
      RevertRequestConflictMode? mode,
    }) => RevertRequest(
      scope: RevertScope(
        kind: RevertScopeKind.range,
        from: isoDate(date),
        to: isoDate(date),
      ),
      at: at,
      dryRun: dryRun,
      conflictMode: mode,
    );
    try {
      final preview = await history.postRevert(body: request(dryRun: true));
      if (!context.mounted) return;
      final changes = preview.changes ?? const [];
      if (changes.isEmpty) {
        messenger.showSnackBar(
          SnackBar(content: Text(l10n.historyRevertNothing)),
        );
        return;
      }
      final mode = await showDialog<RevertRequestConflictMode>(
        context: context,
        builder: (_) => _RevertPreview(
          at: at,
          changes: changes,
          conflicts: preview.conflicts ?? const [],
        ),
      );
      if (mode == null) return;
      final result = await history.postRevert(
        body: request(dryRun: false, mode: mode),
      );
      ref.read(entriesChangedProvider.notifier).changed();
      if (!context.mounted) return;
      showUndoToast(
        context,
        ref,
        message: l10n.historyReverted,
        changesetId: result.changeset?.id,
        seconds: 10,
      );
    } on DioException catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final key = isoDate(date);
    final history = ref.watch(dayHistoryProvider(key));

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.historyTitle(DateFormat('EEE d MMM').format(date))),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ),
          children: [
            OutlinedButton.icon(
              onPressed: () => _revert(context, ref),
              icon: const Icon(LucideIcons.rotateCcw),
              label: Text(l10n.historyRevert),
            ),
            const SizedBox(height: TokenLayout.cardGap),
            ...switch (history) {
              AsyncData(:final value) when value.isEmpty => [
                Text(
                  l10n.historyEmpty,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
              AsyncData(:final value) => [
                for (final changeset in value) ...[
                  _ChangesetCard(
                    changeset: changeset,
                    onUndo: () => undoChange(context, ref, changeset.id!),
                  ),
                  const SizedBox(height: TokenLayout.cardGap),
                ],
              ],
              AsyncError(:final error) when !history.isLoading => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton(
                    onPressed: () => ref.invalidate(dayHistoryProvider(key)),
                    child: Text(l10n.tryAgain),
                  ),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
          ],
        ),
      ),
    );
  }
}

/// One change: what it was, where it came from and when, what it touched,
/// and Undo while it stands.
class _ChangesetCard extends StatelessWidget {
  const _ChangesetCard({required this.changeset, required this.onUndo});

  final ChangesetView changeset;
  final VoidCallback onUndo;

  static final _time = DateFormat('h:mm a');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final undone = changeset.revertedAt != null;
    final at = changeset.createdAt;
    final details = [
      _origin(l10n, changeset.origin),
      if (at != null) _time.format(at.toLocal()).toLowerCase(),
      if (undone) l10n.logUndone,
    ].join(' · ');
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      changeset.description ?? '',
                      style: TokenText.bodyS.copyWith(
                        fontWeight: FontWeight.w600,
                        decoration: undone ? TextDecoration.lineThrough : null,
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s4),
                    Text(details, style: muted),
                  ],
                ),
              ),
              if (!undone)
                TextButton(onPressed: onUndo, child: Text(l10n.logUndo)),
            ],
          ),
          for (final change in changeset.changes ?? const <EntityChange>[])
            Padding(
              padding: const EdgeInsets.only(top: TokenSpace.s4),
              child: Text(
                '${_action(l10n, change.action)} ${change.description ?? ''}',
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ),
        ],
      ),
    );
  }

  static String _origin(AppLocalizations l10n, ChangesetViewOrigin? origin) =>
      switch (origin) {
        ChangesetViewOrigin.chat => l10n.historyFromChat,
        ChangesetViewOrigin.form => l10n.historyFromForm,
        ChangesetViewOrigin.photo => l10n.historyFromPhoto,
        ChangesetViewOrigin.import2 => l10n.historyFromImport,
        ChangesetViewOrigin.backfill => l10n.historyFromBackfill,
        ChangesetViewOrigin.sync2 => l10n.historyFromSync,
        ChangesetViewOrigin.coach => l10n.historyFromCoach,
        ChangesetViewOrigin.workout => l10n.historyFromWorkout,
        ChangesetViewOrigin.undo => l10n.historyFromUndo,
        ChangesetViewOrigin.revert => l10n.historyFromRevert,
        null => '',
      };
}

String _action(AppLocalizations l10n, EntityChangeAction? action) =>
    switch (action) {
      EntityChangeAction.created => l10n.logActionAdded,
      EntityChangeAction.changed => l10n.logActionChanged,
      EntityChangeAction.deleted => l10n.logActionRemoved,
      EntityChangeAction.restored => l10n.logActionRestored,
      null => '',
    };

/// What putting the day back would change, before it does (FR-HIST-03).
/// When later edits touched the same entries, it asks whether to keep them.
class _RevertPreview extends StatelessWidget {
  const _RevertPreview({
    required this.at,
    required this.changes,
    required this.conflicts,
  });

  final DateTime at;
  final List<EntityChange> changes;
  final List<EntityChange> conflicts;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    void choose(RevertRequestConflictMode mode) =>
        Navigator.of(context).pop(mode);
    return AlertDialog(
      title: Text(
        l10n.historyRevertTitle(DateFormat('h:mm a').format(at).toLowerCase()),
      ),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            for (final change in changes)
              Padding(
                padding: const EdgeInsets.only(bottom: TokenSpace.s4),
                child: Text(
                  '${_action(l10n, change.action)} ${change.description ?? ''}',
                  style: TokenText.bodyS,
                ),
              ),
            if (conflicts.isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s10),
              SectionLabel(
                l10n.logConflictTitle,
                color: TokenColors.statusWarning,
              ),
              const SizedBox(height: TokenSpace.s4),
              Text(l10n.logConflictBody, style: muted),
              for (final conflict in conflicts)
                Text('• ${conflict.description ?? ''}', style: muted),
            ],
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(),
          child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
        ),
        if (conflicts.isEmpty)
          TextButton(
            onPressed: () => choose(RevertRequestConflictMode.discardLater),
            child: Text(l10n.historyRevertApply),
          )
        else ...[
          TextButton(
            onPressed: () => choose(RevertRequestConflictMode.discardLater),
            child: Text(l10n.logConflictDiscard),
          ),
          TextButton(
            onPressed: () => choose(RevertRequestConflictMode.keepLater),
            child: Text(l10n.logConflictKeep),
          ),
        ],
      ],
    );
  }
}
