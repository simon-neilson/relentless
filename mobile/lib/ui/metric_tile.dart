import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// A small glass tile (DESIGN.md §6): label, value and a muted note, such as
/// the trend, the source or the sync time.
class MetricTile extends StatelessWidget {
  const MetricTile({
    super.key,
    required this.label,
    required this.value,
    this.unit,
    this.note,
    this.footer,
    this.badge,
    this.onTap,
    this.onLongPress,
  });

  final String label;
  final String value;
  final String? unit;
  final String? note;

  /// Shown under the value in place of [note], such as your normal
  /// (`NormalBand`, SPEC FR-TRD-13).
  final Widget? footer;

  /// Shown beside the label, such as the (!) on a figure that's late or
  /// looks wrong (SPEC FR-MET-04).
  final Widget? badge;

  /// Opens Show the working or the metric's chart.
  final VoidCallback? onTap;

  /// A second thing the tile offers, such as refreshing steps.
  final VoidCallback? onLongPress;

  @override
  Widget build(BuildContext context) {
    const radius = BorderRadius.all(Radius.circular(TokenRadius.tile));
    return Semantics(
      button: onTap != null,
      child: Material(
        color: TokenColors.surfaceGlass,
        shape: const RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(
            color: TokenColors.borderGlass,
            width: TokenColors.borderGlassWidth,
          ),
        ),
        child: InkWell(
          onTap: onTap,
          onLongPress: onLongPress,
          borderRadius: radius,
          child: Padding(
            padding: const EdgeInsets.all(TokenSpace.s12),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        label,
                        style: TokenText.caption.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ),
                    if (badge != null) ...[
                      const SizedBox(width: TokenSpace.s4),
                      badge!,
                    ],
                  ],
                ),
                const SizedBox(height: TokenSpace.s4),
                FittedBox(
                  fit: BoxFit.scaleDown,
                  alignment: Alignment.centerLeft,
                  child: Text.rich(
                    TextSpan(
                      text: value,
                      children: [
                        if (unit != null)
                          TextSpan(
                            text: ' $unit',
                            style: TokenText.caption.copyWith(
                              color: TokenColors.textMuted,
                            ),
                          ),
                      ],
                    ),
                    style: TokenText.displayM,
                  ),
                ),
                if (footer != null) ...[
                  const SizedBox(height: TokenSpace.s8),
                  footer!,
                ] else if (note != null) ...[
                  const SizedBox(height: TokenSpace.s4),
                  Text(
                    note!,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}
