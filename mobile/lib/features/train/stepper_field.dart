import 'dart:async';

import 'package:flutter/services.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';

/// A number with large − and + buttons (FR-TRN-08): 44 px targets, press and
/// hold to repeat, and a tap on the number opens the number pad.
class StepperField extends StatelessWidget {
  const StepperField({
    super.key,
    required this.value,
    required this.unit,
    required this.onStep,
    required this.onTyped,
    required this.decreaseLabel,
    required this.increaseLabel,
    this.suggested = false,
    this.decimal = true,
    this.semanticsLabel,
    this.onTapValue,
  });

  /// What it shows: "78.2", "7".
  final String value;

  /// The line under it: "kg · as shown", "reps".
  final String unit;

  /// −1 or +1.
  final ValueChanged<int> onStep;

  /// A number typed on the pad.
  final ValueChanged<num> onTyped;

  final String decreaseLabel;
  final String increaseLabel;

  /// Shown lighter, as a suggestion not yet touched (FR-TRN-09).
  final bool suggested;
  final bool decimal;
  final String? semanticsLabel;

  /// What a tap on the number does instead of opening the number pad, which
  /// then opens on a long press: the plates, for a bar (FR-TRN-20).
  final VoidCallback? onTapValue;

  Future<void> _type(BuildContext context) async {
    final l10n = AppLocalizations.of(context);
    final controller = TextEditingController(text: value == '–' ? '' : value);
    final typed = await showDialog<num>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(semanticsLabel ?? unit),
        content: TextField(
          controller: controller,
          autofocus: true,
          keyboardType: TextInputType.numberWithOptions(decimal: decimal),
          inputFormatters: [
            FilteringTextInputFormatter.allow(
              RegExp(decimal ? r'[0-9.,]' : r'[0-9]'),
            ),
          ],
          onSubmitted: (text) => Navigator.of(context).pop(_parse(text)),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(_parse(controller.text)),
            child: Text(l10n.trainUseNumber),
          ),
        ],
      ),
    );
    controller.dispose();
    if (typed != null) onTyped(typed);
  }

  static num? _parse(String text) => num.tryParse(text.replaceAll(',', '.'));

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: BoxDecoration(
        color: TokenColors.surfaceInset,
        borderRadius: BorderRadius.circular(TokenLayout.minTouchTarget / 2),
      ),
      child: Row(
        children: [
          _RepeatButton(
            icon: LucideIcons.minus,
            label: decreaseLabel,
            onStep: () => onStep(-1),
          ),
          Expanded(
            child: Semantics(
              button: true,
              label: semanticsLabel,
              value: '$value $unit',
              hint: onTapValue == null
                  ? AppLocalizations.of(context).trainTapToType
                  : AppLocalizations.of(context).trainTapForPlates,
              excludeSemantics: true,
              child: InkWell(
                onTap: onTapValue ?? () => _type(context),
                onLongPress: onTapValue == null ? null : () => _type(context),
                borderRadius: BorderRadius.circular(TokenRadius.chip),
                child: Padding(
                  padding: const EdgeInsets.symmetric(vertical: 2),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      FittedBox(
                        fit: BoxFit.scaleDown,
                        child: Text(
                          value,
                          style: TokenText.displayM.copyWith(
                            fontWeight: FontWeight.w700,
                            height: 1.1,
                            color: suggested
                                ? TokenColors.textTarget
                                : TokenColors.textPrimary,
                          ),
                        ),
                      ),
                      Text(
                        unit,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TokenText.caption.copyWith(
                          fontSize: 10,
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
          _RepeatButton(
            icon: LucideIcons.plus,
            label: increaseLabel,
            onStep: () => onStep(1),
          ),
        ],
      ),
    );
  }
}

/// A 44 px round button that steps once on a tap and keeps stepping while held.
class _RepeatButton extends StatefulWidget {
  const _RepeatButton({
    required this.icon,
    required this.label,
    required this.onStep,
  });

  final IconData icon;
  final String label;
  final VoidCallback onStep;

  @override
  State<_RepeatButton> createState() => _RepeatButtonState();
}

class _RepeatButtonState extends State<_RepeatButton> {
  Timer? _repeat;

  void _stop() {
    _repeat?.cancel();
    _repeat = null;
  }

  @override
  void dispose() {
    _stop();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      label: widget.label,
      excludeSemantics: true,
      onTap: widget.onStep,
      child: GestureDetector(
        onTap: () {
          HapticFeedback.selectionClick();
          widget.onStep();
        },
        onLongPressStart: (_) {
          widget.onStep();
          _repeat = Timer.periodic(
            const Duration(milliseconds: 110),
            (_) => widget.onStep(),
          );
        },
        onLongPressEnd: (_) => _stop(),
        onLongPressCancel: _stop,
        child: Container(
          width: TokenLayout.minTouchTarget,
          height: TokenLayout.minTouchTarget,
          decoration: const BoxDecoration(
            color: TokenColors.surfaceTrack,
            shape: BoxShape.circle,
          ),
          child: Icon(widget.icon, size: 18, color: TokenColors.textPrimary),
        ),
      ),
    );
  }
}
