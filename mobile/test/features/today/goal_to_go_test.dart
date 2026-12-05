import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/today/goals_card.dart';
import 'package:relentless/l10n/app_localizations.dart';

/// A goal whose day or week is still open says how much is left, not just
/// "To go". Made-up figures.
void main() {
  final l10n = lookupAppLocalizations(const Locale('en'));

  GoalProgress goal({
    String status = 'TO_GO',
    num? target = 4,
    num? value = 3,
    String unit = 'sessions',
  }) => GoalProgress.fromJson(
    apiJson(
      'GoalProgress',
      apiJson('GoalProgress', {
        'id': 'g1',
        'kind': 'MEASURED',
        'status': status,
        'target': ?target,
        'value': ?value,
        'unit': unit,
      }),
    ),
  );

  test('counts say the number alone, measures keep their unit', () {
    expect(goalProgressLabel(l10n, goal()), '1 to go');
    expect(
      goalProgressLabel(l10n, goal(target: 160, value: 119, unit: 'g')),
      '41 g to go',
    );
    expect(goalProgressLabel(l10n, goal(value: null)), '4 to go');
  });

  test('falls back to the word with nothing to count', () {
    expect(goalProgressLabel(l10n, goal(target: null)), 'To go');
    expect(goalProgressLabel(l10n, goal(status: 'ON_TRACK')), 'On track');
  });
}
