import 'package:dio/dio.dart';

import '../core/problems/problem_reporter.dart';
import '../core/sync/connection.dart';

/// Reports every API request that failed (SPEC FR-ADM-15): no answer, a
/// timeout, a server error or a refusal. A sign-in renewal (401), a locked key
/// (423) and a cancelled request aren't problems, and the problem reports'
/// own request is never reported, so a failure there can't loop. Nor is a 404
/// from a read whose 404 means "not for you": a profile only some people have,
/// or a part of the app that's switched off ([notOffered]).
///
/// A request that got no answer at all is reported as one **offline**
/// problem, with no route, at most once in [offlineGap]: a phone that loses
/// its connection fails every call the screen makes, and that's one problem,
/// not one per route (D82).
class ProblemInterceptor extends Interceptor {
  ProblemInterceptor({DateTime Function()? now}) : _now = now ?? DateTime.now;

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

  /// How long after an offline problem the next no-answer failure is part
  /// of the same burst.
  static const offlineGap = Duration(minutes: 1);

  /// What an offline problem says, in place of the error's type.
  static const offlineMessage = 'DioException offline';

  final DateTime Function() _now;
  DateTime? _lastOffline;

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
    if (skip) return handler.next(err);
    if (ReachabilityInterceptor.couldntConnect(err)) {
      _reportOffline();
    } else {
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

  void _reportOffline() {
    final now = _now();
    final last = _lastOffline;
    if (last != null && now.difference(last) < offlineGap) return;
    _lastOffline = now;
    ProblemReporter.report(ProblemKind.request, message: offlineMessage);
  }
}
