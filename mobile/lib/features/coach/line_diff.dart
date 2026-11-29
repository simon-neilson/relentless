import 'dart:math';

/// Whether a line is in both versions, only the newer, or only the older.
enum DiffKind { same, added, removed }

typedef DiffLine = ({DiffKind kind, String text});

/// The lines of [after] set against the lines of [before]: what stayed, what
/// was added and what was removed, in reading order.
///
/// Finds the longest run of lines the two share (the classic longest common
/// subsequence), so a paragraph moved or edited shows as the smallest change.
List<DiffLine> diffLines(String before, String after) {
  final a = before.isEmpty ? const <String>[] : before.split('\n');
  final b = after.isEmpty ? const <String>[] : after.split('\n');

  // common[i][j]: how many lines a from i on and b from j on have in common.
  final common = List.generate(
    a.length + 1,
    (_) => List.filled(b.length + 1, 0),
  );
  for (var i = a.length - 1; i >= 0; i--) {
    for (var j = b.length - 1; j >= 0; j--) {
      common[i][j] = a[i] == b[j]
          ? common[i + 1][j + 1] + 1
          : max(common[i + 1][j], common[i][j + 1]);
    }
  }

  final lines = <DiffLine>[];
  var i = 0;
  var j = 0;
  while (i < a.length && j < b.length) {
    if (a[i] == b[j]) {
      lines.add((kind: DiffKind.same, text: a[i]));
      i++;
      j++;
    } else if (common[i + 1][j] >= common[i][j + 1]) {
      lines.add((kind: DiffKind.removed, text: a[i++]));
    } else {
      lines.add((kind: DiffKind.added, text: b[j++]));
    }
  }
  while (i < a.length) {
    lines.add((kind: DiffKind.removed, text: a[i++]));
  }
  while (j < b.length) {
    lines.add((kind: DiffKind.added, text: b[j++]));
  }
  return lines;
}
