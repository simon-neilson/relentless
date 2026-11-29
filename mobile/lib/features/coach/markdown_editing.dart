import 'package:material_ui/material_ui.dart';

/// The edits behind the editor's formatting bar. Each takes the text field's
/// value and returns the new one, with the cursor where typing should go on.

/// Puts [prefix], such as `## ` or `- `, at the start of the line the cursor
/// is on.
TextEditingValue prefixLine(TextEditingValue value, String prefix) {
  final text = value.text;
  final cursor = _cursor(value);
  final lineStart = cursor == 0 ? 0 : text.lastIndexOf('\n', cursor - 1) + 1;
  return TextEditingValue(
    text: text.replaceRange(lineStart, lineStart, prefix),
    selection: TextSelection.collapsed(offset: cursor + prefix.length),
  );
}

/// Puts [inserted] where the cursor is, in place of any selected text.
TextEditingValue insertText(TextEditingValue value, String inserted) {
  final selection = value.selection;
  final start = selection.isValid ? selection.start : value.text.length;
  final end = selection.isValid ? selection.end : value.text.length;
  return TextEditingValue(
    text: value.text.replaceRange(start, end, inserted),
    selection: TextSelection.collapsed(offset: start + inserted.length),
  );
}

/// Puts [block], such as a table, on lines of its own at the cursor, with a
/// blank line before it when it follows other text.
TextEditingValue insertBlock(TextEditingValue value, String block) {
  final before = value.text.substring(0, _cursor(value));
  final lead = before.isEmpty || before.endsWith('\n\n')
      ? ''
      : before.endsWith('\n')
      ? '\n'
      : '\n\n';
  return insertText(
    TextEditingValue(
      text: value.text,
      selection: TextSelection.collapsed(offset: _cursor(value)),
    ),
    '$lead$block\n',
  );
}

/// Where the cursor is; at the end when the field has never had focus.
int _cursor(TextEditingValue value) =>
    value.selection.isValid ? value.selection.start : value.text.length;
