import 'package:material_ui/material_ui.dart';

/// One thing Search settings can find (FR-SET-08): a setting, a screen, an
/// action, one of your own things, or an answer with no place. Built from
/// the places list, the server's settings and your own lists, never from a
/// particular one.
@immutable
class SettingsEntry {
  const SettingsEntry({
    required this.id,
    required this.icon,
    required this.name,
    required this.place,
    this.also = const [],
    this.description,
    this.location,
    this.value,
    this.everyday = true,
    this.unreachable,
    this.answer,
    this.settingKey,
  });

  /// Stable across runs, so recent picks can be kept as ids only.
  final String id;
  final IconData icon;

  /// The name on screen.
  final String name;

  /// Where it lives: "Notifications", "Apps & devices › Watch".
  final String place;

  /// Words it's also called.
  final List<String> also;

  /// What it does.
  final String? description;

  /// The screen to open, with `?at=` its control, or null for a setting
  /// opened in its sheet or an answer.
  final String? location;

  /// Its value now, where already loaded.
  final String? value;
  final bool everyday;

  /// Why it can't be reached now, with a fix where there is one.
  final Unreachable? unreachable;

  /// An answer with no place, for a known miss.
  final String? answer;

  /// The server setting it is, opened in the generated sheet when it has no
  /// screen of its own.
  final String? settingKey;

  bool get reachable => unreachable == null;
}

/// Why an entry can't be reached right now (FR-SET-08), and a one-tap fix.
@immutable
class Unreachable {
  const Unreachable(this.why, {this.fixLabel, this.fix});

  final String why;
  final String? fixLabel;
  final VoidCallback? fix;
}

/// A found entry, with how it matched.
@immutable
class SettingsHit {
  const SettingsHit(this.entry, this.tier, this.marks, {this.alsoWord});

  final SettingsEntry entry;

  /// 0 the name starts with the words, 1 a name word, 2 an also-called word,
  /// 3 the place, 4 the description.
  final int tier;

  /// Spans of [SettingsEntry.name] to mark, as (start, end).
  final List<(int, int)> marks;

  /// The also-called word that matched, when only one did.
  final String? alsoWord;
}

/// The most results shown.
const maxSettingsResults = 20;

/// Search's matching (FR-SET-08). Lower case, accents and punctuation
/// dropped, "&" read as "and". Every typed word must start a word in the
/// name, also-called words, place or description; words of four letters or
/// more forgive one wrong, missing or extra letter, in names and also-called
/// words only. A name match first, then also-called, place and description;
/// ties go to what can be reached, then everyday, then the shorter name.
List<SettingsHit> searchSettings(List<SettingsEntry> entries, String query) {
  final words = searchWords(query);
  if (words.isEmpty) return const [];
  final hits = <SettingsHit>[];
  for (final entry in entries) {
    final hit = _match(entry, words);
    if (hit != null) hits.add(hit);
  }
  hits.sort((a, b) {
    final byTier = a.tier.compareTo(b.tier);
    if (byTier != 0) return byTier;
    if (a.entry.reachable != b.entry.reachable) {
      return a.entry.reachable ? -1 : 1;
    }
    if (a.entry.everyday != b.entry.everyday) return a.entry.everyday ? -1 : 1;
    return a.entry.name.length.compareTo(b.entry.name.length);
  });
  return hits.take(maxSettingsResults).toList();
}

SettingsHit? _match(SettingsEntry entry, List<String> words) {
  final fields = (
    name: searchWords(entry.name),
    also: [for (final a in entry.also) searchWords(a)],
    place: searchWords(entry.place),
    description: searchWords(entry.description ?? ''),
  );
  var worst = 0;
  String? alsoWord;
  for (final (i, word) in words.indexed) {
    final found = _wordTier(word, first: i == 0, fields);
    if (found == null) return null;
    final (tier, alsoIndex) = found;
    if (alsoIndex != null) alsoWord ??= entry.also[alsoIndex];
    if (tier > worst) worst = tier;
  }
  // A name match beats the rest, so the whole entry ranks by its weakest
  // word.
  final marks = _marks(entry.name, words);
  return SettingsHit(
    entry,
    worst,
    marks,
    alsoWord: worst == 2 ? alsoWord : null,
  );
}

/// An entry's words, by field.
typedef _Fields = ({
  List<String> name,
  List<List<String>> also,
  List<String> place,
  List<String> description,
});

/// How well one typed [word] matches: its tier, and the also-called phrase
/// it matched, if any; null when it matches nothing.
(int, int?)? _wordTier(String word, _Fields fields, {required bool first}) {
  bool starts(String w) => w.startsWith(word);
  bool near(String w) => _nearPrefix(word, w);
  final name = fields.name;
  if (name.any(starts)) {
    return (first && name.first.startsWith(word) ? 0 : 1, null);
  }
  if (_alsoMatch(fields.also, starts) case final index?) return (2, index);
  if (fields.place.any(starts)) return (3, null);
  if (fields.description.any(starts)) return (4, null);
  if (word.length < 4) return null;
  if (name.any(near)) return (1, null);
  if (_alsoMatch(fields.also, near) case final index?) return (2, index);
  return null;
}

/// The first also-called phrase with a word that [matches], or null.
int? _alsoMatch(List<List<String>> also, bool Function(String) matches) {
  for (final (index, words) in also.indexed) {
    if (words.any(matches)) return index;
  }
  return null;
}

/// Lower case, accents dropped, "&" as "and", split on anything that isn't
/// a letter or digit.
List<String> searchWords(String text) {
  final lower = text.toLowerCase().replaceAll('&', ' and ');
  final plain = StringBuffer();
  for (final rune in lower.runes) {
    final c = String.fromCharCode(rune);
    plain.write(_accents[c] ?? c);
  }
  return plain
      .toString()
      .split(RegExp(r'[^a-z0-9]+'))
      .where((w) => w.isNotEmpty)
      .toList();
}

const _accents = {
  'à': 'a', 'á': 'a', 'â': 'a', 'ä': 'a', 'ã': 'a', 'å': 'a', //
  'è': 'e', 'é': 'e', 'ê': 'e', 'ë': 'e', //
  'ì': 'i', 'í': 'i', 'î': 'i', 'ï': 'i', //
  'ò': 'o', 'ó': 'o', 'ô': 'o', 'ö': 'o', 'õ': 'o', 'ø': 'o', //
  'ù': 'u', 'ú': 'u', 'û': 'u', 'ü': 'u', //
  'ç': 'c', 'ñ': 'n', 'ý': 'y', 'ÿ': 'y', 'ß': 'ss', 'æ': 'ae', 'œ': 'oe',
  '’': '', "'": '',
};

/// Whether [word] is within one wrong, missing or extra letter of the start
/// of [target].
bool _nearPrefix(String word, String target) {
  for (final length in [word.length - 1, word.length, word.length + 1]) {
    if (length < 1 || length > target.length) continue;
    if (_withinOne(word, target.substring(0, length))) return true;
  }
  return false;
}

bool _withinOne(String a, String b) {
  if ((a.length - b.length).abs() > 1) return false;
  var i = 0;
  var j = 0;
  var edits = 0;
  while (i < a.length && j < b.length) {
    if (a[i] == b[j]) {
      i++;
      j++;
      continue;
    }
    if (++edits > 1) return false;
    if (a.length > b.length) {
      i++;
    } else if (b.length > a.length) {
      j++;
    } else {
      i++;
      j++;
    }
  }
  return edits + (a.length - i) + (b.length - j) <= 1;
}

/// The spans of [name] whose words start with a typed word.
List<(int, int)> _marks(String name, List<String> words) {
  final marks = <(int, int)>[];
  for (final match in RegExp(
    r'[\p{L}\p{N}]+',
    unicode: true,
  ).allMatches(name)) {
    final plain = searchWords(match[0]!);
    if (plain.isEmpty) continue;
    for (final word in words) {
      if (plain.first.startsWith(word)) {
        final end = match.start + word.length.clamp(0, match[0]!.length);
        marks.add((match.start, end));
        break;
      }
    }
  }
  return marks;
}
