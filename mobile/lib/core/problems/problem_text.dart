/// Takes anything that could be health data or a person's words out of a
/// problem report before it leaves the phone (SPEC FR-ADM-15): numbers become
/// `#`, quoted text `"…"`, email addresses `@` and ids `{id}`. The server does
/// the same again.
abstract final class ProblemText {
  static final _email = RegExp(r'[\w.+-]+@[\w-]+(\.[\w-]+)+');
  static final _uuid = RegExp(
    r'[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}',
  );
  static final _longHex = RegExp(r'\b[0-9a-fA-F]{16,}\b');
  static final _quoted = RegExp(
    '"[^"\\n]*"|“[^”\\n]*”|‘[^’\\n]*’|\'[^\'\\n]*\'',
  );
  static final _number = RegExp(r'\d+(?:[.,]\d+)*');
  static final _stackNumber = RegExp(r'(?<![:#\d])\d+(?:[.,]\d+)*');
  static final _date = RegExp(r'\d{4}-\d{2}-\d{2}(?:T[\d:.]+Z?)?');
  static final _idSegment = RegExp(r'/(?:\d+(?:[.,]\d+)*|\{id\})(?=/|$)');

  /// A message: one line, at most 300 characters.
  static String detail(String? text) {
    if (text == null) return '';
    final out = _common(text)
        .replaceAll('\n', ' ')
        .replaceAll(_number, '#')
        .replaceAll(RegExp(r'\s+'), ' ')
        .trim();
    return _cut(out, 300);
  }

  /// Code locations: line and column numbers stay, other numbers go.
  static String stack(String? text) {
    if (text == null) return '';
    final lines = _common(text)
        .replaceAll(_stackNumber, '#')
        .trim()
        .split('\n')
        .take(30)
        .join('\n');
    return _cut(lines, 4000);
  }

  /// A route: the path only, ids and number segments as `{id}`, dates as
  /// `{date}`, no query string.
  static String route(String? text) {
    if (text == null) return '';
    var path = text.trim();
    final cut = path.indexOf(RegExp('[?#]'));
    if (cut >= 0) path = path.substring(0, cut);
    path = path
        .replaceAll(_uuid, '{id}')
        .replaceAll(_longHex, '{id}')
        .replaceAll(_email, '@')
        .replaceAll(_date, '{date}')
        .replaceAll(_idSegment, '/{id}');
    return _cut(path, 120);
  }

  static String _common(String text) => text
      .replaceAll(_email, '@')
      .replaceAll(_uuid, '{id}')
      .replaceAll(_longHex, '{id}')
      .replaceAllMapped(_quoted, (m) {
        final quoted = m[0]!;
        return '${quoted[0]}…${quoted[quoted.length - 1]}';
      });

  static String _cut(String text, int max) =>
      text.length <= max ? text : text.substring(0, max);
}
