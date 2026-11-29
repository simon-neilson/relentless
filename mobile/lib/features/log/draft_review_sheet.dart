import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'draft_screen.dart';

/// Opens a draft's review over the chat (FR-FOOD-04, FR-BACK-03), so a
/// photo's items or a back-fill's days are confirmed or adjusted, then saved,
/// without leaving the Log tab. It has its own messenger, so the Undo toast
/// shows in the sheet.
Future<void> showDraftReview(BuildContext context, String draftId) {
  ScaffoldMessenger.of(context).hideCurrentSnackBar();
  return showModalBottomSheet<void>(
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
}
