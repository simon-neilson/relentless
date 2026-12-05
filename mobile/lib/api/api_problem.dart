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

  /// What a change waiting on the phone to be sent does after this answer.
  /// It's the one rule for every queue: the gym's, the Log's and the
  /// watch's (D80). No connection, a timeout or trouble on the server keeps
  /// the change to go again later, so nothing logged is lost to a server
  /// that's starting up or briefly down.
  QueuedAnswer get queued {
    if (kind == ApiProblemKind.offline) return QueuedAnswer.retry;
    return switch (status) {
      // Not an answer from the server: something on the phone went wrong,
      // and sending it again would go the same way.
      null => QueuedAnswer.refused,
      408 || 429 => QueuedAnswer.retry,
      >= 500 => QueuedAnswer.retry,
      404 || 410 => QueuedAnswer.gone,
      409 => QueuedAnswer.conflict,
      _ => QueuedAnswer.refused,
    };
  }

  /// Why a change waiting on the phone was let go: the same thing was
  /// changed on another device first, and the server's copy is shown.
  static const changedElsewhere = ApiProblem(
    kind: ApiProblemKind.refused,
    status: 409,
    reason: changedElsewhereReason,
  );

  static const changedElsewhereReason = 'CHANGED_ELSEWHERE';

  /// A sentence for the user.
  String message(AppLocalizations l10n) => switch (kind) {
    _ when reason == changedElsewhereReason => l10n.syncChangedElsewhere,
    ApiProblemKind.offline => l10n.errorOffline,
    ApiProblemKind.refused when detail != null => detail!,
    _ => l10n.errorUnexpected,
  };

  @override
  String toString() => 'ApiProblem($kind, $status, $detail)';
}

/// What a queue does with a change after the server's answer (D80).
enum QueuedAnswer {
  /// Keep it and send it again later: no connection, a timeout, too many
  /// requests, or trouble on the server.
  retry,

  /// What it changes isn't there any more (404, 410): let it go, and take
  /// the server's copy.
  gone,

  /// It clashes with a change made elsewhere first (409): let it go, take
  /// the server's copy, and say so once.
  conflict,

  /// The server turned it down for good: let it go, say why once, and take
  /// the server's copy.
  refused,
}

enum ApiProblemKind {
  /// The server couldn't be reached.
  offline,

  /// The server answered with an error it explained.
  refused,

  /// Anything else.
  unexpected,
}
