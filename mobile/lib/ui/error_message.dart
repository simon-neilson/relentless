import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../core/problems/problem_reporter.dart';
import '../theme/tokens.g.dart';

/// An error in words with an icon, so colour is never the only signal
/// (DESIGN.md §1). Screen readers announce it when it appears.
///
/// Each error shown is reported as a problem (FR-ADM-15), stripped of numbers
/// and quoted text, so the owner sees it without being told.
class ErrorMessage extends StatefulWidget {
  const ErrorMessage(this.message, {super.key});

  final String message;

  @override
  State<ErrorMessage> createState() => _ErrorMessageState();
}

class _ErrorMessageState extends State<ErrorMessage> {
  @override
  void initState() {
    super.initState();
    ProblemReporter.report(ProblemKind.shown, message: widget.message);
  }

  @override
  void didUpdateWidget(ErrorMessage old) {
    super.didUpdateWidget(old);
    if (old.message != widget.message) {
      ProblemReporter.report(ProblemKind.shown, message: widget.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final message = widget.message;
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
