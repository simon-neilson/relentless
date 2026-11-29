import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/api_problem.dart';
import 'package:relentless/api/null_fields_interceptor.dart';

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
  });

  test('NullFieldsInterceptor drops null values at every depth', () {
    expect(
      NullFieldsInterceptor.withoutNulls({
        'complete': false,
        'grantedAt': null,
        'consents': [
          {'kind': 'TERMS', 'grantedVersion': null},
        ],
      }),
      {
        'complete': false,
        'consents': [
          {'kind': 'TERMS'},
        ],
      },
    );
  });
}
