part of 'live_exercise_card.dart';

// Small controls on the card: rest after, pill buttons and the tick.

/// The rest after the current set, ±15 s (FR-TRN-27), with its Rest tick
/// (FR-TRN-10): off, no timer runs after the set, and the length is kept
/// for when it's back on.
class _RestAfter extends ConsumerWidget {
  const _RestAfter({required this.seconds, required this.off});

  final int seconds;
  final bool off;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final time = TrainFormat.clock(Duration(seconds: seconds));
    return Row(
      children: [
        Expanded(
          child: MergeSemantics(
            child: InkWell(
              key: const ValueKey('trainRestTick'),
              borderRadius: BorderRadius.circular(TokenRadius.chip),
              onTap: () => controller.setRestOff(!off),
              child: Row(
                children: [
                  Checkbox(
                    value: !off,
                    visualDensity: VisualDensity.compact,
                    onChanged: (on) => controller.setRestOff(on != true),
                  ),
                  Flexible(
                    child: Text(
                      l10n.trainRestAfterSet,
                      style: TokenText.caption.copyWith(
                        fontSize: 12,
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
        IconButton(
          tooltip: l10n.trainLessRest,
          icon: const Icon(LucideIcons.minus, size: 16),
          onPressed: off || seconds <= 0 ? null : () => controller.stepRest(-1),
        ),
        Semantics(
          label: '${l10n.trainRestAfterSet} $time',
          excludeSemantics: true,
          child: Text(
            time,
            style: TokenText.bodyS.copyWith(
              fontSize: 14,
              fontWeight: FontWeight.w600,
              color: off ? TokenColors.textMuted : null,
            ),
          ),
        ),
        IconButton(
          tooltip: l10n.trainMoreRest,
          icon: const Icon(LucideIcons.plus, size: 16),
          onPressed: off || seconds >= LiveSessionController.maxRest
              ? null
              : () => controller.stepRest(1),
        ),
      ],
    );
  }
}

class _PillButton extends StatelessWidget {
  const _PillButton({
    super.key,
    required this.icon,
    required this.label,
    required this.onTap,
    this.trailing = false,
  });

  final IconData icon;
  final String label;
  final VoidCallback? onTap;
  final bool trailing;

  @override
  Widget build(BuildContext context) {
    final children = [
      Icon(icon, size: 14),
      const SizedBox(width: 4),
      Text(
        label,
        style: TokenText.bodyS.copyWith(
          fontSize: 13,
          fontWeight: FontWeight.w600,
        ),
      ),
    ];
    return Opacity(
      opacity: onTap == null ? 0.4 : 1,
      child: Material(
        color: TokenColors.surfaceInset,
        shape: const StadiumBorder(),
        child: InkWell(
          customBorder: const StadiumBorder(),
          onTap: onTap,
          child: Container(
            height: TokenLayout.minTouchTarget,
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: trailing ? children.reversed.toList() : children,
            ),
          ),
        ),
      ),
    );
  }
}

/// The tick at the end of a set row (FR-TRN-08): filled once the set is
/// logged; on a set still to do, one tap logs it as shown. Rows that can't
/// be logged that way keep the space, so the columns line up.
class _Tick extends StatelessWidget {
  const _Tick({required this.done, required this.label, required this.onTap});

  final bool done;
  final String label;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    const size = 30.0;
    if (!done && onTap == null) {
      return const SizedBox(width: LiveExerciseCard._tickWidth);
    }
    final circle = Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        color: done ? TokenColors.accentLight : null,
        border: done
            ? null
            : Border.all(
                color: TokenColors.accentLight.withValues(alpha: 0.55),
                width: 2,
              ),
      ),
      child: Icon(
        LucideIcons.check,
        size: 16,
        color: done ? TokenColors.textOnGradient : TokenColors.accentLight,
      ),
    );
    if (done) {
      return ExcludeSemantics(
        child: SizedBox(
          width: LiveExerciseCard._tickWidth,
          child: Center(child: circle),
        ),
      );
    }
    return Semantics(
      button: true,
      label: label,
      excludeSemantics: true,
      child: InkResponse(
        key: const ValueKey('trainTickSet'),
        onTap: onTap,
        radius: LiveExerciseCard._tickWidth / 2,
        child: SizedBox(
          width: LiveExerciseCard._tickWidth,
          height: TokenLayout.minTouchTarget,
          child: Center(child: circle),
        ),
      ),
    );
  }
}
