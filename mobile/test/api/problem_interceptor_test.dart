import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/problem_interceptor.dart';
import 'package:relentless/core/problems/problem_reporter.dart';

/// Which failed requests are reported as problems (FR-ADM-15).
void main() {
  late ProblemReporter reporter;

  setUp(() {
    reporter = ProblemReporter(
      send: (_) async {},
      screen: () => '/today',
      canSend: () => true,
      every: const Duration(hours: 1),
    );
    ProblemReporter.current = reporter;
  });

  tearDown(() {
    ProblemReporter.current = null;
    reporter.dispose();
  });

  void fail(String method, String path, int status) {
    final options = RequestOptions(method: method, path: path);
    final handler = _PassOn();
    ProblemInterceptor().onError(
      DioException(
        requestOptions: options,
        response: Response(requestOptions: options, statusCode: status),
        type: DioExceptionType.badResponse,
      ),
      handler,
    );
  }

  test('a 404 meaning "you have none" is not a problem', () {
    fail('GET', '/api/v1/me/manager', 404);
    fail('GET', '/api/v1/me/shares', 404);
    fail('GET', '/api/v1/money/settings', 404);

    expect(reporter.waiting, isEmpty);
  });

  test('other failures on those paths, and other 404s, still are', () {
    fail('GET', '/api/v1/me/manager', 500);
    fail('PATCH', '/api/v1/me/manager', 404);
    fail('GET', '/api/v1/goals/{id}', 404);

    expect(reporter.waiting, hasLength(3));
  });
}

/// Passes the error on to nobody: there's no caller waiting in these tests.
class _PassOn extends ErrorInterceptorHandler {
  @override
  void next(DioException err) {}
}
