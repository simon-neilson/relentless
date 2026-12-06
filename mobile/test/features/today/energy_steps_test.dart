import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/today/energy_steps.dart';

/// The steps to the balance run the cases the web runs too
/// (`testdata/energy_steps.json`), so the two can't drift apart.
void main() {
  final cases =
      (jsonDecode(File('../testdata/energy_steps.json').readAsStringSync())
              as Map<String, dynamic>)['cases']
          as List<dynamic>;

  for (final c in cases.cast<Map<String, dynamic>>()) {
    test(c['name'] as String, () {
      final input = c['in'] as Map<String, dynamic>;
      final parts = input['parts'] as Map<String, dynamic>?;
      final steps = EnergySteps.of(
        eaten: input['eaten'] as num?,
        resting: input['resting'] as num?,
        active: input['active'] as num?,
        parts: parts == null
            ? null
            : (
                steps: parts['steps'] as num,
                workouts: parts['workouts'] as num,
                other: parts['other'] as num,
              ),
        balance: input['balance'] as num?,
        target: input['target'] as num?,
      );
      final want = c['out'] as Map<String, dynamic>;
      expect(
        [
          for (final r in steps.rows)
            {'kind': r.kind.name, 'kcal': r.kcal, 'from': r.from, 'to': r.to},
        ],
        [
          for (final r in (want['rows'] as List).cast<Map<String, dynamic>>())
            {
              'kind': r['kind'],
              'kcal': (r['kcal'] as num).toDouble(),
              'from': closeTo((r['from'] as num).toDouble(), 1e-9),
              'to': closeTo((r['to'] as num).toDouble(), 1e-9),
            },
        ],
      );
      expect(steps.deficit, (want['deficit'] as num?)?.toDouble());
      expect(steps.target, (want['target'] as num?)?.toDouble());
      expect(steps.low, (want['low'] as num).toDouble());
      expect(steps.high, (want['high'] as num).toDouble());
    });
  }
}
