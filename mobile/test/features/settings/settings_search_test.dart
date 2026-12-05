import 'package:flutter_test/flutter_test.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:relentless/features/settings/structure/settings_search.dart';

/// Search settings' matching and ranking (FR-SET-08), on made-up entries.
void main() {
  SettingsEntry entry(
    String name, {
    String? id,
    List<String> also = const [],
    String place = 'Somewhere',
    String? description,
    bool everyday = true,
    bool reachable = true,
  }) => SettingsEntry(
    id: id ?? name,
    icon: LucideIcons.settings,
    name: name,
    also: also,
    place: place,
    description: description,
    everyday: everyday,
    unreachable: reachable ? null : const Unreachable('Not now'),
  );

  List<String> names(List<SettingsHit> hits) => [
    for (final h in hits) h.entry.name,
  ];

  test('every typed word must start a word, in any field', () {
    final entries = [
      entry('Gym weights', also: ['pounds', 'kilograms']),
      entry('Body weight', place: 'Your details'),
      entry('App lock', description: 'Ask for your fingerprint'),
    ];
    expect(names(searchSettings(entries, 'gym')), ['Gym weights']);
    expect(names(searchSettings(entries, 'pou')), ['Gym weights']);
    expect(names(searchSettings(entries, 'details')), ['Body weight']);
    expect(names(searchSettings(entries, 'finger')), ['App lock']);
    expect(names(searchSettings(entries, 'gym body')), isEmpty);
    // The middle of a word doesn't match.
    expect(names(searchSettings(entries, 'ights')), isEmpty);
  });

  test('case, accents, punctuation and "&" don\'t matter', () {
    final entries = [
      entry('Café hours'),
      entry('Privacy & security'),
      entry("Something's off?"),
    ];
    expect(names(searchSettings(entries, 'CAFE')), ['Café hours']);
    expect(names(searchSettings(entries, 'privacy and')), [
      'Privacy & security',
    ]);
    expect(names(searchSettings(entries, 'somethings')), ["Something's off?"]);
  });

  test('one wrong, missing or extra letter is forgiven from four letters, '
      'in names and also-called words only', () {
    final entries = [
      entry('Reminders', description: 'Notifications each morning'),
      entry('Lock after', also: ['timeout']),
    ];
    expect(names(searchSettings(entries, 'remnders')), ['Reminders']);
    expect(names(searchSettings(entries, 'reminderz')), ['Reminders']);
    expect(names(searchSettings(entries, 'timout')), ['Lock after']);
    // Not in descriptions.
    expect(names(searchSettings(entries, 'notifcations')), isEmpty);
    // Not under four letters.
    expect(names(searchSettings(entries, 'lpck')), ['Lock after']);
    expect(names(searchSettings(entries, 'lok')), isEmpty);
  });

  test('a name match comes first, then also-called, place, description', () {
    final entries = [
      entry('Quiet hours', description: 'No sound at night'),
      entry('Rest buzz', place: 'Sound and buzz'),
      entry('Timer', also: ['sound']),
      entry('Sound'),
      entry('Rest timer sound'),
    ];
    expect(names(searchSettings(entries, 'sound')), [
      'Sound',
      'Rest timer sound',
      'Timer',
      'Rest buzz',
      'Quiet hours',
    ]);
  });

  test('ties go to what can be reached, then everyday, then the shorter '
      'name', () {
    final entries = [
      entry('Week long thing', everyday: false),
      entry('Week thing', reachable: false),
      entry('Week starts on'),
      entry('Week'),
    ];
    expect(names(searchSettings(entries, 'week')), [
      'Week',
      'Week starts on',
      'Week long thing',
      'Week thing',
    ]);
  });

  test('a match only on an also-called word says which', () {
    final hits = searchSettings([
      entry('Gym weights', also: ['plates', 'pounds']),
    ], 'pounds');
    expect(hits.single.alsoWord, 'pounds');
    expect(
      searchSettings([
        entry('Gym weights', also: ['pounds']),
      ], 'gym').single.alsoWord,
      isNull,
    );
  });

  test('the matched start of each name word is marked', () {
    final hit = searchSettings([entry('Rest timer sound')], 'tim sou').single;
    expect(hit.marks, [(5, 8), (11, 14)]);
  });

  test('at most twenty results, and nothing for an empty field', () {
    final entries = [for (var i = 0; i < 30; i++) entry('Setting $i')];
    expect(searchSettings(entries, 'setting'), hasLength(maxSettingsResults));
    expect(searchSettings(entries, '  '), isEmpty);
  });
}
