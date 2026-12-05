import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'favourites.dart';

/// The type-or-talk bar (DESIGN.md §6, TypeOrTalkBar; §7.4 Log): the date
/// chip for back-dating and the favourites, then a 54 px pill to type in
/// with a 44 px gradient send button.
class Composer extends StatelessWidget {
  const Composer({
    super.key,
    required this.controller,
    this.dayLabel = '',
    this.backDated = false,
    this.onPickDay,
    required this.onSend,
    this.onFavourite,
    this.sending = false,
    this.mic,
    this.focusNode,
    this.onCamera,
    this.onGallery,
    this.attachments,
    this.canSendEmpty = false,
  });

  final TextEditingController controller;
  final FocusNode? focusNode;

  /// The day being logged to, in words: "Today", "Yesterday", "Thu 27 Nov".
  final String dayLabel;

  /// The day isn't today, so the chip stands out.
  final bool backDated;

  /// The date chip; without it, there's no chip.
  final VoidCallback? onPickDay;
  final ValueChanged<String> onSend;

  /// The favourites; without it, there are none.
  final ValueChanged<Favourite>? onFavourite;

  /// The coach is working on the last message.
  final bool sending;

  /// The voice button, shown in place of Send while nothing is typed.
  final Widget? mic;

  /// Take a photo, or pick some from the gallery (FR-FOOD-04, §7.4 Log).
  final VoidCallback? onCamera;
  final VoidCallback? onGallery;

  /// Shown above the pill, such as the photos about to be sent.
  final Widget? attachments;

  /// Send works with nothing typed, as with photos attached.
  final bool canSendEmpty;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return DecoratedBox(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [TokenColors.bgDeep.withAlpha(0), TokenColors.bgDeep],
          stops: [0, 0.35],
        ),
      ),
      child: Padding(
        padding: const EdgeInsets.only(
          top: TokenSpace.s8,
          bottom: TokenSpace.s10,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (onPickDay != null || onFavourite != null) ...[
              Row(
                children: [
                  const SizedBox(width: TokenLayout.screenPaddingX),
                  if (onPickDay case final onPickDay?)
                    _DayChip(
                      label: dayLabel,
                      highlighted: backDated,
                      semanticLabel: l10n.logDayChipSemantics(dayLabel),
                      onTap: onPickDay,
                    ),
                  if (onCamera case final onCamera?)
                    IconButton(
                      tooltip: l10n.logTakePhoto,
                      icon: const Icon(LucideIcons.camera),
                      onPressed: sending ? null : onCamera,
                    ),
                  if (onGallery case final onGallery?)
                    IconButton(
                      tooltip: l10n.logPickPhotos,
                      icon: const Icon(LucideIcons.image),
                      onPressed: sending ? null : onGallery,
                    ),
                  if (onFavourite case final onFavourite?)
                    Expanded(child: FavouritesRow(onTap: onFavourite))
                  else
                    const Spacer(),
                ],
              ),
              const SizedBox(height: TokenSpace.s8),
            ],
            ?attachments,
            Padding(
              padding: const EdgeInsets.symmetric(
                horizontal: TokenLayout.screenPaddingX,
              ),
              child: _InputPill(
                controller: controller,
                focusNode: focusNode,
                onSend: onSend,
                sending: sending,
                mic: canSendEmpty ? null : mic,
                canSendEmpty: canSendEmpty,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _DayChip extends StatelessWidget {
  const _DayChip({
    required this.label,
    required this.highlighted,
    required this.semanticLabel,
    required this.onTap,
  });

  final String label;
  final bool highlighted;
  final String semanticLabel;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final color = highlighted
        ? TokenColors.accentLight
        : TokenColors.textPrimary;
    return Semantics(
      button: true,
      label: semanticLabel,
      excludeSemantics: true,
      child: Material(
        type: MaterialType.transparency,
        child: InkWell(
          onTap: onTap,
          customBorder: const StadiumBorder(),
          child: Container(
            height: TokenLayout.minTouchTarget,
            padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s12),
            decoration: ShapeDecoration(
              color: TokenColors.surfacePill,
              shape: StadiumBorder(
                side: BorderSide(
                  color: highlighted
                      ? TokenColors.accentLight
                      : TokenColors.borderGlass,
                ),
              ),
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(LucideIcons.calendarDays, size: 16, color: color),
                const SizedBox(width: TokenSpace.s8),
                Text(label, style: TokenText.bodyS.copyWith(color: color)),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _InputPill extends StatelessWidget {
  const _InputPill({
    required this.controller,
    required this.focusNode,
    required this.onSend,
    required this.sending,
    required this.mic,
    this.canSendEmpty = false,
  });

  final TextEditingController controller;
  final FocusNode? focusNode;
  final ValueChanged<String> onSend;
  final bool sending;
  final Widget? mic;
  final bool canSendEmpty;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      constraints: const BoxConstraints(minHeight: 54),
      padding: const EdgeInsets.only(left: TokenSpace.s18, right: 5),
      decoration: ShapeDecoration(
        color: TokenColors.surfacePill,
        shape: const StadiumBorder(
          side: BorderSide(color: TokenColors.borderGlass),
        ),
      ),
      child: Row(
        children: [
          Expanded(
            child: TextField(
              controller: controller,
              focusNode: focusNode,
              minLines: 1,
              maxLines: 5,
              maxLength: 8000,
              textCapitalization: TextCapitalization.sentences,
              textInputAction: TextInputAction.send,
              onSubmitted: onSend,
              style: TokenText.body,
              decoration: InputDecoration(
                hintText: l10n.logComposerHint,
                border: InputBorder.none,
                enabledBorder: InputBorder.none,
                focusedBorder: InputBorder.none,
                filled: false,
                counterText: '',
                isCollapsed: true,
                contentPadding: const EdgeInsets.symmetric(
                  vertical: TokenSpace.s14,
                ),
              ),
            ),
          ),
          const SizedBox(width: TokenSpace.s8),
          ValueListenableBuilder(
            valueListenable: controller,
            builder: (context, value, _) {
              final empty = value.text.trim().isEmpty && !canSendEmpty;
              if (empty && mic != null) return mic!;
              return RoundGradientButton(
                icon: LucideIcons.sendHorizontal,
                tooltip: l10n.logSend,
                onPressed: empty || sending
                    ? null
                    : () => onSend(controller.text),
              );
            },
          ),
        ],
      ),
    );
  }
}

/// A 44 px round button filled with the brand gradient, with `glow.action`
/// (DESIGN.md §3): Send, or the mic.
class RoundGradientButton extends StatelessWidget {
  const RoundGradientButton({
    super.key,
    required this.icon,
    required this.tooltip,
    required this.onPressed,
    this.size = TokenLayout.minTouchTarget,
    this.onHoldStart,
    this.onHoldEnd,
  });

  final IconData icon;
  final String tooltip;
  final VoidCallback? onPressed;
  final double size;

  /// Pressing and holding, as for hold to talk. With these set, a long press
  /// no longer shows the tooltip.
  final VoidCallback? onHoldStart;
  final VoidCallback? onHoldEnd;

  @override
  Widget build(BuildContext context) {
    final enabled = onPressed != null;
    final holdable = onHoldStart != null || onHoldEnd != null;
    return Tooltip(
      message: tooltip,
      triggerMode: holdable ? TooltipTriggerMode.manual : null,
      child: Semantics(
        button: true,
        enabled: enabled,
        label: tooltip,
        excludeSemantics: true,
        child: AnimatedOpacity(
          opacity: enabled ? 1 : 0.4,
          duration: TokenMotion.fast,
          child: DecoratedBox(
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              gradient: TokenGradients.brand,
              boxShadow: enabled ? const [TokenGlow.action] : null,
            ),
            child: Material(
              type: MaterialType.transparency,
              child: InkWell(
                customBorder: const CircleBorder(),
                onTap: onPressed,
                child: GestureDetector(
                  onLongPressStart: holdable
                      ? (_) => onHoldStart?.call()
                      : null,
                  onLongPressEnd: holdable ? (_) => onHoldEnd?.call() : null,
                  child: SizedBox.square(
                    dimension: size,
                    child: Icon(
                      icon,
                      size: size * 0.45,
                      color: TokenColors.textOnGradient,
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
