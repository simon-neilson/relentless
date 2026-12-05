import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/overview_math.dart';
import 'package:relentless/features/train/set_quantities.dart';
import 'package:relentless/features/train/train_format.dart';
import 'package:relentless/features/train/weight_units.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

import '../../helpers/fake_training.dart';

/// Pounds and kilograms on the phone (FR-TRN-49, D63). Made-up figures.
void main() {
  final l10n = AppLocalizationsEn();

  group('converting', () {
    test('a pound is exactly 0.45359237 kg, both ways', () {
      expect(WeightUnit.lb.toKg(15), closeTo(6.80388555, 1e-9));
      expect(WeightUnit.lb.fromKg(WeightUnit.lb.toKg(15)), closeTo(15, 1e-9));
      expect(WeightUnit.kg.toKg(60), 60);
      expect(WeightUnit.kg.fromUnit(135, WeightUnit.lb), closeTo(61.235, 1e-3));
    });

    test('reads the API and the generated enums alike', () {
      expect(WeightUnit.from('LB'), WeightUnit.lb);
      expect(WeightUnit.from(ExerciseViewWeightUnit.kg), WeightUnit.kg);
      expect(WeightUnit.from(SetViewEnteredUnit.lb), WeightUnit.lb);
      expect(WeightUnit.from(null), isNull);
      expect(WeightUnit.from('STONE'), isNull);
    });

    test('figures worked out in kg show to the half pound', () {
      expect(WeightFormat.load(100, WeightUnit.lb), '220.5');
      expect(WeightFormat.load(100, WeightUnit.kg), '100');
      expect(WeightFormat.volume(1000, WeightUnit.lb), '2,205');
      expect(WeightFormat.volumeChange(-10, WeightUnit.lb), '−22');
    });
  });

  group('a set as typed', () {
    test('keeps its number and unit, and sets from before units are kg', () {
      final typed = typedOf({
        'loadEntered': 6.8039,
        'enteredAmount': 15,
        'enteredUnit': 'LB',
      });
      expect(typed.amount, 15);
      expect(typed.unit, WeightUnit.lb);
      final older = typedOf({'loadEntered': 60});
      expect(older.amount, 60);
      expect(older.unit, WeightUnit.kg);
    });

    test('is converted only when shown in the other unit', () {
      final set = {'enteredAmount': 60, 'enteredUnit': 'KG'};
      expect(amountIn(set, WeightUnit.kg), 60);
      expect(amountIn(set, WeightUnit.lb), 132.28);
    });

    test('carries its unit beside an exercise in the other one', () {
      final exercise = ExerciseView.fromJson(
        apiJson(
          'ExerciseView',
          apiJson('ExerciseView', {'id': 'entry-1', 'weightUnit': 'LB'}),
        ),
      );
      expect(
        figuresOf(l10n, exercise, {
          'enteredAmount': 65,
          'enteredUnit': 'KG',
          'reps': 8,
        }),
        '65 kg × 8',
      );
      expect(
        figuresOf(l10n, exercise, {
          'enteredAmount': 135,
          'enteredUnit': 'LB',
          'reps': 8,
        }),
        '135 × 8',
      );
      expect(TrainFormat.set(null, 8, unit: 'kg'), '– × 8');
    });
  });

  test('a set logged in lb on the phone keeps 15 lb and counts kg', () {
    final view = OverviewMath.logSet(
      pushWeek3(),
      entryId: 'entry-0',
      setNo: 3,
      setId: 'set-3',
      entered: 15,
      unit: WeightUnit.lb,
      reps: 10,
      kind: 'WORKING',
      at: DateTime.utc(2026, 11, 29, 7, 30),
    );
    final bench = (view['exercises']! as List).first as Map<String, Object?>;
    final set = (bench['sets']! as List)
        .cast<Map<String, Object?>>()
        .firstWhere((s) => s['setNo'] == 3);
    expect(set['enteredAmount'], 15);
    expect(set['enteredUnit'], 'LB');
    expect(set['loadEntered'] as num, closeTo(6.8039, 1e-4));
    expect(set['loadCounted'] as num, closeTo(6.8039, 1e-4));
  });
}
