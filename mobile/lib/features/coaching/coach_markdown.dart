import 'package:markdown/markdown.dart' as md;
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';

/// A chart the coaching text embeds, from a `{{chart:kind from=… to=…}}` line.
class ChartMarker {
  const ChartMarker(this.kind, this.from, this.to);
  final String kind;
  final String? from;
  final String? to;
}

/// Coaching text as formatted Markdown, with the markers the coach writes
/// (SPEC FR-COACH-06, FR-COACH-01):
///
/// - `{{stat:s1}}` after a figure becomes a small tappable reference that
///   shows the stat behind it;
/// - `{{ctx:nutrition}}` becomes a small "from your context" reference;
/// - a `{{chart:…}}` line becomes the chart [chartBuilder] draws.
///
/// It looks like the app's [MarkdownText], which stays free of coach markers.
class CoachMarkdown extends StatelessWidget {
  const CoachMarkdown(
    this.source, {
    super.key,
    required this.onStat,
    required this.chartBuilder,
    this.statNumber,
  });

  final String source;

  /// Called with the ids of the stats behind a tapped reference.
  final void Function(List<String> ids) onStat;

  final Widget Function(ChartMarker chart) chartBuilder;

  /// The number shown for a stat id, such as 1 for the first stat cited.
  final int Function(String id)? statNumber;

  static final _chartLine = RegExp(
    r'^\s*\{\{chart:([a-z0-9-]+)([^{}\n]*)\}\}\s*$',
  );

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
    final renderer = _Renderer(
      onStat: onStat,
      statNumber: statNumber,
      l10n: AppLocalizations.of(context),
    );
    final all = parts(source);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final (index, part) in all.indexed) ...[
          if (index > 0) const SizedBox(height: TokenSpace.s12),
          if (part is ChartMarker)
            chartBuilder(part)
          else
            renderer.document(part as String),
        ],
      ],
    );
  }
}

class _StatSyntax extends md.InlineSyntax {
  _StatSyntax() : super(r'\{\{stat:([a-z0-9,\s]+)\}\}');

  @override
  bool onMatch(md.InlineParser parser, Match match) {
    parser.addNode(
      md.Element.empty('stat')
        ..attributes['ids'] = match.group(1)!.replaceAll(' ', ''),
    );
    return true;
  }
}

class _ContextSyntax extends md.InlineSyntax {
  _ContextSyntax() : super(r'\{\{ctx:([a-z0-9_]+)\}\}');

  @override
  bool onMatch(md.InlineParser parser, Match match) {
    parser.addNode(
      md.Element.empty('ctx')..attributes['type'] = match.group(1)!,
    );
    return true;
  }
}

class _Renderer {
  _Renderer({
    required this.onStat,
    required this.statNumber,
    required this.l10n,
  });

  final void Function(List<String> ids) onStat;
  final int Function(String id)? statNumber;
  final AppLocalizations l10n;

  static const _blockTags = {
    'p', 'ul', 'ol', 'pre', 'blockquote', 'table', 'hr', //
    'h1', 'h2', 'h3', 'h4', 'h5', 'h6',
  };

  Widget document(String source) {
    final document = md.Document(
      extensionSet: md.ExtensionSet.gitHubFlavored,
      inlineSyntaxes: [_StatSyntax(), _ContextSyntax()],
      encodeHtml: false,
    );
    return _blocks(document.parse(source));
  }

  Widget _blocks(List<md.Node> nodes) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      for (final (index, node) in nodes.indexed) ...[
        if (index > 0) const SizedBox(height: TokenSpace.s10),
        _block(node),
      ],
    ],
  );

  Widget _block(md.Node node) {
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
      'blockquote' => Padding(
        padding: const EdgeInsets.only(left: TokenSpace.s12),
        child: _blocks(children),
      ),
      'hr' => const Divider(height: TokenSpace.s16),
      _ => Text.rich(_inline(children), style: TokenText.body),
    };
  }

  Widget _heading(List<md.Node> children, TextStyle style) => Semantics(
    header: true,
    child: Text.rich(_inline(children), style: style),
  );

  Widget _list(List<md.Node> items, String Function(int index) marker) =>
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

  Widget _listItem(md.Node item) {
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

  TextSpan _inline(List<md.Node> nodes) =>
      TextSpan(children: [for (final node in nodes) _span(node)]);

  InlineSpan _span(md.Node node) {
    if (node is! md.Element) return TextSpan(text: node.textContent);
    final children = [
      for (final child in node.children ?? const <md.Node>[]) _span(child),
    ];
    return switch (node.tag) {
      'stat' => _statChip(node.attributes['ids']!.split(',')),
      'ctx' => _contextChip(),
      'strong' => TextSpan(
        style: const TextStyle(fontWeight: FontWeight.w600),
        children: children,
      ),
      'em' => TextSpan(
        style: const TextStyle(fontStyle: FontStyle.italic),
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

  InlineSpan _statChip(List<String> ids) {
    final label = ids
        .map(
          (id) => statNumber?.call(id).toString() ?? id.replaceFirst('s', ''),
        )
        .join(',');
    return WidgetSpan(
      alignment: PlaceholderAlignment.middle,
      child: Padding(
        padding: const EdgeInsets.only(left: TokenSpace.s4),
        child: Semantics(
          button: true,
          label: l10n.coachStatReference,
          excludeSemantics: true,
          child: InkWell(
            onTap: () => onStat(ids),
            borderRadius: BorderRadius.circular(TokenRadius.chip),
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
              decoration: BoxDecoration(
                color: TokenColors.surfacePill,
                borderRadius: BorderRadius.circular(TokenRadius.chip),
                border: Border.all(
                  color: TokenColors.accentLight,
                  width: TokenColors.borderGlassWidth,
                ),
              ),
              child: Text(
                label,
                style: TokenText.caption.copyWith(
                  color: TokenColors.accentLight,
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  InlineSpan _contextChip() => WidgetSpan(
    alignment: PlaceholderAlignment.middle,
    child: Padding(
      padding: const EdgeInsets.only(left: TokenSpace.s4),
      child: Semantics(
        label: l10n.coachContextReference,
        excludeSemantics: true,
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
          decoration: BoxDecoration(
            color: TokenColors.surfacePill,
            borderRadius: BorderRadius.circular(TokenRadius.chip),
          ),
          child: Text(
            l10n.coachContextChip,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ),
      ),
    ),
  );
}
