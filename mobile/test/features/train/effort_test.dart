import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/train/effort.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

void main() {
  final l10n = AppLocalizationsEn();

  test('RPE and reps in reserve are one measure, stored as RPE', () {
    expect(EffortScale.rir.toRpe(2), 8);
    expect(EffortScale.rir.toRpe(0), 10);
    expect(EffortScale.rir.fromRpe(7.5), 2.5);
    expect(EffortScale.rpe.toRpe(8.5), 8.5);
    expect(EffortScale.parse('rir'), EffortScale.rir);
    expect(EffortScale.parse(null), EffortScale.rpe);
  });

  test('effort reads after the figures, the way it was chosen', () {
    expect(Effort.label(l10n, EffortScale.rpe, 8), '@ 8');
    expect(Effort.label(l10n, EffortScale.rpe, 7.5), '@ 7.5');
    expect(Effort.label(l10n, EffortScale.rir, 8), '2 RIR');
    expect(Effort.label(l10n, EffortScale.rir, null), isNull);
    expect(
      Effort.withFigures(l10n, EffortScale.rpe, '100 × 8', 9),
      '100 × 8 · @ 9',
    );
    expect(
      Effort.withFigures(l10n, EffortScale.rpe, '100 × 8', null),
      '100 × 8',
    );
  });
}
