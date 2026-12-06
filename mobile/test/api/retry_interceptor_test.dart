import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/problem_interceptor.dart';
import 'package:relentless/api/retry_interceptor.dart';
import 'package:relentless/core/problems/problem_reporter.dart';

/// A read with no answer goes once more before it's a problem (D82).
void main() {
  late ProblemReporter reporter;
  late _Flaky network;
  late Dio dio;

  setUp(() {
    reporter = ProblemReporter(
      send: (_) async {},
      screen: () => '/today',
      canSend: () => true,
      every: const Duration(hours: 1),
    );
    ProblemReporter.current = reporter;
    network = _Flaky();
    dio = Dio(BaseOptions(baseUrl: 'https://api.example.test'))
      ..httpClientAdapter = network
      ..interceptors.add(ProblemInterceptor());
    dio.interceptors.insert(
      0,
      RetryOnceInterceptor(dio: dio, wait: Duration.zero),
    );
  });

  tearDown(() {
    ProblemReporter.current = null;
    reporter.dispose();
  });

  test(
    'a read that works the second time answers and reports nothing',
    () async {
      network.failures = 1;

      final response = await dio.get<dynamic>('/api/v1/goals');

      expect(response.statusCode, 200);
      expect(network.calls, 2);
      expect(reporter.waiting, isEmpty);
    },
  );

  test('a read that fails twice is one offline problem', () async {
    network.failures = 2;

    await expectLater(
      dio.get<dynamic>('/api/v1/goals'),
      throwsA(isA<DioException>()),
    );

    expect(network.calls, 2);
    expect(reporter.waiting.single.message, ProblemInterceptor.offlineMessage);
    expect(reporter.waiting.single.count, 1);
  });

  test('a write with no answer is not sent again', () async {
    network.failures = 1;

    await expectLater(
      dio.post<dynamic>('/api/v1/entries'),
      throwsA(isA<DioException>()),
    );

    expect(network.calls, 1);
  });

  test('a read the server answered with an error is not sent again', () async {
    network.status = 500;

    await expectLater(
      dio.get<dynamic>('/api/v1/goals'),
      throwsA(isA<DioException>()),
    );

    expect(network.calls, 1);
    expect(reporter.waiting.single.route, '/api/v1/goals');
  });
}

/// Fails the first [failures] calls with no connection, then answers [status].
class _Flaky implements HttpClientAdapter {
  int failures = 0;
  int status = 200;
  int calls = 0;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    calls++;
    if (calls <= failures) {
      throw DioException.connectionError(
        requestOptions: options,
        reason: 'closed',
      );
    }
    return ResponseBody.fromString(
      '{}',
      status,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}
