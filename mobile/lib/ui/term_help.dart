import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../l10n/app_localizations.dart';
import '../theme/tokens.g.dart';
import 'bottom_insets.dart';

/// A word with a small info mark beside it. Tapping either opens a sheet
/// that says what the word means (NFR-UX-10), for terms that lifters know
/// and newcomers may not, such as block, volume and est. 1RM.
class TermHelp extends StatelessWidget {
  const TermHelp({
    super.key,
    required this.term,
    required this.meaning,
    this.style,
  });

  final String term;
  final String meaning;
  final TextStyle? style;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final text = style ?? DefaultTextStyle.of(context).style;
    return Semantics(
      button: true,
      label: l10n.termHelpLabel(term),
      excludeSemantics: true,
      child: InkWell(
        borderRadius: BorderRadius.circular(TokenSpace.s8),
        onTap: () => showTermHelp(context, term: term, meaning: meaning),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Flexible(child: Text(term, style: text)),
            const SizedBox(width: TokenSpace.s4),
            Icon(
              LucideIcons.info,
              size: (text.fontSize ?? 14) * 0.95,
              color: TokenColors.textMuted,
            ),
          ],
        ),
      ),
    );
  }
}

/// The sheet [TermHelp] opens: the term and what it means.
Future<void> showTermHelp(
  BuildContext context, {
  required String term,
  required String meaning,
}) => showAppSheet<void>(
  context: context,
  builder: (context) {
    final l10n = AppLocalizations.of(context);
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s16,
          TokenLayout.screenPaddingX,
          TokenSpace.s8,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(term, style: TokenText.displayM),
            const SizedBox(height: TokenSpace.s8),
            Text(meaning, style: TokenText.body),
            const SizedBox(height: TokenSpace.s8),
            Align(
              alignment: Alignment.centerRight,
              child: TextButton(
                onPressed: () => Navigator.of(context).pop(),
                child: Text(l10n.close),
              ),
            ),
          ],
        ),
      ),
    );
  },
);
