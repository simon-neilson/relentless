import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import 'rest_timer.dart';
import 'train_format.dart';

/// The rest countdown as a pill: a gradient ring with the time left
/// (FR-TRN-10). Tapping it opens −15 s, +15 s and skip.
class RestPill extends ConsumerWidget {
  const RestPill({super.key, this.compact = false});

  /// In the live session's dock, without the controls.
  final bool compact;

  Future<void> _controls(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final timer = ref.read(restTimerProvider.notifier);
    await showAppSheet<void>(
      context: context,
      backgroundColor: TokenColors.bgBase,
      builder: (context) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(TokenSpace.s20),
          child: Consumer(
            builder: (context, ref, _) {
              final rest = ref.watch(restTimerProvider);
              return Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    TrainFormat.clock(rest?.remaining ?? Duration.zero),
                    style: TokenText.displayXL,
                  ),
                  const SizedBox(height: TokenSpace.s16),
                  Row(
                    children: [
                      Expanded(
                        child: OutlinedButton(
                          onPressed: () => timer.adjust(-15),
                          child: Text(l10n.trainRestMinus15),
                        ),
                      ),
                      const SizedBox(width: TokenSpace.s12),
                      Expanded(
                        child: OutlinedButton(
                          onPressed: () => timer.adjust(15),
                          child: Text(l10n.trainRestPlus15),
                        ),
                      ),
                      const SizedBox(width: TokenSpace.s12),
                      Expanded(
                        child: OutlinedButton(
                          onPressed: () {
                            timer.dismiss();
                            Navigator.of(context).pop();
                          },
                          child: Text(l10n.trainRestSkip),
                        ),
                      ),
                    ],
                  ),
                ],
              );
            },
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final rest = ref.watch(restTimerProvider);
    if (rest == null || rest.done) return const SizedBox.shrink();
    return Semantics(
      button: true,
      label: l10n.trainRestSemantics(TrainFormat.clock(rest.remaining)),
      excludeSemantics: true,
      child: GestureDetector(
        onTap: () => _controls(context, ref),
        child: Container(
          height: 60,
          padding: const EdgeInsets.fromLTRB(8, 0, 12, 0),
          decoration: BoxDecoration(
            color: const Color(0xEB0C1634),
            borderRadius: BorderRadius.circular(30),
            border: Border.all(color: const Color(0x597FB2FF)),
            boxShadow: const [
              BoxShadow(color: Color(0x4D4078FF), blurRadius: 24),
            ],
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              SizedBox.square(
                dimension: 40,
                child: CustomPaint(painter: RestRingPainter(rest.fraction)),
              ),
              const SizedBox(width: TokenSpace.s8),
              Column(
                mainAxisAlignment: MainAxisAlignment.center,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    l10n.trainRestLabel.toUpperCase(),
                    style: TokenText.label.copyWith(
                      fontSize: 10.5,
                      color: TokenColors.textMuted,
                    ),
                  ),
                  Text(
                    TrainFormat.clock(rest.remaining),
                    style: TokenText.displayM.copyWith(
                      fontSize: 19,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ],
              ),
              if (!compact) ...[
                const SizedBox(width: TokenSpace.s8),
                const Icon(LucideIcons.chevronUp, size: 18),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

/// The ring: what's left of the rest, in the brand gradient over the track.
class RestRingPainter extends CustomPainter {
  RestRingPainter(this.fraction, {this.stroke = 4});

  final double fraction;
  final double stroke;

  @override
  void paint(Canvas canvas, Size size) {
    final rect = Offset.zero & size;
    final ring = rect.deflate(stroke / 2 + 2);
    canvas.drawArc(
      ring,
      0,
      math.pi * 2,
      false,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = stroke
        ..color = const Color(0x1AFFFFFF),
    );
    if (fraction <= 0) return;
    canvas.drawArc(
      ring,
      -math.pi / 2,
      math.pi * 2 * fraction,
      false,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = stroke
        ..strokeCap = StrokeCap.round
        ..shader = const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: TokenGradients.brandColors,
          stops: TokenGradients.brandStops,
        ).createShader(rect),
    );
  }

  @override
  bool shouldRepaint(RestRingPainter old) =>
      old.fraction != fraction || old.stroke != stroke;
}

/// The pill floating over every tab while resting (FR-TRN-10).
class FloatingRestPill extends ConsumerWidget {
  const FloatingRestPill({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final rest = ref.watch(restTimerProvider);
    if (rest == null || rest.done) return const SizedBox.shrink();
    return const Positioned(
      right: TokenSpace.s16,
      bottom: TokenSpace.s16,
      child: SafeArea(child: RestPill()),
    );
  }
}
