import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// An error in words with an icon, so colour is never the only signal
/// (DESIGN.md §1). Screen readers announce it when it appears.
class ErrorMessage extends StatelessWidget {
  const ErrorMessage(this.message, {super.key});

  final String message;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      liveRegion: true,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(
            LucideIcons.circleAlert,
            size: 20,
            color: TokenColors.statusError,
          ),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Text(
              message,
              style: TokenText.bodyS.copyWith(color: TokenColors.statusError),
            ),
          ),
        ],
      ),
    );
  }
}
