import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// A muted label, then a Display M value with a muted unit (DESIGN.md §6).
/// With [onTap], a dotted underline and an info icon say it shows its working.
class StatLine extends StatelessWidget {
  const StatLine({
    super.key,
    required this.label,
    required this.value,
    this.unit,
    this.onTap,
    this.note,
    this.warning = false,
  });

  final String label;
  final String value;
  final String? unit;

  /// Opens Show the working.
  final VoidCallback? onTap;

  /// A short line under the value, such as "Low confidence".
  final String? note;

  /// Shows [note] as a warning, with an icon, so colour isn't the only signal.
  final bool warning;

  @override
  Widget build(BuildContext context) {
    final labelStyle = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final labelRow = Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Flexible(
          child: Text(
            label,
            style: onTap == null
                ? labelStyle
                : labelStyle.copyWith(
                    decoration: TextDecoration.underline,
                    decorationStyle: TextDecorationStyle.dotted,
                    decorationColor: TokenColors.textMuted,
                  ),
          ),
        ),
        if (onTap != null) ...[
          const SizedBox(width: TokenSpace.s4),
          const Icon(LucideIcons.info, size: 12, color: TokenColors.textMuted),
        ],
      ],
    );
    final content = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        labelRow,
        const SizedBox(height: 2),
        Text.rich(
          TextSpan(
            text: value,
            children: [
              if (unit != null)
                TextSpan(
                  text: ' $unit',
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                    fontWeight: FontWeight.w500,
                  ),
                ),
            ],
          ),
          style: TokenText.displayM,
        ),
        if (note != null)
          Padding(
            padding: const EdgeInsets.only(top: 2),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                if (warning) ...[
                  const Icon(
                    LucideIcons.triangleAlert,
                    size: 12,
                    color: TokenColors.statusWarning,
                  ),
                  const SizedBox(width: TokenSpace.s4),
                ],
                Flexible(
                  child: Text(
                    note!,
                    style: TokenText.caption.copyWith(
                      color: warning
                          ? TokenColors.statusWarning
                          : TokenColors.textMuted,
                    ),
                  ),
                ),
              ],
            ),
          ),
      ],
    );
    if (onTap == null) return content;
    return Semantics(
      button: true,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        child: ConstrainedBox(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
          ),
          child: content,
        ),
      ),
    );
  }
}
