import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/trends/metric_screen.dart';

/// Lowest and Highest under a metric's chart (FR-TRD-04), with made-up figures.
void main() {
  test('they are the highest and lowest bars, not the smoothed trend', () {
    const trend = TrendResponse(
      available: false,
      confidence: FigureConfidence(
        note: '',
        noun: '',
        readings: 0,
        tier: FigureConfidenceTier.none,
      ),
      coverage: 0,
      daysUsed: 0,
      label: '',
      metric: '',
      paramsHash: '',
      provenanceMix: Mix(estimated: 0, precise: 0, reconstructed: 0),
      window: WindowView(days: 0, from: '', spec: '', to: ''),
      lowest: -812,
      highest: 624,
      series: [
        TrendPoint(
          newHigh: false,
          newLow: false,
          date: '2026-11-29',
          value: -350,
          trend: -100,
        ),
        TrendPoint(
          newHigh: false,
          newLow: false,
          date: '2026-11-30',
          value: -900,
          trend: -812,
        ),
        TrendPoint(
          newHigh: false,
          newLow: false,
          date: '2026-12-01',
          trend: -700,
        ),
        TrendPoint(
          newLow: false,
          date: '2026-12-05',
          value: 2400,
          trend: 624,
          newHigh: true,
        ),
      ],
    );

    expect(lowestAndHighest(trend), (lowest: -900.0, highest: 2400.0));
  });

  test("with no day's figure in the window, they are the trend's", () {
    const trend = TrendResponse(
      available: false,
      confidence: FigureConfidence(
        note: '',
        noun: '',
        readings: 0,
        tier: FigureConfidenceTier.none,
      ),
      coverage: 0,
      daysUsed: 0,
      label: '',
      metric: '',
      paramsHash: '',
      provenanceMix: Mix(estimated: 0, precise: 0, reconstructed: 0),
      window: WindowView(days: 0, from: '', spec: '', to: ''),
      lowest: 88,
      highest: 90,
      series: [
        TrendPoint(
          newHigh: false,
          newLow: false,
          date: '2026-12-01',
          trend: 89,
        ),
      ],
    );

    expect(lowestAndHighest(trend), (lowest: 88.0, highest: 90.0));
  });
}
