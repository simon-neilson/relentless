import 'package:dio/dio.dart';

import '../core/problems/problem_reporter.dart';

/// Reports every API request that failed (SPEC FR-ADM-15): no answer, a
/// timeout, a server error or a refusal. A sign-in renewal (401), a locked key
/// (423) and a cancelled request aren't problems, and the problem reports'
/// own request is never reported, so a failure there can't loop. Nor is a 404
/// from a read whose 404 means "not for you": a profile only some people have,
/// or a part of the app that's switched off ([notOffered]).
class ProblemInterceptor extends Interceptor {
  static const reportsPath = '/api/v1/me/problems';

  /// Reads answered 404 when the person has none, or the part is off: the
  /// manager profile (only managers have one), the person's Sharing (404
  /// while sharing is off) and Money's settings (404 while Money isn't
  /// offered). The screens read 404 as "none".
  static const notOffered = {
    '/api/v1/me/manager',
    '/api/v1/me/shares',
    '/api/v1/money/settings',
  };

  @override
  void onError(DioException err, ErrorInterceptorHandler handler) {
    final status = err.response?.statusCode;
    final path = err.requestOptions.path;
    final skip =
        err.type == DioExceptionType.cancel ||
        status == 401 ||
        status == 423 ||
        (status == 404 &&
            err.requestOptions.method == 'GET' &&
            notOffered.any(path.endsWith)) ||
        path.endsWith(reportsPath) ||
        path.contains('/actuator/');
    if (!skip) {
      ProblemReporter.report(
        ProblemKind.request,
        method: err.requestOptions.method,
        route: path,
        status: status,
        message: 'DioException ${err.type.name}',
      );
    }
    handler.next(err);
  }
}
