import 'package:markdown/markdown.dart' as md;
import 'package:material_ui/material_ui.dart';

import '../../theme/tokens.g.dart';

/// A chart the coaching text embeds, from a `{{chart:kind from=… to=…}}` line.
class ChartMarker {
  const ChartMarker(this.kind, this.from, this.to);
  final String kind;
  final String? from;
  final String? to;
}

/// A setting change the coach offers about a figure, from a
/// `{{preview:key=value|Plain name|current}}` line (FR-TRD-11). The backend keeps only
/// changes it checked against the figure's card and the setting's range.
class PreviewMarker {
  const PreviewMarker(this.key, this.value, this.name, this.current);
  final String key;

  /// A number, true or false, or a choice.
  final Object value;
  final String name;

  /// The setting's value now; null when it's unset.
  final Object? current;

  static Object? _current(String text) => text == 'null' ? null : _value(text);

  static Object _value(String text) {
    if (text == 'true') return true;
    if (text == 'false') return false;
    return int.tryParse(text) ?? double.tryParse(text) ?? text;
  }
}

/// Coaching text as formatted Markdown, laid out for reading on a phone
/// (SPEC FR-COACH-01, FR-COACH-06):
///
/// - `##` headings get room above them, bullets an accent dot, and bold
///   figures stand out;
/// - a `>` quote is a highlighted callout;
/// - a table becomes a row per item, its first cell as the title and any
///   status column as a coloured chip ("🔴 Way behind");
/// - the `{{stat:…}}` and `{{ctx:…}}` markers are left out of the text: where
///   a figure comes from is listed under the output instead;
/// - a `{{chart:…}}` line becomes the chart [chartBuilder] draws;
/// - a `{{preview:…}}` line becomes the button [previewBuilder] draws, or
///   nothing where there's no builder.
class CoachMarkdown extends StatelessWidget {
  const CoachMarkdown(
    this.source, {
    super.key,
    required this.chartBuilder,
    this.previewBuilder,
  });

  final String source;

  final Widget Function(ChartMarker chart) chartBuilder;

  final Widget Function(PreviewMarker preview)? previewBuilder;

  static final _previewLine = RegExp(
    r'^\s*\{\{preview:([a-zA-Z0-9_.]+)=([^|{}\n]+)\|([^|{}\n]*)\|([^|{}\n]*)\}\}\s*$',
  );

  static final _chartLine = RegExp(
    r'^\s*\{\{chart:([a-z0-9-]+)([^{}\n]*)\}\}\s*$',
  );

  static final _reference = RegExp(r'[ \t]*\{\{(?:stat|ctx):[^{}\n]*\}\}');

  /// [source] without its stat and context markers, and the space before
  /// each, so "15.7 g {{stat:s3}}, most" reads "15.7 g, most".
  static String withoutReferences(String source) =>
      source.replaceAll(_reference, '');

  /// [source] as Markdown block nodes, the way the coach's text is read:
  /// GitHub-flavoured, so tables parse, with HTML left as written.
  static List<md.Node> blocks(String source) => md.Document(
    extensionSet: md.ExtensionSet.gitHubFlavored,
    encodeHtml: false,
  ).parse(source);

  /// Inline Markdown nodes as styled text: bold figures in 700
  /// `text.primary`, italics muted, links in `accent.light`.
  static TextSpan inline(List<md.Node> nodes) => _Renderer._inline(nodes);

  /// The text split into Markdown runs and charts, in order.
  static List<Object> parts(String source) {
    final parts = <Object>[];
    final run = <String>[];
    void endRun() {
      final text = run.join('\n').trim();
      if (text.isNotEmpty) parts.add(text);
      run.clear();
    }

    for (final line in source.split('\n')) {
      final preview = _previewLine.firstMatch(line);
      if (preview != null) {
        endRun();
        parts.add(
          PreviewMarker(
            preview.group(1)!,
            PreviewMarker._value(preview.group(2)!.trim()),
            preview.group(3)!.trim(),
            PreviewMarker._current(preview.group(4)!.trim()),
          ),
        );
        continue;
      }
      final chart = _chartLine.firstMatch(line);
      if (chart == null) {
        run.add(line);
        continue;
      }
      endRun();
      final params = chart.group(2) ?? '';
      String? param(String name) =>
          RegExp('\\b$name=([0-9-]{10})').firstMatch(params)?.group(1);
      parts.add(ChartMarker(chart.group(1)!, param('from'), param('to')));
    }
    endRun();
    return parts;
  }

  @override
  Widget build(BuildContext context) {
    final all = [
      for (final part in parts(withoutReferences(source)))
        if (part is! PreviewMarker || previewBuilder != null) part,
    ];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final (index, part) in all.indexed) ...[
          if (index > 0) const SizedBox(height: TokenSpace.s12),
          if (part is ChartMarker)
            chartBuilder(part)
          else if (part is PreviewMarker)
            previewBuilder!(part)
          else
            _Renderer.document(part as String),
        ],
      ],
    );
  }
}

/// How a goal or item stands, read from a table's status cell.
enum CoachStatus {
  good(TokenColors.statusGood),
  close(TokenColors.statusWarning),
  behind(TokenColors.statusBehind),
  unknown(TokenColors.textMuted);

  const CoachStatus(this.colour);

  final Color colour;

  static final _good = RegExp(
    r'\b(met|on track|done|ahead|hit|achieved|complete)\b',
  );
  static final _close = RegExp(r'\b(close|nearly|almost|one push|due)\b');
  static final _behind = RegExp(
    r'\b(behind|off track|missed|over|short|not met)\b',
  );
  static final _unknown = RegExp(r'\b(no data|not enough|unknown|n/a)\b');

  /// The status a cell names, by its leading emoji ✅ 🟡 🔴 ⚪, or else by
  /// its words; null when it names none.
  static CoachStatus? of(String cell) {
    final text = cell.trim();
    if (text.startsWith('✅') || text.startsWith('🟢')) return good;
    if (text.startsWith('🟡') || text.startsWith('🟠')) return close;
    if (text.startsWith('🔴') || text.startsWith('❌')) return behind;
    if (text.startsWith('⚪')) return unknown;
    final words = text.toLowerCase();
    // "Way behind" and "not met" must not read as close or met.
    if (_unknown.hasMatch(words)) return unknown;
    if (_behind.hasMatch(words)) return behind;
    if (_close.hasMatch(words)) return close;
    if (_good.hasMatch(words)) return good;
    return null;
  }

  /// Whether a cell opens with one of the status emojis.
  static bool marked(String cell) =>
      RegExp(r'^\s*(✅|🟢|🟡|🟠|🔴|❌|⚪)').hasMatch(cell);
}

abstract final class _Renderer {
  static const _blockTags = {
    'p', 'ul', 'ol', 'pre', 'blockquote', 'table', 'hr', //
    'h1', 'h2', 'h3', 'h4', 'h5', 'h6',
  };

  static const _headings = {'h1', 'h2', 'h3', 'h4', 'h5', 'h6'};

  static Widget document(String source) =>
      _blocks(CoachMarkdown.blocks(source));

  static Widget _blocks(List<md.Node> nodes) => Column(
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      for (final (index, node) in nodes.indexed) ...[
        if (index > 0)
          SizedBox(
            // A heading starts a new part, so it gets more room above it.
            height: node is md.Element && _headings.contains(node.tag)
                ? TokenSpace.s20
                : TokenSpace.s10,
          ),
        _block(node),
      ],
    ],
  );

  static Widget _block(md.Node node) {
    if (node is! md.Element) {
      return Text(node.textContent, style: TokenText.body);
    }
    final children = node.children ?? const <md.Node>[];
    return switch (node.tag) {
      'h1' => _heading(children, TokenText.displayM),
      'h2' => _heading(children, TokenText.title),
      'p' => Text.rich(_inline(children), style: TokenText.body),
      'ul' => _list(children, ordered: false),
      'ol' => _list(children, ordered: true),
      'blockquote' => _callout(children),
      'pre' => Text(
        node.textContent.trimRight(),
        style: TokenText.bodyS.copyWith(fontFamily: 'monospace'),
      ),
      'table' => _table(node),
      'hr' => const Divider(height: TokenSpace.s16),
      // h3 to h6.
      final tag when _headings.contains(tag) => _heading(
        children,
        TokenText.body.copyWith(
          fontWeight: FontWeight.w600,
          color: TokenColors.accentLight,
        ),
      ),
      _ => Text.rich(_inline(children), style: TokenText.body),
    };
  }

  static Widget _heading(List<md.Node> children, TextStyle style) => Semantics(
    header: true,
    child: Text.rich(_inline(children), style: style),
  );

  static Widget _list(List<md.Node> items, {required bool ordered}) => Column(
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      for (final (index, item) in items.indexed)
        Padding(
          padding: EdgeInsets.only(top: index == 0 ? 0 : TokenSpace.s8),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SizedBox(
                width: TokenSpace.s20,
                child: ordered
                    ? Text(
                        '${index + 1}.',
                        style: TokenText.body.copyWith(
                          fontWeight: FontWeight.w600,
                          color: TokenColors.accentLight,
                        ),
                      )
                    // A dot centred on the first line of text.
                    : Padding(
                        padding: const EdgeInsets.only(top: 8),
                        child: Align(
                          alignment: Alignment.topLeft,
                          child: Container(
                            width: 6,
                            height: 6,
                            decoration: const BoxDecoration(
                              color: TokenColors.accentLight,
                              shape: BoxShape.circle,
                            ),
                          ),
                        ),
                      ),
              ),
              Expanded(child: _listItem(item)),
            ],
          ),
        ),
    ],
  );

  /// A list item is a run of text, sometimes followed by blocks such as a
  /// nested list.
  static Widget _listItem(md.Node item) {
    final children = item is md.Element
        ? item.children ?? const <md.Node>[]
        : [item];
    final parts = <Widget>[];
    final run = <md.Node>[];
    void endRun() {
      if (run.isEmpty) return;
      parts.add(Text.rich(_inline(List.of(run)), style: TokenText.body));
      run.clear();
    }

    for (final child in children) {
      if (child is md.Element && _blockTags.contains(child.tag)) {
        endRun();
        parts.add(_block(child));
      } else {
        run.add(child);
      }
    }
    endRun();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: parts,
    );
  }

  /// A `>` quote: the one thing to act on, in a tinted box with an accent edge.
  static Widget _callout(List<md.Node> children) => Container(
    padding: const EdgeInsets.fromLTRB(
      TokenSpace.s14,
      TokenSpace.s12,
      TokenSpace.s14,
      TokenSpace.s12,
    ),
    decoration: BoxDecoration(
      color: TokenColors.accentBlue.withValues(alpha: 0.14),
      borderRadius: BorderRadius.circular(TokenRadius.chip),
      border: const Border(
        left: BorderSide(color: TokenColors.accentLight, width: 3),
      ),
    ),
    child: _blocks(children),
  );

  static List<md.Node> _cellNodes(md.Node cell) =>
      cell is md.Element ? cell.children ?? const <md.Node>[] : [cell];

  /// A table as a row per item, which reads better on a phone than a grid:
  /// the first cell as the title, a status column as a chip beside it, and
  /// the other cells under it with their column names.
  static Widget _table(md.Element table) {
    List<md.Node> header = const [];
    final rows = <List<md.Node>>[];
    for (final part in table.children ?? const <md.Node>[]) {
      if (part is! md.Element) continue;
      for (final row in part.children ?? const <md.Node>[]) {
        if (row is! md.Element) continue;
        final cells = row.children ?? const <md.Node>[];
        if (part.tag == 'thead') {
          header = cells;
        } else {
          rows.add(cells);
        }
      }
    }
    if (rows.isEmpty) return const SizedBox.shrink();
    final columns = header.length;
    final status = _statusColumn(header, rows);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final (index, row) in rows.indexed) ...[
          if (index > 0) const SizedBox(height: TokenSpace.s8),
          _tableRow(header, row, status, keyValue: columns == 2),
        ],
      ],
    );
  }

  /// The column that says how each row stands: one headed "Status", or one
  /// whose cells open with a status emoji.
  static int? _statusColumn(List<md.Node> header, List<List<md.Node>> rows) {
    for (final (index, cell) in header.indexed) {
      if (index == 0) continue;
      if (RegExp(
        r'status|on track|verdict',
        caseSensitive: false,
      ).hasMatch(cell.textContent)) {
        return index;
      }
    }
    for (var column = header.length - 1; column > 0; column--) {
      final marked = rows
          .where(
            (row) =>
                column < row.length &&
                CoachStatus.marked(row[column].textContent),
          )
          .length;
      if (marked * 2 >= rows.length) return column;
    }
    return null;
  }

  static Widget _tableRow(
    List<md.Node> header,
    List<md.Node> row,
    int? status, {
    required bool keyValue,
  }) {
    final title = row.isEmpty ? '' : row.first.textContent;
    final statusCell = status != null && status < row.length
        ? row[status]
        : null;
    final details = [
      for (final (index, cell) in row.indexed)
        if (index > 0 && index != status) (index, cell),
    ];
    final titleText = Text.rich(
      _inline(_cellNodes(row.isEmpty ? md.Text('') : row.first)),
      style: TokenText.body.copyWith(fontWeight: FontWeight.w600),
    );
    final Widget content;
    if (keyValue && statusCell == null && details.length == 1) {
      // Two columns: the item and its value on one line.
      content = _keyValueRow(titleText, details.single.$2);
    } else {
      content = Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          // A short status ("✅ Met") sits beside the title. A longer one
          // goes under it, so it never squeezes the title into a sliver.
          ..._titleAndStatus(titleText, statusCell),
          for (final (index, cell) in details)
            if (cell.textContent.trim().isNotEmpty)
              _detail(header, index, cell),
        ],
      );
    }
    return _rowBox(title, content);
  }

  static Widget _keyValueRow(Widget titleText, md.Node value) => Row(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Expanded(child: titleText),
      const SizedBox(width: TokenSpace.s12),
      Flexible(
        child: Text.rich(
          _inline(_cellNodes(value)),
          style: TokenText.body,
          textAlign: TextAlign.end,
        ),
      ),
    ],
  );

  static List<Widget> _titleAndStatus(Widget titleText, md.Node? statusCell) =>
      [
        if (statusCell != null &&
            !_StatusChip.fitsBeside(statusCell.textContent)) ...[
          titleText,
          const SizedBox(height: TokenSpace.s4),
          Align(
            alignment: Alignment.centerLeft,
            child: _StatusChip(statusCell.textContent),
          ),
        ] else
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(child: titleText),
              if (statusCell != null) ...[
                const SizedBox(width: TokenSpace.s8),
                _StatusChip(statusCell.textContent),
              ],
            ],
          ),
      ];

  static Widget _detail(List<md.Node> header, int index, md.Node cell) =>
      Padding(
        padding: const EdgeInsets.only(top: TokenSpace.s4),
        child: Text.rich(
          TextSpan(
            children: [
              if (index < header.length &&
                  header[index].textContent.trim().isNotEmpty)
                TextSpan(
                  text: '${header[index].textContent.trim()}  ',
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              _inline(_cellNodes(cell)),
            ],
          ),
          style: TokenText.bodyS,
        ),
      );

  static Widget _rowBox(String title, Widget content) => Semantics(
    container: true,
    label: title,
    child: Container(
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: Border.all(
          color: TokenColors.borderGlass,
          width: TokenColors.borderGlassWidth,
        ),
      ),
      child: content,
    ),
  );

  static TextSpan _inline(List<md.Node> nodes) =>
      TextSpan(children: [for (final node in nodes) _span(node)]);

  static InlineSpan _span(md.Node node) {
    if (node is! md.Element) return TextSpan(text: node.textContent);
    final children = [
      for (final child in node.children ?? const <md.Node>[]) _span(child),
    ];
    return switch (node.tag) {
      'strong' => TextSpan(
        style: const TextStyle(
          fontWeight: FontWeight.w700,
          color: TokenColors.textPrimary,
        ),
        children: children,
      ),
      'em' => TextSpan(
        style: const TextStyle(
          fontStyle: FontStyle.italic,
          color: TokenColors.textMuted,
        ),
        children: children,
      ),
      'del' => TextSpan(
        style: const TextStyle(decoration: TextDecoration.lineThrough),
        children: children,
      ),
      'a' => TextSpan(
        style: const TextStyle(
          decoration: TextDecoration.underline,
          color: TokenColors.accentLight,
        ),
        children: children,
      ),
      'code' => TextSpan(
        text: node.textContent,
        style: const TextStyle(fontFamily: 'monospace'),
      ),
      'br' => const TextSpan(text: '\n'),
      _ => TextSpan(
        children: children,
        text: children.isEmpty ? node.textContent : null,
      ),
    };
  }
}

/// A table's status cell as a pill: its words (and emoji) in the status
/// colour over a 14% tint with a 50% edge, as the `BudgetCard` pill.
class _StatusChip extends StatelessWidget {
  const _StatusChip(this.text);

  final String text;

  /// The longest status, in characters, that sits beside a row's title.
  static const _besideMax = 16;

  /// Whether [text] is short enough to sit beside a row's title.
  static bool fitsBeside(String text) => text.trim().runes.length <= _besideMax;

  @override
  Widget build(BuildContext context) {
    final colour = (CoachStatus.of(text) ?? CoachStatus.unknown).colour;
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s8,
        vertical: TokenSpace.s4,
      ),
      decoration: BoxDecoration(
        color: colour.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        border: Border.all(color: colour.withValues(alpha: 0.5)),
      ),
      child: Text(
        text.trim(),
        style: TokenText.caption.copyWith(
          fontWeight: FontWeight.w600,
          color: colour,
        ),
      ),
    );
  }
}
