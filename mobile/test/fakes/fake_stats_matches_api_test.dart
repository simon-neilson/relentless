import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

import '../helpers/fake_backend.dart';
import '../helpers/recorded.dart';

/// FakeStats keeps its own made-up figures, laid out like the design canvas
/// so the screens and goldens have something to show. Its answers still have
/// to come in the API's shape: each request the backend recorded over a
/// made-up history (recorded.dart, scenario "stats") is sent to the fake,
/// and every field the API answered with has to be there, and nothing else,
/// with the same kind of value. A field that's null or a list that's empty on
/// either side says nothing about what it holds, so it isn't compared.
void main() {
  test(
    "FakeStats answers in the API's shape (Today, Trends, Show the working)",
    () async {
      final backend = FakeBackend();
      final problems = <String>[];
      for (final exchange in Recorded('stats').exchanges) {
        final uri = Uri.parse(exchange.path);
        final answer = await backend.fetch(
          RequestOptions(
            method: exchange.method,
            path: uri.path,
            queryParameters: {
              for (final MapEntry(:key, :value)
                  in uri.queryParametersAll.entries)
                key: value.length == 1
                    ? value.single
                    : ListParam(value, ListFormat.multiCompatible),
            },
            data: exchange.body,
            headers: {'Authorization': 'Bearer access'},
          ),
          null,
          null,
        );
        final text = await utf8.decodeStream(answer.stream);
        final what = '${exchange.method} ${exchange.path}';
        if (answer.statusCode != exchange.status) {
          problems.add('$what: ${answer.statusCode}, not ${exchange.status}');
          continue;
        }
        _compare(
          _merged(exchange.response),
          _merged(text.isEmpty ? null : jsonDecode(text)),
          what,
          problems,
        );
      }
      expect(problems, isEmpty, reason: problems.join('\n'));
    },
  );
}

/// [json] with each list's items folded into one, every field any of them
/// has, so a field one item leaves null is still known.
Object? _merged(Object? json) => switch (json) {
  final Map<String, Object?> map => {
    for (final MapEntry(:key, :value) in map.entries) key: _merged(value),
  },
  final List<Object?> list => [
    if (list.isNotEmpty) list.map(_merged).reduce(_fold),
  ],
  _ => json,
};

Object? _fold(Object? a, Object? b) => switch ((a, b)) {
  (null, _) => b,
  (_, null) => a,
  (final Map<String, Object?> x, final Map<String, Object?> y) => {
    for (final key in {...x.keys, ...y.keys}) key: _fold(x[key], y[key]),
  },
  (final List<Object?> x, final List<Object?> y) => [
    if (x.isNotEmpty || y.isNotEmpty) [...x, ...y].reduce(_fold),
  ],
  _ => a,
};

/// A map keyed by data (dates, metric keys) rather than by field names.
bool _keyedByData(Map<String, Object?> map) =>
    map.keys.any((key) => !RegExp(r'^[a-zA-Z][a-zA-Z0-9_]*$').hasMatch(key));

String _kind(Object? value) => switch (value) {
  Map() => 'an object',
  List() => 'a list',
  num() => 'a number',
  String() => 'text',
  bool() => 'true or false',
  _ => 'null',
};

void _compare(Object? api, Object? fake, String at, List<String> problems) {
  if (api == null || fake == null) return;
  switch ((api, fake)) {
    case (final Map<String, Object?> a, final Map<String, Object?> f)
        when _keyedByData(a) || _keyedByData(f):
      final values = [...a.values, ...f.values];
      if (a.isNotEmpty && f.isNotEmpty) {
        _compare(
          a.values.reduce(_fold),
          f.values.reduce(_fold),
          '$at{…}',
          problems,
        );
      }
      values.clear();
    case (final Map<String, Object?> a, final Map<String, Object?> f):
      for (final key in a.keys) {
        if (!f.containsKey(key)) {
          problems.add('$at.$key: the API sends it, the fake does not');
        } else {
          _compare(a[key], f[key], '$at.$key', problems);
        }
      }
      for (final key in f.keys) {
        if (!a.containsKey(key)) {
          problems.add('$at.$key: the fake sends it, the API does not');
        }
      }
    case (final List<Object?> a, final List<Object?> f):
      if (a.isNotEmpty && f.isNotEmpty) {
        _compare(a.single, f.single, '$at[]', problems);
      }
    default:
      if (_kind(api) != _kind(fake)) {
        problems.add(
          '$at: the API sends ${_kind(api)}, the fake ${_kind(fake)}',
        );
      }
  }
}
