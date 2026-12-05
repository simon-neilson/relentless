import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/train/set_plans.dart';

void main() {
  Map<String, Object?> exercise(Set<int> done) => {
    'id': 'e1',
    'sets': [
      for (var n = 1; n <= 4; n++)
        {
          'setNo': n,
          'done': done.contains(n),
          'restSeconds': 90,
          'suggestion': {'load': 50, 'reps': 8, 'basis': 'LAST_TIME'},
        },
    ],
  };

  List<Map<String, Object?>> setsOf(Map<String, Object?> view) =>
      ((view['exercises']! as List).single as Map)['sets']!
          as List<Map<String, Object?>>;

  test('a change carries forward to the sets after it, until one done', () {
    final plans = const SetPlans()
        .change('e1', 2, load: 60)
        .change('e1', 3, reps: 6, rest: 120);
    final sets = setsOf(
      plans.apply({
        'exercises': [
          exercise({1}),
        ],
      }),
    );

    expect(sets[0]['suggestion'], {
      'load': 50,
      'reps': 8,
      'basis': 'LAST_TIME',
    });
    expect(sets[1]['suggestion'], {
      'amount': 60,
      'load': 60,
      'reps': 8,
      'basis': 'PLANNED',
    });
    expect(sets[2]['suggestion'], {
      'amount': 60,
      'load': 60,
      'reps': 6,
      'basis': 'PLANNED',
    });
    expect(sets[3]['suggestion'], {
      'amount': 60,
      'load': 60,
      'reps': 6,
      'basis': 'PLANNED',
    });
    expect(sets[3]['restSeconds'], 120);
    expect(sets[1]['restSeconds'], 90);
  });

  test("a warm-up's plan never carries to a working set (FR-TRN-20)", () {
    final plain = exercise({});
    final view = {
      ...plain,
      'sets': [
        for (final row in (plain['sets']! as List).cast<Map<String, Object>>())
          {...row, if ((row['setNo']! as int) <= 2) 'kind': 'WARMUP'},
      ],
    };
    final plans = const SetPlans()
        .change('e1', 1, load: 20, reps: 10)
        .change('e1', 2, load: 40);
    final sets = setsOf(
      plans.apply({
        'exercises': [view],
      }),
    );
    expect((sets[1]['suggestion']! as Map)['reps'], 10);
    expect((sets[2]['suggestion']! as Map)['basis'], 'LAST_TIME');
    expect((sets[2]['suggestion']! as Map)['load'], 50);
  });

  test('plans move on when warm-ups go before them', () {
    final plans = const SetPlans().change('e1', 2, load: 60).shifted('e1', 2);
    expect(plans.own('e1', 2), isNull);
    expect(plans.own('e1', 4)?.load, 60);
  });

  test('a set done shows what was logged, and stops the carry', () {
    final plans = const SetPlans().change('e1', 2, load: 60);
    final sets = setsOf(
      plans.apply({
        'exercises': [
          exercise({2}),
        ],
      }),
    );

    expect((sets[1]['suggestion']! as Map)['basis'], 'LAST_TIME');
    expect((sets[2]['suggestion']! as Map)['basis'], 'LAST_TIME');
  });

  test('plans round-trip through JSON, and go once done', () {
    final plans = const SetPlans().change('e1', 2, load: 62.5, reps: 7);
    final back = SetPlans.fromJson(plans.toJson());

    expect(back.own('e1', 2)?.load, 62.5);
    expect(back.own('e1', 2)?.reps, 7);
    expect(back.without('e1', 2).isEmpty, isTrue);
  });
}
