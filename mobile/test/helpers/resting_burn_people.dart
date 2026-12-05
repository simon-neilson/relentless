import 'dart:convert';
import 'dart:io';

/// The made-up people the server's resting burn tests explain, as the API
/// sends them: one for each situation the sheet has to read well for (someone
/// new, steady, back after a gap, an old weigh-in then this week's, a
/// weigh-in typed wrong, and so on). Every figure is invented.
///
/// Written by the backend's `RestingBurnExplainerTest`, which fails when this
/// copy is out of date and says how to regenerate it.
abstract final class RestingBurnPeople {
  static final List<Map<String, Object?>> _all = [
    for (final person in jsonDecode(
      File('test/fixtures/resting_burn_people.json').readAsStringSync(),
    ) as List<Object?>)
      person! as Map<String, Object?>,
  ];

  /// Each person's short name, such as `steady` or `first weigh-in`.
  static List<String> get ids => [for (final p in _all) '${p['id']}'];

  /// What the person has done, in their own words.
  static String who(String id) => '${_person(id)['who']}';

  /// Their resting burn explanation, as `GET /stats/explain` answers. A fresh
  /// copy each time, so a test can change it.
  static Map<String, Object?> explanation(String id) =>
      jsonDecode(jsonEncode(_person(id)['explanation']))
          as Map<String, Object?>;

  static Map<String, Object?> _person(String id) => _all.firstWhere(
    (p) => p['id'] == id,
    orElse: () => throw ArgumentError('No made-up person called "$id"'),
  );
}
