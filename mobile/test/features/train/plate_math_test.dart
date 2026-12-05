import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/train/plate_math.dart';

void main() {
  final kg = PlateMath(bar: 20, plates: [25, 20, 15, 10, 5, 2.5, 1.25]);

  test('the plates for a weight, each side, largest first (FR-TRN-20)', () {
    expect(kg.load(100)!.perSide, [25, 15]);
    expect(kg.load(62.5)!.perSide, [20, 1.25]);
    expect(kg.load(20)!.perSide, isEmpty);
    // Below the bar, or half of the smallest plate off, it can't.
    expect(kg.load(15), isNull);
    expect(kg.load(21), isNull);
  });

  test('the fewest plates, not just the largest first', () {
    final odd = PlateMath(bar: 20, plates: [15, 10]);
    expect(odd.load(60)!.perSide, [10, 10]);
  });

  test("a weight the plates can't make has one below and one above", () {
    expect(kg.below(61)!.total, 60);
    expect(kg.above(61)!.total, 62.5);
    expect(kg.nearest(61)!.total, 60);
    expect(kg.nearest(61.5)!.total, 62.5);
    final lb = PlateMath(bar: 45, plates: [45, 35, 25, 10, 5, 2.5]);
    expect(lb.load(135)!.perSide, [45]);
    expect(lb.nearest(137)!.total, 135);
    expect(lb.above(136)!.total, 140);
  });

  test('warm-ups ramp from the bar, rounded to what the plates make', () {
    const ramp = [
      (percent: 0, reps: 10),
      (percent: 50, reps: 5),
      (percent: 70, reps: 3),
      (percent: 85, reps: 1),
    ];
    expect(kg.warmups(100, ramp), [
      (load: 20, reps: 10),
      (load: 50, reps: 5),
      (load: 70, reps: 3),
      (load: 85, reps: 1),
    ]);
    // A light working set leaves out the steps that aren't heavier.
    expect(kg.warmups(30, ramp), [(load: 20, reps: 10), (load: 25, reps: 1)]);
    // None at all when the working set is the bar.
    expect(kg.warmups(20, ramp), isEmpty);
  });
}
