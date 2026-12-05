import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/train_screen.dart';

SessionCategoryView _category(
  List<List<String>> types, {
  bool archived = false,
}) => SessionCategoryView(
  archived: false,
  burnsEnergy: false,
  clinicianPlans: false,
  coachBrief: '',
  description: '',
  exercise: false,
  icon: '',
  key: '',
  metrics: const [],
  name: '',
  prompts: const [],
  id: 'cat',
  types: [
    for (final (i, records) in types.indexed)
      SessionTypeView(
        aliases: const [],
        better: '',
        burnsEnergy: false,
        exercise: false,
        icon: '',
        key: '',
        metrics: const [],
        name: '',
        ownSwitches: false,
        prompts: const [],
        totals: const [],
        id: 'type-$i',
        setRecords: records,
        archived: archived,
      ),
  ],
);

void main() {
  test('a category whose type records weight and reps uses blocks, in the '
      "server's lower case", () {
    expect(
      usesBlocks(
        _category([
          ['weight', 'reps'],
        ]),
      ),
      isTrue,
    );
    expect(
      usesBlocks(
        _category([
          ['WEIGHT', 'REPS'],
        ]),
      ),
      isTrue,
    );
    expect(
      usesBlocks(
        _category([
          ['time'],
          ['weight', 'reps'],
        ]),
      ),
      isTrue,
    );
  });

  test("a category with no type that records both doesn't", () {
    expect(
      usesBlocks(
        _category([
          ['time'],
        ]),
      ),
      isFalse,
    );
    expect(
      usesBlocks(
        _category([
          ['weight', 'time'],
        ]),
      ),
      isFalse,
    );
    expect(
      usesBlocks(
        _category([
          ['weight', 'reps'],
        ], archived: true),
      ),
      isFalse,
    );
  });

  test('until the category is known, blocks show', () {
    expect(usesBlocks(null), isTrue);
  });
}
