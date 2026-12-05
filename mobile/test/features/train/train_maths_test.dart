import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/train/overview_math.dart';
import 'package:relentless/features/train/train_format.dart';
import 'package:relentless/features/train/weight_rules.dart';

import '../../helpers/fake_training.dart';

void main() {
  group('weight rules (FR-TRN-22)', () {
    test('count the entered weight as the spec says', () {
      expect(WeightRule.asShown.counted(213), 213);
      expect(WeightRule.dumbbellPair.counted(15), 30);
      expect(WeightRule.eachSide.counted(60), 120);
      expect(WeightRule.bodyweightMinus.counted(30, bodyweight: 100), 70);
      expect(WeightRule.bodyweightPlus.counted(10, bodyweight: 100), 110);
      expect(WeightRule.basePlus.counted(20, base: 50), 70);
    });

    test('never count less than nothing, and say when a figure is missing', () {
      expect(WeightRule.bodyweightMinus.counted(120, bodyweight: 100), 0);
      expect(WeightRule.bodyweightPlus.counted(10), isNull);
      expect(WeightRule.basePlus.counted(10), isNull);
      expect(WeightRule.parse('EACH_SIDE'), WeightRule.eachSide);
      expect(WeightRule.parse('UNKNOWN'), WeightRule.asShown);
    });
  });

  group('numbers on screen', () {
    test('read like the canvas', () {
      expect(TrainFormat.volume(5202.2), '5,202');
      expect(TrainFormat.load(98.2), '98.2');
      expect(TrainFormat.load(40.0), '40');
      expect(TrainFormat.percent(15.3), '+15.3%');
      expect(TrainFormat.percent(-0.6), '−0.6%');
      expect(TrainFormat.volumeChange(98.2), '+98');
      expect(TrainFormat.set(78.2, 6), '78.2 × 6');
      expect(TrainFormat.clock(const Duration(seconds: 48)), '0:48');
    });
  });

  group('a set logged on the phone (NFR-UX-01, FR-TRN-15)', () {
    test('updates volume, pace and the set the way the server does', () {
      final view = OverviewMath.logSet(
        pushWeek3(),
        entryId: pushEntryId(0),
        setNo: 3,
        setId: 'set-3',
        entered: 78.2,
        reps: 6,
        kind: 'WORKING',
        at: DateTime.utc(2026, 11, 29, 7, 30),
      );

      expect(view['volume'], closeTo(1872.2, 0.001));
      expect(view['setsDone'], 3);
      final bench = (view['exercises']! as List).first as Map;
      expect(bench['setsDone'], 3);
      final row = (bench['sets'] as List)[2] as Map;
      expect(row['done'], isTrue);
      expect(row['volumeChange'], closeTo(0, 0.001));
      // 1,872.2 against 1,685.8 for the same three sets last week.
      expect((view['pace']! as Map)['percent'], 11.1);
      // The original is left alone.
      expect(pushWeek3()['volume'], 1403);
    });

    test('leaves warm-ups out of the volume', () {
      final view = OverviewMath.logSet(
        pushWeek3(),
        entryId: pushEntryId(1),
        setNo: 1,
        setId: 'warm',
        entered: 20,
        reps: 10,
        kind: 'WARMUP',
        at: DateTime.utc(2026, 11, 29, 7, 30),
      );
      expect(view['volume'], 1403);
      expect(view['setsDone'], 2);
    });
  });
}
