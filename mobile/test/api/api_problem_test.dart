import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/api_problem.dart';

void main() {
  group('ApiProblem', () {
    final request = RequestOptions(path: '/api/v1/auth/register');

    test('reads an RFC 9457 problem with field errors', () {
      final problem = ApiProblem.from(
        DioException.badResponse(
          statusCode: 400,
          requestOptions: request,
          response: Response(
            requestOptions: request,
            statusCode: 400,
            data: {
              'status': 400,
              'detail': 'Some fields are invalid.',
              'errors': [
                {
                  'field': 'password',
                  'message': 'size must be between 12 and 128',
                },
              ],
            },
          ),
        ),
      );

      expect(problem.kind, ApiProblemKind.refused);
      expect(problem.detail, 'Some fields are invalid.');
      expect(problem.fieldErrors, {
        'password': 'size must be between 12 and 128',
      });
    });

    test('treats a call with no response as offline', () {
      final problem = ApiProblem.from(
        DioException.connectionError(
          requestOptions: request,
          reason: 'no route',
        ),
      );

      expect(problem.kind, ApiProblemKind.offline);
    });

    test('every queue takes the same answer from the server (D80)', () {
      QueuedAnswer answer(int status) =>
          ApiProblem(kind: ApiProblemKind.refused, status: status).queued;

      expect(
        const ApiProblem(kind: ApiProblemKind.offline).queued,
        QueuedAnswer.retry,
      );
      for (final status in [408, 429, 500, 502, 503]) {
        expect(answer(status), QueuedAnswer.retry, reason: '$status');
      }
      // A server error page that isn't a problem body still waits.
      expect(
        const ApiProblem(kind: ApiProblemKind.unexpected, status: 503).queued,
        QueuedAnswer.retry,
      );
      expect(answer(404), QueuedAnswer.gone);
      expect(answer(410), QueuedAnswer.gone);
      expect(answer(409), QueuedAnswer.conflict);
      for (final status in [400, 403, 422]) {
        expect(answer(status), QueuedAnswer.refused, reason: '$status');
      }
      // Not an answer from the server at all: sending again won't help.
      expect(
        const ApiProblem(kind: ApiProblemKind.unexpected).queued,
        QueuedAnswer.refused,
      );
    });
  });
}
