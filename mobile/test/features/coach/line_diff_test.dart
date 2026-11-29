import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/coach/line_diff.dart';

/// The diff as one string per line: `+` added, `-` removed, a space the same.
List<String> _marked(String before, String after) => [
  for (final line in diffLines(before, after))
    switch (line.kind) {
      DiffKind.added => '+${line.text}',
      DiffKind.removed => '-${line.text}',
      DiffKind.same => ' ${line.text}',
    },
];

void main() {
  test('a changed line is one removed and one added, the rest the same', () {
    expect(
      _marked(
        'Goals\nReach 95 kg\nKeep strength',
        'Goals\nReach 92 kg\nKeep strength',
      ),
      [' Goals', '-Reach 95 kg', '+Reach 92 kg', ' Keep strength'],
    );
  });

  test('added and removed lines keep their place', () {
    expect(_marked('One\nThree', 'One\nTwo\nThree'), [
      ' One',
      '+Two',
      ' Three',
    ]);
    expect(_marked('One\nTwo\nThree', 'One\nThree'), [
      ' One',
      '-Two',
      ' Three',
    ]);
  });

  test('from nothing, everything is added; to nothing, everything removed', () {
    expect(_marked('', 'One\nTwo'), ['+One', '+Two']);
    expect(_marked('One\nTwo', ''), ['-One', '-Two']);
    expect(_marked('', ''), isEmpty);
  });

  test('the same text has no changes', () {
    expect(
      diffLines(
        'One\nTwo',
        'One\nTwo',
      ).every((line) => line.kind == DiffKind.same),
      isTrue,
    );
  });
}
