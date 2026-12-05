import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/problems/problem_reporter.dart';
import 'package:relentless/core/problems/problem_text.dart';

void main() {
  group('ProblemText', () {
    test('takes numbers, quoted words, emails and ids out of a message', () {
      final out = ProblemText.detail(
        'FormatException: "82.5 kg" for made-up@example.com on '
        '7c9e6679-7425-40de-944b-e07fc1f90ae7, 3 tries',
      );
      expect(out, isNot(contains('82')));
      expect(out, isNot(contains('example.com')));
      expect(out, isNot(contains('7c9e6679')));
      expect(out, contains('"…"'));
      expect(out, contains('# tries'));
    });

    test('keeps a stack trace\'s line numbers', () {
      final out = ProblemText.stack(
        '#0      LogChat.send (package:relentless/log_chat.dart:262:7)\n'
        '#1      parse 1450 kcal',
      );
      expect(out, contains('log_chat.dart:262:7'));
      expect(out, isNot(contains('1450')));
    });

    test('a route keeps its shape, not its ids, dates or query', () {
      expect(
        ProblemText.route('/log/day/2026-12-03/entry/42?kcal=450'),
        '/log/day/{date}/entry/{id}',
      );
      expect(ProblemText.route('/api/v1/goals'), '/api/v1/goals');
    });
  });

  group('ProblemReporter', () {
    late List<ProblemReportRequest> sent;
    late bool signedIn;
    late ProblemReporter reporter;

    setUp(() {
      sent = [];
      signedIn = true;
      reporter = ProblemReporter(
        send: (request) async => sent.add(request),
        screen: () => '/log/day/2026-12-03',
        canSend: () => signedIn,
        build: '0.1.0+1 abc1234',
        every: const Duration(hours: 1),
      );
    });

    tearDown(() => reporter.dispose());

    test('counts the same problem rather than repeating it', () async {
      for (var i = 0; i < 3; i++) {
        reporter.add(ProblemKind.logFailed, message: 'no reply to "2 eggs"');
      }
      reporter.add(ProblemKind.crash, error: StateError('broken'));

      await reporter.flush();

      expect(sent, hasLength(1));
      final problems = sent.single.problems;
      expect(problems, hasLength(2));
      expect(problems.first.kind, ProblemReportItemKind.logFailed);
      expect(problems.first.count, 3);
      expect(problems.first.screen, '/log/day/{date}');
      expect(problems.first.message, isNot(contains('eggs')));
      expect(sent.single.build, '0.1.0+1 abc1234');
    });

    test(
      'an uncaught failed request is not a second report, as a crash',
      () async {
        ProblemReporter.current = reporter;
        addTearDown(() => ProblemReporter.current = null);

        ProblemReporter.reportUncaught(
          DioException.connectionError(
            requestOptions: RequestOptions(path: '/api/v1/trends/with-data'),
            reason: 'Software caused connection abort',
          ),
          StackTrace.current,
        );
        ProblemReporter.reportUncaught(
          StateError('broken'),
          StackTrace.current,
        );

        expect(reporter.waiting, hasLength(1));
        expect(reporter.waiting.single.kind, ProblemReportItemKind.crash);
        expect(reporter.waiting.single.message, contains('StateError'));
      },
    );

    test('waits while signed out, and keeps what it could not send', () async {
      signedIn = false;
      reporter.add(ProblemKind.shown, message: 'Something went wrong');
      await reporter.flush();
      expect(sent, isEmpty);

      signedIn = true;
      final failing = ProblemReporter(
        send: (_) async => throw Exception('offline'),
        screen: () => '/today',
        canSend: () => true,
        every: const Duration(hours: 1),
      );
      addTearDown(failing.dispose);
      failing.add(ProblemKind.request, method: 'GET', route: '/api/v1/today');
      await failing.flush();
      expect(failing.waiting, hasLength(1));

      await reporter.flush();
      expect(sent.single.problems.single.kind, ProblemReportItemKind.shown);
    });

    test('holds at most fifty different problems', () {
      for (var i = 0; i < 60; i++) {
        reporter.add(
          ProblemKind.crash,
          error: StateError('broken'),
          message: 'case ${'x' * i}',
        );
      }
      expect(reporter.waiting, hasLength(ProblemReporter.maxWaiting));
    });
  });
}
