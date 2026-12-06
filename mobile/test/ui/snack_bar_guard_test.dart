import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

/// A snackbar with an action stays until it's dismissed unless it says
/// `persist: false`, and a toast that stays sits over the screen's own
/// actions at the bottom. So every one with an action must go by itself.
void main() {
  test('every snackbar with an action goes by itself', () {
    final staying = <String>[];
    for (final file in Directory('lib').listSync(recursive: true)) {
      if (file is! File || !file.path.endsWith('.dart')) continue;
      final text = file.readAsStringSync();
      for (final match in RegExp(r'\bSnackBar\(').allMatches(text)) {
        final args = _arguments(text, match.end);
        if (RegExp(r'^\s*action:', multiLine: true).hasMatch(args) &&
            !args.contains('persist:')) {
          final line = '\n'.allMatches(text.substring(0, match.start)).length;
          staying.add('${file.path}:${line + 1}');
        }
      }
    }
    expect(
      staying,
      isEmpty,
      reason: 'Give these SnackBars `persist: false` so they time out.',
    );
  });
}

/// The text between the bracket before [start] and the one that closes it.
String _arguments(String text, int start) {
  var depth = 1;
  var i = start;
  while (depth > 0 && i < text.length) {
    final c = text[i++];
    if (c == '(') depth++;
    if (c == ')') depth--;
  }
  return text.substring(start, i);
}
