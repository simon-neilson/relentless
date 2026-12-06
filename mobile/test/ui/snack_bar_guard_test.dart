import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

/// A SnackBar with an action stays until it's dismissed unless it says
/// `persist: false`, sitting over the screen's buttons and following the
/// person to every screen after it. Every toast in the app goes on its own.
void main() {
  test('every toast with an action says persist: false', () {
    final snackBar = RegExp(r'\bSnackBar\(');
    final offenders = <String>[];
    for (final file in Directory('lib').listSync(recursive: true)) {
      if (file is! File || !file.path.endsWith('.dart')) continue;
      if (file.path.contains('/generated/') || file.path.contains('/l10n/')) {
        continue;
      }
      final text = file.readAsStringSync();
      for (final match in snackBar.allMatches(text)) {
        var depth = 1;
        var i = match.end;
        while (depth > 0 && i < text.length) {
          final c = text[i++];
          if (c == '(') depth++;
          if (c == ')') depth--;
        }
        final args = text.substring(match.end, i);
        if (args.contains('SnackBarAction(') && !args.contains('persist:')) {
          offenders.add(file.path);
        }
      }
    }
    expect(
      offenders,
      isEmpty,
      reason: 'Add persist: false, so the toast goes when its time is up.',
    );
  });
}
