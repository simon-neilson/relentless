import 'package:dio/dio.dart';

import '../core/problems/problem_reporter.dart';

/// Reports every API request that failed (SPEC FR-ADM-15): no answer, a
/// timeout, a server error or a refusal. A sign-in renewal (401), a locked key
/// (423) and a cancelled request aren't problems, and the problem reports'
/// own request is never reported, so a failure there can't loop.
class ProblemInterceptor extends Interceptor {
  static const reportsPath = '/api/v1/me/problems';

  @override
  void onError(DioException err, ErrorInterceptorHandler handler) {
    final status = err.response?.statusCode;
    final path = err.requestOptions.path;
    final skip =
        err.type == DioExceptionType.cancel ||
        status == 401 ||
        status == 423 ||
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
