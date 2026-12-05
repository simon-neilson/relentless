import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'day_data.dart';
import 'log_chat.dart';

/// Undoes a changeset (FR-HIST-02). When later changes touched the same
/// entries, the API answers 409 with them, and this asks whether to keep
/// them (FR-HIST-03). Returns whether it was undone.
Future<bool> undoChange(
  BuildContext context,
  WidgetRef ref,
  String changesetId,
) => undoChanges(context, ref, [changesetId]);

/// Undoes several changesets, newest first, as one step: what one message
/// saved, or the deletes of its entries. Stops at the first that fails.
Future<bool> undoChanges(
  BuildContext context,
  WidgetRef ref,
  List<String> changesetIds,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final history = ref.read(apiProvider).history;
  final chat = ref.read(logChatProvider.notifier);
  var any = false;
  try {
    for (final changesetId in changesetIds.reversed) {
      try {
        await history.postChangesetsByIdUndo(
          id: changesetId,
          body: const ChangesetUndoRequest(),
        );
      } on DioException catch (error) {
        final conflicts = _conflicts(error);
        if (conflicts == null || !context.mounted) rethrow;
        final mode = await showDialog<ChangesetUndoRequestConflictMode>(
          context: context,
          builder: (_) => ConflictDialog(conflicts: conflicts),
        );
        if (mode == null) break;
        await history.postChangesetsByIdUndo(
          id: changesetId,
          body: ChangesetUndoRequest(conflictMode: mode),
        );
      }
      any = true;
      chat.undone(changesetId);
    }
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
    if (any) ref.read(entriesChangedProvider.notifier).changed();
    return false;
  }
  if (!any) return false;
  unawaited(HapticFeedback.lightImpact());
  ref.read(entriesChangedProvider.notifier).changed();
  messenger.showSnackBar(SnackBar(content: Text(l10n.logUndone)));
  return true;
}

/// The toast after every save, with Undo for [seconds] (FR-HIST-02,
/// NFR-UX-01). [context] must outlive the toast: the screen's, not a sheet's.
void showUndoToast(
  BuildContext context,
  WidgetRef ref, {
  required String message,
  required String? changesetId,
  required int seconds,
  List<String>? changesetIds,
}) {
  final undo = changesetIds ?? [?changesetId];
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context)..hideCurrentSnackBar();
  messenger.showSnackBar(
    SnackBar(
      content: Text(message),
      duration: Duration(seconds: seconds.clamp(1, 120)),
      // A snackbar with an action stays until dismissed; this one goes when
      // the undo window closes.
      persist: false,
      action: undo.isEmpty
          ? null
          : SnackBarAction(
              label: l10n.logUndo,
              onPressed: () {
                if (context.mounted) undoChanges(context, ref, undo);
              },
            ),
    ),
  );
}

/// The later changes a 409 lists, if that's why it failed.
List<EntityChange>? _conflicts(DioException error) {
  if (error.response?.statusCode != 409) return null;
  final body = error.response?.data;
  if (body is! Map || body['conflicts'] is! List) return null;
  return [
    for (final conflict in body['conflicts'] as List)
      if (conflict is Map<String, Object?>) EntityChange.fromJson(conflict),
  ];
}

/// Asks "keep later changes?" for an undo that would overwrite them.
class ConflictDialog extends StatelessWidget {
  const ConflictDialog({super.key, required this.conflicts});

  final List<EntityChange> conflicts;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    void choose(ChangesetUndoRequestConflictMode mode) =>
        Navigator.of(context).pop(mode);
    return AlertDialog(
      title: Text(l10n.logConflictTitle),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(l10n.logConflictBody, style: TokenText.bodyS),
            const SizedBox(height: TokenSpace.s10),
            for (final conflict in conflicts)
              Padding(
                padding: const EdgeInsets.only(bottom: TokenSpace.s4),
                child: Text(
                  '• ${conflict.description ?? ''}',
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ),
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(),
          child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
        ),
        TextButton(
          onPressed: () =>
              choose(ChangesetUndoRequestConflictMode.discardLater),
          child: Text(l10n.logConflictDiscard),
        ),
        TextButton(
          onPressed: () => choose(ChangesetUndoRequestConflictMode.keepLater),
          child: Text(l10n.logConflictKeep),
        ),
      ],
    );
  }
}
