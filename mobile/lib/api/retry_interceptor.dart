import 'package:dio/dio.dart';

import '../core/sync/connection.dart';

/// Asks a read once more, quietly, when it got no answer (SPEC FR-ADM-15,
/// D82). A connection the phone kept open while the app was in the
/// background is often closed by the time it's used again, and the second
/// try opens a fresh one. Only a `GET` goes again, since asking twice can't
/// change anything; a write may have reached the server.
///
/// It runs before every other interceptor. A second try that works answers
/// the caller as if nothing happened, so nothing reports the first failure.
/// One that fails has already been seen by the other interceptors on its
/// way back, so the first failure stops here rather than being seen twice.
class RetryOnceInterceptor extends Interceptor {
  RetryOnceInterceptor({
    required this._dio,
    this.wait = const Duration(milliseconds: 300),
  });

  final Dio _dio;

  /// How long to wait before the second try.
  final Duration wait;

  static const _retriedKey = 'relentless.retriedOnce';

  static bool _goesAgain(DioException err) {
    final options = err.requestOptions;
    return options.method.toUpperCase() == 'GET' &&
        options.extra[_retriedKey] != true &&
        ReachabilityInterceptor.couldntConnect(err);
  }

  @override
  Future<void> onError(
    DioException err,
    ErrorInterceptorHandler handler,
  ) async {
    if (!_goesAgain(err)) return handler.next(err);
    final options = err.requestOptions;
    await Future<void>.delayed(wait);
    try {
      final again = options.copyWith(
        extra: {...options.extra, _retriedKey: true},
      );
      handler.resolve(await _dio.fetch<dynamic>(again));
    } on DioException catch (second) {
      handler.reject(second);
    }
  }
}
