import 'package:flutter/widgets.dart';

import '../theme/tokens.g.dart';

/// A small muted capitals label, such as COACH or LISTENING (`type.label`).
class SectionLabel extends StatelessWidget {
  const SectionLabel(
    this.text, {
    super.key,
    this.color = TokenColors.textMuted,
  });

  final String text;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Text(
      TokenText.labelUppercase ? text.toUpperCase() : text,
      style: TokenText.label.copyWith(color: color),
    );
  }
}
