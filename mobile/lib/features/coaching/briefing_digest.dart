import 'package:markdown/markdown.dart' as md;

import 'coach_markdown.dart';

/// What Today shows of a briefing (SPEC §7.4 coach card): the one line to
/// lead with and the parts the briefing covers, read from its Markdown.
///
/// The briefing usually opens with a goals table under `## 🎯 Goals`, which
/// Today's goals card already shows, so the digest never leads with a table.
/// It leads with the `>` callout, the one thing to act on today, or else the
/// first paragraph or bullet.
class BriefingDigest {
  const BriefingDigest({required this.headline, required this.topics});

  /// The lead line as inline Markdown nodes, so its bold figures keep their
  /// weight; null when the briefing has no prose to lead with.
  final List<md.Node>? headline;

  /// The briefing's `##` headings in order, without their emoji ("Goals",
  /// "Today's food"), at most [maxTopics].
  final List<String> topics;

  static const maxTopics = 4;

  /// Leading emoji, symbols and spaces, which a heading opens with.
  static final _leadingSymbols = RegExp(r'^[^\p{L}\p{N}]+', unicode: true);

  /// A `{{chart:…}}` line, which has no words to show here.
  static final _chartLine = RegExp(r'^\s*\{\{chart:[^{}\n]*\}\}\s*$');

  static BriefingDigest of(String? markdown) {
    if (markdown == null || markdown.trim().isEmpty) {
      return const BriefingDigest(headline: null, topics: []);
    }
    List<md.Node>? callout;
    List<md.Node>? prose;
    final topics = <String>[];
    final elements = CoachMarkdown.blocks(_words(markdown))
        .whereType<md.Element>();
    for (final node in elements) {
      final children = _childrenOf(node);
      if (_headings.contains(node.tag)) {
        _addTopic(topics, node);
        continue;
      }
      switch (node.tag) {
        case 'blockquote':
          callout ??= _firstInline(children);
        case 'p':
          prose ??= _wordsOrNull(children);
        case 'ul' || 'ol':
          prose ??= _firstInline(children);
      }
    }
    return BriefingDigest(headline: callout ?? prose, topics: topics);
  }

  /// The briefing without its references and chart lines.
  static String _words(String markdown) =>
      CoachMarkdown.withoutReferences(markdown)
          .split('\n')
          .where((line) => !_chartLine.hasMatch(line))
          .join('\n');

  /// Adds a heading's words, without its emoji, while there is room.
  static void _addTopic(List<String> topics, md.Element heading) {
    final topic = heading.textContent.replaceFirst(_leadingSymbols, '');
    if (topic.trim().isNotEmpty && topics.length < maxTopics) {
      topics.add(topic.trim());
    }
  }

  /// The first run of words inside a quote or list: its first paragraph,
  /// or a list item's own words.
  static List<md.Node>? _firstInline(List<md.Node> nodes) {
    final isBlocks = nodes.any(
      (n) => n is md.Element && _blockTags.contains(n.tag),
    );
    // A tight list item holds its words directly, bold lead-in and all.
    if (!isBlocks) return _wordsOrNull(nodes);
    for (final node in nodes) {
      if (node is! md.Element) continue;
      final children = node.children ?? const <md.Node>[];
      final found = switch (node.tag) {
        'p' => _wordsOrNull(children),
        'li' || 'blockquote' || 'ul' || 'ol' => _firstInline(children),
        _ => null,
      };
      if (found != null) return found;
    }
    return null;
  }

  static List<md.Node> _childrenOf(md.Element node) =>
      node.children ?? const <md.Node>[];

  static const _headings = {'h1', 'h2', 'h3', 'h4', 'h5', 'h6'};

  static const _blockTags = {
    'p', 'ul', 'ol', 'li', 'pre', 'blockquote', 'table', 'hr', //
    'h1', 'h2', 'h3', 'h4', 'h5', 'h6',
  };

  static List<md.Node>? _wordsOrNull(List<md.Node> nodes) =>
      nodes.map((n) => n.textContent).join().trim().isEmpty ? null : nodes;

  /// The lead line as plain words, for tests and screen readers.
  String? get headlineText => headline?.map((n) => n.textContent).join().trim();
}
