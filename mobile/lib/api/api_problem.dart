import 'package:dio/dio.dart';

import '../l10n/app_localizations.dart';

/// Why an API call failed, ready to show to the user.
///
/// The backend reports errors as RFC 9457 problem details. Validation errors
/// add an `errors` list of `{field, message}` (SPEC §8.5).
class ApiProblem implements Exception {
  const ApiProblem({
    required this.kind,
    this.status,
    this.detail,
    this.reason,
    this.fieldErrors = const {},
  });

  factory ApiProblem.from(Object error) {
    if (error is ApiProblem) return error;
    if (error is! DioException) {
      return const ApiProblem(kind: ApiProblemKind.unexpected);
    }

    final response = error.response;
    if (response == null) {
      return const ApiProblem(kind: ApiProblemKind.offline);
    }
    final body = response.data;
    if (body is! Map) {
      return ApiProblem(
        kind: ApiProblemKind.unexpected,
        status: response.statusCode,
      );
    }
    return ApiProblem(
      kind: ApiProblemKind.refused,
      status: response.statusCode,
      detail: body['detail'] as String?,
      reason: body['reason'] as String?,
      fieldErrors: {
        for (final error in (body['errors'] as List<dynamic>? ?? const []))
          if (error case {
            'field': final String field,
            'message': final String message,
          })
            field: message,
      },
    );
  }

  final ApiProblemKind kind;
  final int? status;

  /// The server's explanation, written for people.
  final String? detail;

  /// A code for why it was refused, when the endpoint gives one, such as a
  /// body photo's UNCLEAR_POSE.
  final String? reason;

  /// Messages for individual request fields, by field name.
  final Map<String, String> fieldErrors;

  /// The server answered that what was asked about isn't there (404).
  bool get notFound => kind != ApiProblemKind.offline && status == 404;

  /// A sentence for the user.
  String message(AppLocalizations l10n) => switch (kind) {
    ApiProblemKind.offline => l10n.errorOffline,
    ApiProblemKind.refused when detail != null => detail!,
    _ => l10n.errorUnexpected,
  };

  @override
  String toString() => 'ApiProblem($kind, $status, $detail)';
}

enum ApiProblemKind {
  /// The server couldn't be reached.
  offline,

  /// The server answered with an error it explained.
  refused,

  /// Anything else.
  unexpected,
}
