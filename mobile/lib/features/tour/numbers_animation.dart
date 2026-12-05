import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/section_label.dart';
import '../trends/body_energy_chart.dart';

/// Step 6, "Numbers you can trust": the body and energy chart draws itself,
/// then Show the working slides up over it (FR-ACC-08). It's the app's real
/// chart, fed sample data that's never anyone's own: the spec's worked
/// example (SPEC §5.3), 2,300 in, 700 active, trend weight down 1.2 kg.
///
/// With reduced motion on, it's the finished picture.
class NumbersAnimation extends StatefulWidget {
  const NumbersAnimation({super.key});

  @override
  State<NumbersAnimation> createState() => _NumbersAnimationState();
}

class _NumbersAnimationState extends State<NumbersAnimation>
    with SingleTickerProviderStateMixin {
  late final _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 4200),
  );

  static final ChartResponse _sample = _sampleChart();

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _controller.stop();
      _controller.value = 0.8;
    } else if (!_controller.isAnimating) {
      _controller.repeat();
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ExcludeSemantics(
      child: SizedBox(
        width: 320,
        height: 240,
        child: AnimatedBuilder(
          animation: _controller,
          builder: (context, child) {
            final t = _controller.value;
            // Draw 0–45%, show the working 50–60%, hold, fade out 92–100%.
            final reveal = Curves.easeOut.transform((t / 0.45).clamp(0, 1));
            final card = TokenMotion.ease.transform(
              ((t - 0.5) / 0.1).clamp(0, 1),
            );
            final fade = 1 - ((t - 0.92) / 0.08).clamp(0.0, 1.0);
            return Opacity(
              opacity: fade,
              child: Stack(
                children: [
                  ClipRect(
                    child: Align(
                      alignment: Alignment.centerLeft,
                      widthFactor: math.max(0.001, reveal),
                      child: child,
                    ),
                  ),
                  Positioned(
                    left: 24,
                    right: 24,
                    bottom: 0,
                    child: Opacity(
                      opacity: card,
                      child: Transform.translate(
                        offset: Offset(0, 24 * (1 - card)),
                        child: _WorkingCard(l10n: l10n),
                      ),
                    ),
                  ),
                ],
              ),
            );
          },
          child: SizedBox(
            width: 320,
            height: 200,
            child: BodyEnergyChart(
              chart: _sample,
              lines: const {ChartLine.weight, ChartLine.deficit, ChartLine.bmr},
              height: 200,
              semanticLabel: '',
              labels: ChartLabels(
                leftUnit: l10n.chartLeftUnit(l10n.trainKg),
                rightUnit: l10n.kcal,
                startBmr: l10n.startBmr,
              ),
            ),
          ),
        ),
      ),
    );
  }

  /// Six weeks of sample data: a steady loss of about 0.4 kg a week.
  static ChartResponse _sampleChart() {
    final start = DateTime(2026, 1, 5);
    final days = [
      for (var i = 0; i < 42; i++)
        {
          'date': _iso(start.add(Duration(days: i))),
          'status': 'CLOSED',
          'logged': true,
          'reconstructed': false,
          'weight': i % 2 == 0
              ? 96 - i * 0.057 + 0.35 * math.sin(i * 1.3)
              : null,
          'weightTrend': 96 - i * 0.057,
          'waist': null,
          'waistTrend': null,
          'balance': -440 + 260 * math.sin(i * 0.9),
          'balanceSmoothed': -440 + 40 * math.sin(i / 6),
          'bmr': 2200 - 160 * (1 - math.exp(-i / 10)),
          'bmrLowConfidence': false,
          'bmrLeaningOnPrior': false,
          'weightNewLow': false,
          'waistNewLow': false,
        },
    ];
    return ChartResponse.fromJson({
      'window': {
        'spec': 'all',
        'from': days.first['date'],
        'to': days.last['date'],
        'days': 42,
      },
      'days': days,
      'startBmr': 2200,
      'targets': <Object>[],
      'summary': <String, Object?>{},
      'coverage': {'intake': 1, 'weight': 0.5, 'waist': 0},
      'paramsHash': '',
      'params': <String, Object?>{},
    });
  }

  static String _iso(DateTime d) =>
      '${d.year}-${'${d.month}'.padLeft(2, '0')}-${'${d.day}'.padLeft(2, '0')}';
}

class _WorkingCard extends StatelessWidget {
  const _WorkingCard({required this.l10n});

  final AppLocalizations l10n;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.bgBase,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(color: TokenColors.borderGlass),
        boxShadow: const [TokenGlow.card],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          SectionLabel(l10n.workingTitle),
          const SizedBox(height: TokenSpace.s4),
          Text(
            '${l10n.estimatedBmrShort}  2,040 ${l10n.kcal}',
            style: TokenText.title,
          ),
          Text(
            '2,300 − 700 + 440 = 2,040',
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}
