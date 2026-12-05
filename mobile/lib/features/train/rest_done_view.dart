import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/gradient_button.dart';
import 'rest_timer.dart';

/// "Rest over" (FR-TRN-10): the screen's edge flares twice, with the buzz,
/// and the next set's target zooms in large, with last week's to beat, and
/// +30 s or start it. With reduced motion, it shows still.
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
  // Played once as it shows: the zoom, then two flares of the edge.
  late final _arrive = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1100),
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _arrive.value = 1;
    } else if (_arrive.value == 0 && !_arrive.isAnimating) {
      unawaited(_arrive.forward());
    }
  }

  @override
  void dispose() {
    _arrive.dispose();
    super.dispose();
  }

  /// The edge's flare at [t], 0 to 1: two quick pulses.
  static double _flare(double t) {
    for (final start in const [0.0, 0.4]) {
      final x = (t - start) / 0.4;
      if (x >= 0 && x < 1) return x < 0.25 ? x / 0.25 : (1 - x) / 0.75;
    }
    return 0;
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rest = ref.watch(restTimerProvider);
    if (rest == null || !rest.done) return const SizedBox.shrink();
    final timer = ref.read(restTimerProvider.notifier);
    final setNo = rest.nextSetNo;
    final big = rest.nextLabel == null
        ? l10n.trainRestOver
        : rest.nextFigures ??
              (setNo == null
                  ? l10n.trainSetLabel(rest.nextLabel!)
                  : l10n.trainSetLabel('$setNo'));

    return SizedBox.expand(
      child: Semantics(
        liveRegion: true,
        label: l10n.trainRestDoneSemantics,
        child: Container(
          decoration: const BoxDecoration(gradient: TokenGradients.screen),
          child: AnimatedBuilder(
            animation: _arrive,
            builder: (context, child) {
              final flare = _flare(_arrive.value);
              return DecoratedBox(
                position: DecorationPosition.foreground,
                decoration: BoxDecoration(
                  border: flare == 0
                      ? null
                      : Border.all(
                          color: TokenColors.accentLight.withValues(
                            alpha: 0.4 + 0.6 * flare,
                          ),
                          width: 14 * flare,
                        ),
                ),
                child: child,
              );
            },
            child: SafeArea(
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: TokenLayout.screenPaddingX,
                ),
                child: Column(
                  children: [
                    const Spacer(),
                    ScaleTransition(
                      scale: Tween<double>(begin: 1.5, end: 1).animate(
                        CurvedAnimation(
                          parent: _arrive,
                          curve: const Interval(
                            0,
                            0.4,
                            curve: Curves.easeOutBack,
                          ),
                        ),
                      ),
                      child: Column(
                        children: [
                          Text(
                            setNo == null
                                ? rest.exerciseName
                                : l10n.trainRestOverSet(
                                    rest.exerciseName,
                                    setNo,
                                  ),
                            textAlign: TextAlign.center,
                            style: TokenText.bodyS.copyWith(
                              color: TokenColors.textMuted,
                            ),
                          ),
                          const SizedBox(height: TokenSpace.s8),
                          FittedBox(
                            fit: BoxFit.scaleDown,
                            child: Text(
                              big,
                              maxLines: 1,
                              style: TokenText.displayHero.copyWith(
                                fontSize: 88,
                                color: TokenColors.textTarget,
                              ),
                            ),
                          ),
                          const SizedBox(height: TokenSpace.s8),
                          Text(
                            l10n.trainRestOver.toUpperCase(),
                            style: TokenText.label.copyWith(
                              color: TokenColors.accentLight,
                              fontSize: 15,
                            ),
                          ),
                          if (widget.lastWeek != null &&
                              rest.nextLabel != null) ...[
                            const SizedBox(height: TokenSpace.s16),
                            Text(
                              l10n.trainBeatIt(widget.lastWeek!),
                              style: TokenText.bodyS.copyWith(
                                color: TokenColors.textMuted,
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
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
            ),
          ),
        ),
      ),
    );
  }
}
