import 'dart:convert';
import 'dart:io';

/// What the real API answered, recorded by the backend for the phone's fakes
/// (backend PhoneFixturesIntegrationTest, files in test/fixtures/api/). The
/// fakes take their data from these rather than from hand-typed copies, so
/// they can't drift from the API: when the API changes, the backend's test
/// fails until `tool/record_api_fixtures.sh` records it again, and then the
/// phone tests run against what it answers now.
///
/// Every account in them is made up. Ids read `00000000-0000-4000-8000-…` in
/// the order first seen, and dates read as if recorded on 29 Nov 2026.
class Recorded {
  Recorded._(this.exchanges);

  /// The scenario recorded in test/fixtures/api/[name].json.
  factory Recorded(String name) => Recorded._([
    for (final exchange
        in (_files.putIfAbsent(name, () => _read(name)) as List))
      RecordedExchange._(exchange as Map<String, Object?>),
  ]);

  static final _files = <String, Object?>{};

  static Object? _read(String name) {
    final file = File('test/fixtures/api/$name.json');
    final scenario = jsonDecode(file.readAsStringSync()) as Map;
    return scenario['exchanges'];
  }

  final List<RecordedExchange> exchanges;

  /// The [nth] exchange (from 0) sent to [key], such as `GET /api/v1/me`, or
  /// `PUT /api/v1/context/coverage/…/items/` for paths that start with it.
  RecordedExchange exchange(String key, {int nth = 0}) {
    final found = [
      for (final exchange in exchanges)
        if (exchange.key == key ||
            (key.endsWith('/') && exchange.key.startsWith(key)))
          exchange,
    ];
    if (nth >= found.length) {
      throw StateError('No recorded exchange $nth for $key');
    }
    return found[nth];
  }

  /// A fresh copy of what the [nth] request to [key] answered, for a fake to
  /// serve and change.
  Map<String, Object?> response(String key, {int nth = 0}) =>
      copy(exchange(key, nth: nth).response)! as Map<String, Object?>;

  /// A deep copy of decoded JSON, with maps and lists a test can change.
  static Object? copy(Object? json) => switch (json) {
    final Map<String, Object?> map => {
      for (final MapEntry(:key, :value) in map.entries) key: copy(value),
    },
    final List<Object?> list => [for (final item in list) copy(item)],
    _ => json,
  };
}

/// One request the backend sent and what came back.
class RecordedExchange {
  RecordedExchange._(Map<String, Object?> json)
    : method = json['method']! as String,
      path = json['path']! as String,
      body = json['body'],
      status = json['status']! as int,
      response = json['response'];

  final String method;

  /// With any query, such as `/api/v1/days?from=2026-11-01`.
  final String path;

  /// The request's JSON body, or null.
  final Object? body;
  final int status;

  /// The response's JSON body, or null when it was empty.
  final Object? response;

  String get key => '$method ${path.split('?').first}';
}
