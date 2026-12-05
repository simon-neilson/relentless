import 'dart:convert';
import 'dart:io';

/// The backend's OpenAPI spec, for filling in what a made-up response leaves
/// out.
///
/// The API marks every field the server always sends as required, and the
/// generated client reads those fields as non-null. A test that checks one
/// rule needn't spell out every other field: [completeResponse] and [apiJson]
/// fill each required field it left out, or set to null where the API never
/// sends null, with a plain value (empty text, 0,
/// false, an empty list, the first value of an enum), all the way down. The
/// fields a test does give are kept as they are.
class ApiSpec {
  ApiSpec._(Map<String, Object?> spec)
    : _schemas = _map(_map(spec['components'])['schemas']),
      _routes = [
        for (final MapEntry(key: path, value: operations) in _map(
          spec['paths'],
        ).entries)
          for (final MapEntry(key: method, value: operation) in _map(
            operations,
          ).entries)
            if (operation is Map<String, Object?>)
              _Route(method.toUpperCase(), path, operation),
      ]..sort((a, b) => a.templates.compareTo(b.templates));

  /// The committed spec. Tests run in `mobile/`.
  static final instance = ApiSpec._(
    _map(jsonDecode(File('../backend/openapi.json').readAsStringSync())),
  );

  final Map<String, Object?> _schemas;
  final List<_Route> _routes;

  /// [body] with every required field it lacks filled in, by the schema of
  /// the response to [method] [path] with [status]. Unchanged when the spec
  /// has no such response.
  Object? completeResponse(
    String method,
    String path,
    int status,
    Object? body,
  ) {
    for (final route in _routes) {
      if (route.method != method || !route.pattern.hasMatch(path)) continue;
      final responses = _map(route.operation['responses']);
      final answer = _map(responses['$status'] ?? responses['default']);
      for (final media in _map(answer['content']).values) {
        final schema = _map(media)['schema'];
        if (schema != null) return _complete(body, _map(schema));
      }
      return body;
    }
    return body;
  }

  /// [json] with every required field of the [schema] it lacks filled in.
  Map<String, Object?> json(String schema, Map<String, Object?> json) =>
      _complete(json, {r'$ref': '#/components/schemas/$schema'})
          as Map<String, Object?>;

  Object? _complete(Object? value, Map<String, Object?> schema) {
    schema = _resolve(schema);
    if (value is Map<String, Object?>) {
      final properties = _map(schema['properties']);
      final extra = schema['additionalProperties'];
      final filled = <String, Object?>{
        for (final required in (schema['required'] as List? ?? const []))
          if (value[required] == null)
            required as String: _default(_map(properties[required])),
      };
      for (final MapEntry(:key, :value) in value.entries) {
        if (value == null && filled.containsKey(key)) continue;
        final property = properties[key] ?? (extra is Map ? extra : null);
        filled[key] = property == null
            ? value
            : _complete(value, _map(property));
      }
      return filled;
    }
    if (value is List && schema['items'] != null) {
      return [for (final item in value) _complete(item, _map(schema['items']))];
    }
    return value;
  }

  Object? _default(Map<String, Object?> property) {
    final schema = _resolve(property);
    final type = property['type'] ?? schema['type'];
    if (type == 'null' || (type is List && type.contains('null'))) return null;
    if (schema['enum'] case final List<Object?> values) {
      return values.firstWhere((v) => v != null, orElse: () => null);
    }
    return switch (type) {
      'string' => switch (schema['format']) {
        'date-time' => '2026-01-01T00:00:00Z',
        'date' => '2026-01-01',
        'uuid' => '00000000-0000-4000-8000-000000000000',
        _ => '',
      },
      'integer' || 'number' => 0,
      'boolean' => false,
      'array' => <Object?>[],
      'object' || null when schema['properties'] != null => _complete(
        <String, Object?>{},
        schema,
      ),
      'object' => <String, Object?>{},
      _ => null,
    };
  }

  Map<String, Object?> _resolve(Map<String, Object?> schema) {
    if (schema[r'$ref'] case final String ref) {
      return _map(_schemas[ref.substring(ref.lastIndexOf('/') + 1)]);
    }
    return schema;
  }

  static Map<String, Object?> _map(Object? value) =>
      value is Map<String, Object?> ? value : const {};
}

/// [json] with every required field of the API's [schema] filled in, for a
/// test that builds a response with only the fields it reads.
Map<String, Object?> apiJson(String schema, Map<String, Object?> json) =>
    ApiSpec.instance.json(schema, json);

class _Route {
  _Route(this.method, String path, this.operation)
    : pattern = RegExp(
        '^${path.split(_template).map(RegExp.escape).join('[^/]+')}\$',
      ),
      templates = _template.allMatches(path).length;

  static final _template = RegExp(r'\{[^/}]+\}');

  final String method;
  final RegExp pattern;
  final int templates;
  final Map<String, Object?> operation;
}
