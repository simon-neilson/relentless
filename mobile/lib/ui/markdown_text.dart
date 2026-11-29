import 'package:markdown/markdown.dart' as md;
import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// Markdown shown as formatted text (FR-CTX-10, reading view): headings,
/// paragraphs, bulleted and numbered lists, checklists, tables, quotes, bold,
/// italic and code. Links are underlined but not followed. Anything else is
/// shown as its plain text.
class MarkdownText extends StatelessWidget {
  const MarkdownText(this.source, {super.key});

  final String source;

  static const _blockTags = {
    'p',
    'ul',
    'ol',
    'pre',
    'blockquote',
    'table',
    'hr',
    'h1',
    'h2',
    'h3',
    'h4',
    'h5',
    'h6',
  };

  @override
  Widget build(BuildContext context) {
    final document = md.Document(
      extensionSet: md.ExtensionSet.gitHubFlavored,
      // The text goes into Text widgets, not HTML, so it needs no escaping.
      encodeHtml: false,
    );
    return _blocks(document.parse(source));
  }

  static Widget _blocks(List<md.Node> nodes) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      for (final (index, node) in nodes.indexed) ...[
        if (index > 0) const SizedBox(height: TokenSpace.s10),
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
      'h3' || 'h4' || 'h5' || 'h6' => _heading(
        children,
        TokenText.body.copyWith(fontWeight: FontWeight.w600),
      ),
      'p' => Text.rich(_inline(children), style: TokenText.body),
      'ul' => _list(children, (_) => '•'),
      'ol' => _list(children, (index) => '${index + 1}.'),
      'blockquote' => DecoratedBox(
        decoration: const BoxDecoration(
          border: Border(
            left: BorderSide(color: TokenColors.borderGlass, width: 3),
          ),
        ),
        child: Padding(
          padding: const EdgeInsets.only(left: TokenSpace.s12),
          child: _blocks(children),
        ),
      ),
      'pre' => Text(
        node.textContent.trimRight(),
        style: TokenText.bodyS.copyWith(fontFamily: 'monospace'),
      ),
      'table' => _table(node),
      'hr' => const Divider(height: TokenSpace.s16),
      _ => Text(node.textContent, style: TokenText.body),
    };
  }

  static Widget _heading(List<md.Node> children, TextStyle style) => Semantics(
    header: true,
    child: Text.rich(_inline(children), style: style),
  );

  static Widget _list(List<md.Node> items, String Function(int index) marker) =>
      Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final (index, item) in items.indexed)
            Padding(
              padding: EdgeInsets.only(top: index == 0 ? 0 : TokenSpace.s4),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  SizedBox(
                    width: TokenSpace.s24,
                    child: Text(marker(index), style: TokenText.body),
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
      crossAxisAlignment: CrossAxisAlignment.start,
      children: parts,
    );
  }

  static Widget _table(md.Element table) {
    final rows = <TableRow>[];
    for (final part in table.children ?? const <md.Node>[]) {
      if (part is! md.Element) continue;
      final header = part.tag == 'thead';
      for (final row in part.children ?? const <md.Node>[]) {
        if (row is! md.Element) continue;
        rows.add(
          TableRow(
            children: [
              for (final cell in row.children ?? const <md.Node>[])
                Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: TokenSpace.s10,
                    vertical: TokenSpace.s8,
                  ),
                  child: Text.rich(
                    _inline(
                      cell is md.Element
                          ? cell.children ?? const <md.Node>[]
                          : [cell],
                    ),
                    style: header
                        ? TokenText.bodyS.copyWith(fontWeight: FontWeight.w600)
                        : TokenText.bodyS,
                  ),
                ),
            ],
          ),
        );
      }
    }
    if (rows.isEmpty) return const SizedBox.shrink();
    // A wide table scrolls sideways instead of squeezing its columns.
    return SingleChildScrollView(
      scrollDirection: Axis.horizontal,
      child: Table(
        defaultColumnWidth: const IntrinsicColumnWidth(),
        border: TableBorder.all(
          color: TokenColors.borderGlass,
          width: TokenColors.borderGlassWidth,
        ),
        children: rows,
      ),
    );
  }

  static TextSpan _inline(List<md.Node> nodes) =>
      TextSpan(children: [for (final node in nodes) _span(node)]);

  static InlineSpan _span(md.Node node) {
    if (node is! md.Element) return TextSpan(text: node.textContent);
    final children = [
      for (final child in node.children ?? const <md.Node>[]) _span(child),
    ];
    return switch (node.tag) {
      'strong' => TextSpan(
        style: const TextStyle(fontWeight: FontWeight.w600),
        children: children,
      ),
      'em' => TextSpan(
        style: const TextStyle(fontStyle: FontStyle.italic),
        children: children,
      ),
      'del' => TextSpan(
        style: const TextStyle(decoration: TextDecoration.lineThrough),
        children: children,
      ),
      'a' => TextSpan(
        style: const TextStyle(decoration: TextDecoration.underline),
        children: children,
      ),
      'code' => TextSpan(
        text: node.textContent,
        style: const TextStyle(fontFamily: 'monospace'),
      ),
      'br' => const TextSpan(text: '\n'),
      // A checklist item's box.
      'input' => TextSpan(
        text: node.attributes.containsKey('checked') ? '☑ ' : '☐ ',
      ),
      _ => TextSpan(text: node.textContent),
    };
  }
}
