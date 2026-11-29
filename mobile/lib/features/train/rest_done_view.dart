import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/gradient_button.dart';
import '../../ui/gradient_text.dart';
import 'rest_pill.dart';
import 'rest_timer.dart';

/// "Rest done · Go" (FR-TRN-10): a gradient pulse across the screen, the next
/// set to beat, and +30 s or start it. With reduced motion, no pulse.
class RestDoneOverlay extends ConsumerWidget {
  const RestDoneOverlay({super.key, this.lastWeek});

  /// Last week's same set, "78.2 × 6", to beat.
  final String? lastWeek;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final rest = ref.watch(restTimerProvider);
    if (rest == null || !rest.done) return const SizedBox.shrink();
    // Only built while showing, so its pulse never runs in the background.
    return Positioned.fill(child: _RestDone(lastWeek: lastWeek));
  }
}

class _RestDone extends ConsumerStatefulWidget {
  const _RestDone({this.lastWeek});

  final String? lastWeek;

  @override
  ConsumerState<_RestDone> createState() => _RestDoneState();
}

class _RestDoneState extends ConsumerState<_RestDone>
    with SingleTickerProviderStateMixin {
  late final _pulse = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1400),
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _pulse.stop();
    } else if (!_pulse.isAnimating) {
      _pulse.repeat();
    }
  }

  @override
  void dispose() {
    _pulse.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rest = ref.watch(restTimerProvider);
    if (rest == null || !rest.done) return const SizedBox.shrink();
    final timer = ref.read(restTimerProvider.notifier);
    final reduced = MediaQuery.disableAnimationsOf(context);

    return SizedBox.expand(
      child: Semantics(
        liveRegion: true,
        label: l10n.trainRestDoneSemantics,
        child: Container(
          decoration: const BoxDecoration(gradient: TokenGradients.screen),
          child: SafeArea(
            child: Stack(
              alignment: Alignment.center,
              children: [
                if (!reduced)
                  AnimatedBuilder(
                    animation: _pulse,
                    builder: (context, _) {
                      final t = Curves.easeOut.transform(_pulse.value);
                      return Opacity(
                        opacity: (1 - t) * 0.8,
                        child: Transform.scale(
                          scale: 0.85 + t * 0.4,
                          child: Container(
                            width: 260,
                            height: 260,
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              border: Border.all(
                                color: const Color(0xB3C8DEFF),
                                width: 3,
                              ),
                            ),
                          ),
                        ),
                      );
                    },
                  ),
                Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: TokenLayout.screenPaddingX,
                  ),
                  child: Column(
                    children: [
                      const SizedBox(height: TokenSpace.s28),
                      Text(
                        rest.exerciseName,
                        textAlign: TextAlign.center,
                        style: TokenText.bodyS.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                      const Spacer(),
                      SizedBox.square(
                        dimension: 220,
                        child: CustomPaint(
                          painter: RestRingPainter(1, stroke: 14),
                          child: Center(
                            child: Column(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                Text(
                                  l10n.trainRestDone.toUpperCase(),
                                  style: TokenText.label.copyWith(
                                    color: TokenColors.textMuted,
                                  ),
                                ),
                                GradientText(
                                  l10n.trainRestGo,
                                  style: TokenText.displayXL.copyWith(
                                    fontSize: 44,
                                  ),
                                ),
                                Text(
                                  l10n.trainRestComplete(rest.total.inSeconds),
                                  style: TokenText.bodyS.copyWith(
                                    color: TokenColors.textMuted,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: TokenSpace.s28),
                      if (rest.nextLabel != null) ...[
                        Text(
                          l10n.trainNextUp,
                          style: TokenText.bodyS.copyWith(
                            color: TokenColors.textMuted,
                          ),
                        ),
                        const SizedBox(height: TokenSpace.s4),
                        Text(
                          l10n.trainSetLabel(rest.nextLabel!),
                          textAlign: TextAlign.center,
                          style: TokenText.displayM.copyWith(fontSize: 24),
                        ),
                        if (widget.lastWeek != null) ...[
                          const SizedBox(height: TokenSpace.s4),
                          Text(
                            l10n.trainBeatIt(widget.lastWeek!),
                            style: TokenText.bodyS.copyWith(
                              color: TokenColors.textMuted,
                            ),
                          ),
                        ],
                      ],
                      const Spacer(),
                      Row(
                        children: [
                          SizedBox(
                            height: 52,
                            child: OutlinedButton(
                              onPressed: () => timer.adjust(30),
                              child: Text(l10n.trainRestPlus30),
                            ),
                          ),
                          const SizedBox(width: TokenSpace.s10),
                          Expanded(
                            child: GradientButton(
                              label: rest.nextLabel == null
                                  ? l10n.trainBackToSession
                                  : l10n.trainStartNextSet,
                              onPressed: timer.dismiss,
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: TokenSpace.s24),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
