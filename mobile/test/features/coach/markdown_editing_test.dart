import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coach/markdown_editing.dart';

TextEditingValue _at(String text, int cursor) => TextEditingValue(
  text: text,
  selection: TextSelection.collapsed(offset: cursor),
);

void main() {
  group('prefixLine', () {
    test('goes at the start of the line the cursor is on', () {
      final edited = prefixLine(_at('Goals\nTargets', 10), '## ');

      expect(edited.text, 'Goals\n## Targets');
      expect(edited.selection.baseOffset, 13);
    });

    test('works on the first line and on an empty field', () {
      expect(prefixLine(_at('Goals', 2), '- ').text, '- Goals');
      expect(prefixLine(_at('', 0), '1. ').text, '1. ');
    });

    test('uses the end of the text when the field never had focus', () {
      const untouched = TextEditingValue(text: 'One\nTwo');

      expect(prefixLine(untouched, '- ').text, 'One\n- Two');
    });
  });

  group('insertText', () {
    test('goes where the cursor is, and typing carries on after it', () {
      final edited = insertText(_at('Trip on .', 8), '4 Mar 2027');

      expect(edited.text, 'Trip on 4 Mar 2027.');
      expect(edited.selection.baseOffset, 18);
    });

    test('replaces the selected text', () {
      const selected = TextEditingValue(
        text: 'Trip on a date.',
        selection: TextSelection(baseOffset: 8, extentOffset: 14),
      );

      expect(insertText(selected, '4 Mar 2027').text, 'Trip on 4 Mar 2027.');
    });
  });

  group('insertBlock', () {
    test('starts on lines of its own after other text', () {
      expect(
        insertBlock(_at('Phases', 6), '| A | B |').text,
        'Phases\n\n| A | B |\n',
      );
      expect(
        insertBlock(_at('Phases\n', 7), '| A | B |').text,
        'Phases\n\n| A | B |\n',
      );
    });

    test('adds no blank line at the very start', () {
      expect(insertBlock(_at('', 0), '| A | B |').text, '| A | B |\n');
    });
  });
}
