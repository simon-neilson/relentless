import 'package:dio/dio.dart';

/// Removes `null` values from JSON objects in responses.
///
/// The backend writes empty fields as `"grantedAt": null`, but its OpenAPI spec
/// doesn't mark them nullable, so the generated models only accept a missing
/// key. Dropping the nulls makes the two agree. This can go once the backend's
/// spec marks its nullable fields.
class NullFieldsInterceptor extends Interceptor {
  @override
  void onResponse(
    Response<dynamic> response,
    ResponseInterceptorHandler handler,
  ) {
    response.data = withoutNulls(response.data);
    handler.next(response);
  }

  static Object? withoutNulls(Object? json) => switch (json) {
    Map<String, dynamic>() => {
      for (final MapEntry(:key, :value) in json.entries)
        if (value != null) key: withoutNulls(value),
    },
    List<dynamic>() => [for (final item in json) withoutNulls(item)],
    _ => json,
  };
}
