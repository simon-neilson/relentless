import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';

/// Where a tapped reminder of the user's own lands (FR-NOT-03): a small sheet
/// naming the habit or session, with the one thing to do about it. Returns
/// whether [action] was chosen.
Future<bool> showReminderOffer(
  BuildContext context, {
  required String title,
  required String body,
  required String action,
}) async {
  final chosen = await showAppSheet<bool>(
    context: context,
    builder: (context) {
      final l10n = AppLocalizations.of(context);
      return Padding(
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s20,
          TokenLayout.screenPaddingX,
          TokenSpace.s16,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(title, style: TokenText.title),
            const SizedBox(height: TokenSpace.s4),
            Text(
              body,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s20),
            GradientButton(
              key: const ValueKey('reminderOffer.go'),
              label: action,
              onPressed: () => Navigator.of(context).pop(true),
            ),
            const SizedBox(height: TokenSpace.s4),
            TextButton(
              onPressed: () => Navigator.of(context).pop(false),
              child: Text(l10n.trainNotNow),
            ),
          ],
        ),
      );
    },
  );
  return chosen ?? false;
}
