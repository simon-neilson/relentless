import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

/// Guards two things the code review of 5 Dec 2026 asked to bring down, so
/// they can only get better: screens that call the server themselves, and
/// very long build methods. Each has a list of today's cases beside this file.
void main() {
  final sources = {
    for (final file in Directory('lib').listSync(recursive: true))
      if (file is File &&
          file.path.endsWith('.dart') &&
          !file.path.endsWith('.g.dart') &&
          !file.path.contains('/generated/') &&
          !file.path.contains('/l10n/'))
        file.path.replaceAll(r'\', '/'): file.readAsStringSync(),
  };

  List<String> listed(String name) =>
      File('test/ui/$name')
          .readAsLinesSync()
          .map((line) => line.trim())
          .where((line) => line.isNotEmpty && !line.startsWith('#'))
          .toList();

  test('screens reach the server through their feature, not themselves', () {
    final widget = RegExp(
      r'_(screen|sheet|card|section|tile|page|dialog|form|view|panel)\.dart$',
    );
    final api = RegExp(r'\b(apiProvider|dioProvider)\b');
    final calling = {
      for (final MapEntry(key: path, value: text) in sources.entries)
        if (path.startsWith('lib/features/') &&
            widget.hasMatch(path) &&
            api.hasMatch(text))
          path,
    };
    final allowed = listed('api_in_widgets.txt').toSet();

    expect(
      calling.difference(allowed),
      isEmpty,
      reason:
          'Call the server from the feature\'s repository or data providers '
          '(see lib/features/sharing/sharing_repository.dart).',
    );
    expect(
      allowed.difference(calling),
      isEmpty,
      reason:
          'These no longer call the server: take them off '
          'test/ui/api_in_widgets.txt.',
    );
  });

  test('no build method grows past its budget', () {
    const limit = 120;
    final start = RegExp(
      r'^(\s*)Widget build\(BuildContext context(, WidgetRef ref)?\) \{\s*$',
    );
    final long = <String, List<int>>{};
    for (final MapEntry(key: path, value: text) in sources.entries) {
      final lines = text.split('\n');
      for (var i = 0; i < lines.length; i++) {
        final match = start.firstMatch(lines[i]);
        if (match == null) continue;
        final end = '${match.group(1)}}';
        for (var j = i + 1; j < lines.length; j++) {
          if (lines[j] == end) {
            if (j - i > limit) (long[path] ??= []).add(j - i);
            break;
          }
        }
      }
    }
    final budget = <String, List<int>>{};
    for (final line in listed('long_builds.txt')) {
      final parts = line.split(RegExp(r'\s+'));
      (budget[parts[0]] ??= []).add(int.parse(parts[1]));
    }

    final over = <String>[];
    for (final MapEntry(key: path, value: lengths) in long.entries) {
      final allowed = [...?budget[path]]..sort((a, b) => b.compareTo(a));
      final now = [...lengths]..sort((a, b) => b.compareTo(a));
      for (var k = 0; k < now.length; k++) {
        if (k >= allowed.length || now[k] > allowed[k]) {
          over.add('$path: a build of ${now[k]} lines');
        }
      }
    }
    expect(
      over,
      isEmpty,
      reason:
          'Split long builds into widgets (limit $limit lines, or the '
          'figure in test/ui/long_builds.txt).',
    );
  });
}
