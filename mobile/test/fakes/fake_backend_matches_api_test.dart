import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

import '../helpers/fake_backend.dart';
import '../helpers/recorded.dart';

/// The fake backend's rules held to the real API's: each request the backend
/// recorded (recorded.dart) is sent to a FakeBackend, which has to answer as
/// the API did. When the API changes, its recordings change, and this fails
/// until the fake follows.
void main() {
  /// Sends [exchange]'s request to [backend] and checks the answer matches.
  Future<void> replay(FakeBackend backend, RecordedExchange exchange) async {
    final uri = Uri.parse(exchange.path);
    final answer = await backend.fetch(
      RequestOptions(
        method: exchange.method,
        path: uri.path,
        queryParameters: uri.queryParameters,
        data: exchange.body,
        headers: {'Authorization': 'Bearer access'},
      ),
      null,
      null,
    );
    final text = await utf8.decodeStream(answer.stream);
    final what = '${exchange.method} ${exchange.path} ${exchange.body ?? ''}';
    expect(answer.statusCode, exchange.status, reason: what);
    final body = text.isEmpty ? null : jsonDecode(text);
    if (exchange.status >= 400) {
      // The fake sends the detail, which is what the app shows.
      expect(
        (body as Map)['detail'],
        (exchange.response! as Map)['detail'],
        reason: what,
      );
    } else {
      expect(body, exchange.response, reason: what);
    }
  }

  test('About you: sections, checklists and coverage as the API keeps them '
      '(FR-CTX, FR-INT-01)', () async {
    final backend = FakeBackend();
    for (final exchange in Recorded('context').exchanges) {
      if (exchange.key.startsWith('/api/v1/context/') ||
          exchange.path.startsWith('/api/v1/context/')) {
        await replay(backend, exchange);
      }
    }
  });

  test('consents as the API keeps them (FR-ACC-03)', () async {
    final backend = FakeBackend(consentsComplete: false);
    final account = Recorded('account');
    await replay(backend, account.exchange('GET /api/v1/me/consents'));
    await replay(backend, account.exchange('POST /api/v1/me/consents'));
  });

  test("Today's layout follows whether food is logged (FR-TRD-12)", () async {
    final account = Recorded('account');
    await replay(
      FakeBackend(logsFood: false),
      account.exchange('GET /api/v1/today/layout'),
    );
    await replay(
      FakeBackend(),
      account.exchange('GET /api/v1/today/layout', nth: 1),
    );
  });
}
