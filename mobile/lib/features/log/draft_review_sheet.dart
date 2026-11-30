import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import 'day_data.dart';
import 'draft_screen.dart';

/// A draft as it stands now, so its card in the chat says whether it's been
/// saved. Refreshed when its review closes.
final draftProvider = FutureProvider.autoDispose.family<DraftView, String>(
  (ref, draftId) => ref.watch(apiProvider).drafts.getDraftsById(id: draftId),
  retry: (_, _) => null,
);

/// What a saved draft put in the log, as it is now, deleted entries
/// included, so the message it came from can show its macros and edit or
/// delete them. Empty until the draft is saved.
final draftEntriesProvider = FutureProvider.autoDispose
    .family<List<Entry>, String>((ref, draftId) async {
      ref.watch(entriesChangedProvider);
      final draft = await ref.watch(draftProvider(draftId).future);
      if (draft.status != DraftViewStatus.committed) return const [];
      final entries = ref.watch(apiProvider).entries;
      final found = await Future.wait([
        for (final day in draft.days ?? const <DraftDay>[])
          for (final item in day.items ?? const <DraftItemView>[])
            if (item.committedEntryId case final id?)
              entries
                  .getEntriesById(id: id)
                  .then<Entry?>((entry) => entry, onError: (_) => null),
      ]);
      return found.nonNulls.toList();
    }, retry: (_, _) => null);

/// Opens a draft's review over the chat (FR-BACK-03), so a back-fill's days
/// are confirmed or adjusted, then saved, without leaving the Log tab. It has
/// its own messenger, so the Undo toast shows in the sheet. When it closes,
/// the draft's card in the chat catches up.
Future<void> showDraftReview(BuildContext context, String draftId) async {
  final container = ProviderScope.containerOf(context, listen: false);
  ScaffoldMessenger.of(context).hideCurrentSnackBar();
  await showAppSheet<void>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    useRootNavigator: true,
    builder: (context) {
      final l10n = AppLocalizations.of(context);
      return SizedBox(
        height: MediaQuery.sizeOf(context).height * 0.9,
        child: ScaffoldMessenger(
          child: Scaffold(
            backgroundColor: Colors.transparent,
            body: Column(
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(
                    TokenLayout.screenPaddingX,
                    TokenSpace.s12,
                    TokenSpace.s8,
                    0,
                  ),
                  child: Row(
                    children: [
                      Expanded(
                        child: Text(
                          l10n.draftReviewTitle,
                          style: TokenText.title,
                        ),
                      ),
                      IconButton(
                        tooltip: MaterialLocalizations.of(context)
                            .closeButtonTooltip,
                        icon: const Icon(LucideIcons.x),
                        onPressed: () => Navigator.of(context).pop(),
                      ),
                    ],
                  ),
                ),
                Expanded(child: DraftScreen(draftId: draftId, embedded: true)),
              ],
            ),
          ),
        ),
      );
    },
  );
  container.invalidate(draftProvider(draftId));
}
