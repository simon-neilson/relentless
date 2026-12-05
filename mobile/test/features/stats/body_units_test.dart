import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/log/entry_view.dart';
import 'package:relentless/features/stats/body_units.dart';
import 'package:relentless/features/trends/trends_data.dart';
import 'package:relentless/features/train/weight_units.dart';

/// Body figures in the body-weight unit (FR-MEAS-02, D63). Made-up figures.
void main() {
  group('BodyUnits', () {
    test('a figure in kg shows in lb where body weight is in lb', () {
      expect(
        BodyUnits.value(45.359237, 'kg', WeightUnit.lb),
        closeTo(100, 1e-9),
      );
      expect(BodyUnits.unit('kg', WeightUnit.lb), 'lb');
      // Anything else, or kg for kg, stays as it is.
      expect(BodyUnits.value(90, 'cm', WeightUnit.lb), 90);
      expect(BodyUnits.unit('cm', WeightUnit.lb), 'cm');
      expect(BodyUnits.value(80, 'kg', WeightUnit.kg), 80);
      expect(BodyUnits.value(null, 'kg', WeightUnit.lb), isNull);
    });

    test('converts the named fields, lists and objects of a response', () {
      final out = BodyUnits.convert(
        {
          'unit': 'kg',
          'latest': 45.359237,
          'coverage': 0.5,
          'series': [
            {'value': 90.718474, 'date': '2026-11-01'},
          ],
          'summary': {'weightChange': -0.45359237},
        },
        WeightUnit.lb,
        fields: {'latest'},
        lists: {
          'series': {'value'},
        },
        objects: {
          'summary': {'weightChange'},
        },
      );
      expect(out['unit'], 'lb');
      expect(out['latest'] as num, closeTo(100, 1e-9));
      expect(out['coverage'], 0.5);
      final series = out['series'] as List;
      expect((series.single as Map)['value'] as num, closeTo(200, 1e-9));
      expect((series.single as Map)['date'], '2026-11-01');
      expect((out['summary'] as Map)['weightChange'] as num, closeTo(-1, 1e-9));
    });

    test('leaves a response alone where body weight is in kg', () {
      final json = <String, Object?>{'unit': 'kg', 'latest': 80};
      expect(
        identical(
          BodyUnits.convert(json, WeightUnit.kg, fields: {'latest'}),
          json,
        ),
        isTrue,
      );
    });

    test('converts only the items in kg', () {
      final out = BodyUnits.items(
        [
          {'metric': 'weight', 'unit': 'kg', 'value': 45.359237},
          {'metric': 'waist', 'unit': 'cm', 'value': 90},
        ],
        WeightUnit.lb,
        {'value'},
      );
      expect(out[0]['value'] as num, closeTo(100, 1e-9));
      expect(out[0]['unit'], 'lb');
      expect(out[1], {'metric': 'waist', 'unit': 'cm', 'value': 90});
    });
  });

  group('goalIn', () {
    test('a goal in kg shows its figures and milestones in lb', () {
      final out = goalIn({
        'unit': 'kg',
        'value': 90.718474,
        'target': 81.6466266,
        'parts': [
          {'value': 45.359237},
        ],
        'milestones': {
          'toGo': 4.5359237,
          'items': [
            {'value': 86.1825503},
          ],
        },
      }, WeightUnit.lb);
      expect(out['unit'], 'lb');
      expect(out['value'] as num, closeTo(200, 1e-6));
      expect(out['target'] as num, closeTo(180, 1e-6));
      expect(
        ((out['parts'] as List).single as Map)['value'] as num,
        closeTo(100, 1e-6),
      );
      final milestones = out['milestones'] as Map;
      expect(milestones['toGo'] as num, closeTo(10, 1e-6));
      expect(
        ((milestones['items'] as List).single as Map)['value'] as num,
        closeTo(190, 1e-6),
      );
    });

    test('a goal in another unit stays as it is', () {
      final goal = <String, Object?>{'unit': 'steps', 'value': 9000};
      expect(goalIn(goal, WeightUnit.lb), same(goal));
    });
  });

  group('a weigh-in in lb', () {
    test('typed in lb, shows the figure as typed', () {
      final m = EntryMeasurement(
        definitionVersion: 0,
        label: '',
        valueKind: EntryMeasurementValueKind.number,
        typeKey: 'weight',
        value: 99.79,
        unit: 'kg',
        entered: 220,
        enteredUnit: 'lb',
      );
      expect(readingIn(m, WeightUnit.lb), (value: 220, unit: 'lb'));
      // Where body weight is in kg, the kg underneath.
      expect(readingIn(m, WeightUnit.kg), (value: 99.79, unit: 'kg'));
    });

    test('from a device in kg, shows converted to 0.1', () {
      final m = EntryMeasurement(
        definitionVersion: 0,
        label: '',
        valueKind: EntryMeasurementValueKind.number,
        typeKey: 'weight',
        value: 80,
        unit: 'kg',
      );
      expect(readingIn(m, WeightUnit.lb), (value: 176.4, unit: 'lb'));
    });

    test('anything else stays as it is', () {
      final m = EntryMeasurement(
        definitionVersion: 0,
        label: '',
        valueKind: EntryMeasurementValueKind.number,
        typeKey: 'waist',
        value: 90,
        unit: 'cm',
      );
      expect(readingIn(m, WeightUnit.lb), (value: 90, unit: 'cm'));
    });
  });

  group('trends in lb', () {
    test('a trend in kg shows in lb', () {
      final out = trendIn(
        TrendResponse.fromJson(
          apiJson(
            'TrendResponse',
            apiJson('TrendResponse', {
              'unit': 'kg',
              'latest': 45.359237,
              'change': -0.45359237,
              'series': [
                {'date': '2026-11-01', 'value': 45.359237, 'trend': 45.359237},
              ],
            }),
          ),
        ),
        WeightUnit.lb,
      );
      expect(out.unit, 'lb');
      expect(out.latest!.toDouble(), closeTo(100, 1e-9));
      expect(out.change!.toDouble(), closeTo(-1, 1e-9));
      expect(out.series.single.trend!.toDouble(), closeTo(100, 1e-9));
    });

    test('the body and energy chart shows its weights in lb', () {
      final out = bodyEnergyIn(
        ChartResponse.fromJson(
          apiJson(
            'ChartResponse',
            apiJson('ChartResponse', {
              'days': [
                {'date': '2026-11-01', 'weight': 45.359237, 'waist': 90},
              ],
              'summary': {'weightChange': 0.45359237},
              'targets': [
                {'metric': 'weight', 'unit': 'kg', 'value': 45.359237},
              ],
            }),
          ),
        ),
        WeightUnit.lb,
      );
      final day = out.days.single;
      expect(day.weight!.toDouble(), closeTo(100, 1e-9));
      expect(day.waist, 90);
      expect(out.summary.weightChange!.toDouble(), closeTo(1, 1e-9));
      expect(out.targets.single.value.toDouble(), closeTo(100, 1e-9));
      expect(out.targets.single.unit, 'lb');
    });
  });
}
