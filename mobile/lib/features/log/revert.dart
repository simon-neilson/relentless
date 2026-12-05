import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/section_label.dart';
import 'day_data.dart';
import 'undo.dart';

/// Puts [scope] back exactly as it was at [at] (FR-HIST-03): a dry run
/// first, then [RevertPreview] with what would change and any later edits
/// in the way, then the revert itself with Undo.
///
/// [title] heads the preview, [nothing] says there's nothing to change, and
/// [done] is the toast once it's put back.
Future<void> putBack(
  BuildContext context,
  WidgetRef ref, {
  required RevertScope scope,
  required DateTime at,
  required String title,
  required String nothing,
  required String done,
}) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final history = ref.read(apiProvider).history;
  RevertRequest request({
    required bool dryRun,
    RevertRequestConflictMode? mode,
  }) => RevertRequest(scope: scope, at: at, dryRun: dryRun, conflictMode: mode);
  try {
    final preview = await history.postRevert(body: request(dryRun: true));
    if (!context.mounted) return;
    final changes = preview.changes ?? const [];
    if (changes.isEmpty) {
      messenger.showSnackBar(SnackBar(content: Text(nothing)));
      return;
    }
    final mode = await showDialog<RevertRequestConflictMode>(
      context: context,
      builder: (_) => RevertPreview(
        title: title,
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
      message: done,
      changesetId: result.changeset?.id,
      seconds: 10,
    );
  } on DioException catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

/// What putting something back would change, before it does (FR-HIST-03).
/// When later edits touched the same entries, it asks whether to keep them.
class RevertPreview extends StatelessWidget {
  const RevertPreview({
    super.key,
    required this.title,
    required this.changes,
    required this.conflicts,
  });

  final String title;
  final List<EntityChange> changes;
  final List<EntityChange> conflicts;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    void choose(RevertRequestConflictMode mode) =>
        Navigator.of(context).pop(mode);
    return AlertDialog(
      title: Text(title),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            for (final change in changes)
              Padding(
                padding: const EdgeInsets.only(bottom: TokenSpace.s4),
                child: Text(
                  '${changeActionLabel(l10n, change.action)} '
                  '${change.description ?? ''}',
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

/// What a change did to an entry, in a word.
String changeActionLabel(AppLocalizations l10n, EntityChangeAction? action) =>
    switch (action) {
      EntityChangeAction.created => l10n.logActionAdded,
      EntityChangeAction.changed => l10n.logActionChanged,
      EntityChangeAction.deleted => l10n.logActionRemoved,
      EntityChangeAction.restored => l10n.logActionRestored,
      null => '',
    };
