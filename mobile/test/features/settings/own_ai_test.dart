import 'dart:async';

import 'package:dio/dio.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/settings/own_ai/own_ai.dart';
import 'package:relentless/features/settings/own_ai/own_ai_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

// Your own AI (SPEC §4.24, FR-OWN-02 to FR-OWN-04, FR-OWN-08, FR-OWN-11).
// Made-up providers, models and keys.

Map<String, Object?> _provider(
  String id,
  String label, {
  bool needsAddress = false,
  bool keyRequired = true,
  bool documents = true,
}) => {
  'id': id,
  'label': label,
  'family': '$label family',
  'needsAddress': needsAddress,
  'keyRequired': keyRequired,
  'keyUrl': needsAddress ? null : 'https://keys.example.com',
  'documents': documents,
  'suggested': {
    'quick': needsAddress ? '' : '$id-small',
    'everyday': needsAddress ? '' : '$id-medium',
    'strongest': needsAddress ? '' : '$id-large',
  },
};

Map<String, Object?> _abilities(String model, {bool tools = true}) => {
  'model': model,
  'answers': true,
  'tools': tools,
  'images': true,
  'structured': true,
};

Map<String, Object?> _connection({bool quickTools = true}) => {
  'provider': 'made-up',
  'providerLabel': 'Made-up AI',
  'baseUrl': null,
  'keyLast4': 'wxyz',
  'models': {
    'quick': 'made-up-small',
    'everyday': 'made-up-medium',
    'strongest': 'made-up-large',
  },
  'whenUnable': 'RELENTLESS',
  'checks': {
    'quick': _abilities('made-up-small', tools: quickTools),
    'everyday': _abilities('made-up-medium'),
    'strongest': _abilities('made-up-large'),
  },
  'checkedAt': '2026-11-30T01:00:00Z',
  'lastOkAt': null,
  'lastFailure': null,
  'lastFailureAt': null,
};

/// The backend with the switch on and nothing connected; connecting saves.
FakeBackend _backend({List<Object?>? sent}) {
  final backend = FakeBackend();
  Map<String, Object?>? connection;
  backend.handlers['GET /api/v1/ai/own'] = (_) => FakeBackend.json(200, {
    'enabled': true,
    'consentVersion': 1,
    'providers': [
      _provider('made-up', 'Made-up AI'),
      _provider(
        'own-server',
        'Your own server',
        needsAddress: true,
        keyRequired: false,
        documents: false,
      ),
    ],
    'connection': connection,
  });
  backend.handlers['PUT /api/v1/ai/own'] = (request) {
    sent?.add(request.body);
    connection = _connection(quickTools: false);
    return FakeBackend.json(200, connection!);
  };
  backend.handlers['DELETE /api/v1/ai/own'] = (_) {
    connection = null;
    return ResponseBody.fromString('', 204);
  };
  return backend;
}

/// The screen's own list: text fields have scrollables of their own.
final _list = find
    .descendant(of: find.byType(OwnAiScreen), matching: find.byType(Scrollable))
    .first;

Future<void> _openOwnAi(WidgetTester tester, FakeBackend backend) async {
  await tester.pumpApp(backend: backend);
  await tester.skipSplash();
  await tester.tap(find.bySemanticsLabel('Profile'));
  await tester.settle();
  await tester.tap(find.text('Coach & AI'));
  await tester.settle();
  await tester.tapText('Your own AI');
}

void main() {
  testWidgets('Settings offers Your own AI only when the server does', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    await tester.tap(find.text('Coach & AI'));
    await tester.settle();
    expect(find.text('Your own AI'), findsNothing);
  });

  testWidgets('connecting fills the suggested models, needs the key and the '
      'consent naming the provider, then shows what runs where', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final sent = <Object?>[];
    final backend = _backend(sent: sent);
    await _openOwnAi(tester, backend);

    expect(find.byType(OwnAiScreen), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('ownAi.provider.made-up')));
    await tester.settle();

    // The provider's suggestions fill the three models (FR-OWN-02).
    expect(find.text('made-up-small'), findsOneWidget);
    expect(find.text('made-up-large'), findsOneWidget);

    Finder connect() => find.text('Test and connect');
    await tester.scrollUntilVisible(connect(), 200, scrollable: _list);
    // No key and no consent yet: it can't be pressed.
    await tester.tap(connect());
    await tester.settle();
    expect(sent, isEmpty);

    final key = find.byKey(const ValueKey('ownAi.key'));
    await tester.scrollUntilVisible(key, -200, scrollable: _list);
    await tester.enterText(key, 'made-up-key-wxyz');
    final agree = find.byKey(const ValueKey('ownAi.agree'));
    await tester.scrollUntilVisible(agree, 200, scrollable: _list);
    expect(find.textContaining('will be sent to Made-up AI'), findsOneWidget);
    FocusManager.instance.primaryFocus?.unfocus();
    await tester.settle();
    await tester.ensureVisible(agree);
    await tester.pump();
    await tester.tap(agree);
    await tester.settle();
    await tester.scrollUntilVisible(connect(), 200, scrollable: _list);
    await tester.ensureVisible(connect());
    await tester.pump();
    await tester.tap(connect());
    await tester.settle();

    expect(sent, hasLength(1));
    final body = sent.single! as Map<String, Object?>;
    expect(body['provider'], 'made-up');
    expect(body['apiKey'], 'made-up-key-wxyz');
    expect(body['whenUnable'], 'RELENTLESS');
    expect(body['consentVersion'], 1);
    expect((body['models']! as Map)['quick'], 'made-up-small');

    // Connected: the provider, the key's last four, and what runs where.
    expect(find.text('Made-up AI'), findsOneWidget);
    expect(find.textContaining('Key ending wxyz'), findsOneWidget);
    // The quick model couldn't use your data, so those run partly on it.
    final partly = find.textContaining('Partly on Made-up AI');
    await tester.scrollUntilVisible(partly, 200, scrollable: _list);
    expect(partly, findsOneWidget);
  });

  testWidgets('Cancel stops the check and leaves with nothing saved', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = _backend();
    final answer = Completer<ResponseBody>();
    backend.slowHandlers['PUT /api/v1/ai/own'] = (_) => answer.future;
    final cancelled = <String>[];
    backend.prefixHandlers['POST /api/v1/ai/own/attempts/'] = (request) {
      cancelled.add(request.options.path);
      return ResponseBody.fromString('', 204);
    };
    await _openOwnAi(tester, backend);

    await tester.tap(find.byKey(const ValueKey('ownAi.provider.made-up')));
    await tester.settle();
    final key = find.byKey(const ValueKey('ownAi.key'));
    await tester.scrollUntilVisible(key, 200, scrollable: _list);
    await tester.enterText(key, 'made-up-key-wxyz');
    FocusManager.instance.primaryFocus?.unfocus();
    await tester.settle();
    final agree = find.byKey(const ValueKey('ownAi.agree'));
    await tester.scrollUntilVisible(agree, 200, scrollable: _list);
    await tester.ensureVisible(agree);
    await tester.pump();
    await tester.tap(agree);
    await tester.settle();
    final connect = find.text('Test and connect');
    await tester.scrollUntilVisible(connect, 200, scrollable: _list);
    await tester.ensureVisible(connect);
    await tester.pump();
    await tester.tap(connect);
    await tester.pump();

    // The check is running: Cancel still works, and stops this attempt.
    final cancel = find.byKey(const ValueKey('ownAi.cancel'));
    await tester.scrollUntilVisible(cancel, 200, scrollable: _list);
    await tester.ensureVisible(cancel);
    await tester.pump();
    await tester.tap(cancel);
    await tester.settle();
    final put = backend.requests.where((r) => r.key == 'PUT /api/v1/ai/own');
    final attemptId =
        (put.single.body! as Map<String, Object?>)['attemptId']! as String;
    expect(cancelled, ['/api/v1/ai/own/attempts/$attemptId/cancel']);
    // Back in Settings, and the check's late answer changes nothing.
    expect(find.byType(OwnAiScreen), findsNothing);
    answer.complete(
      FakeBackend.json(409, {'detail': 'Cancelled. Nothing was saved.'}),
    );
    await tester.settle();
    expect(find.byType(OwnAiScreen), findsNothing);
  });

  testWidgets('disconnecting asks first, then Relentless runs the coach', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = _backend();
    backend.handlers['GET /api/v1/ai/own'] = (_) => FakeBackend.json(200, {
      'enabled': true,
      'consentVersion': 1,
      'providers': [_provider('made-up', 'Made-up AI')],
      'connection': _connection(),
    });
    var deleted = false;
    backend.handlers['DELETE /api/v1/ai/own'] = (_) {
      deleted = true;
      return ResponseBody.fromString('', 204);
    };
    await _openOwnAi(tester, backend);

    final disconnect = find.byKey(const ValueKey('ownAi.disconnect'));
    await tester.scrollUntilVisible(disconnect, 200, scrollable: _list);
    await tester.tap(disconnect);
    await tester.settle();
    expect(find.text('Disconnect Made-up AI?'), findsOneWidget);
    await tester.tap(find.widgetWithText(TextButton, 'Disconnect'));
    await tester.settle();
    expect(deleted, isTrue);
  });

  test('a need met by some tiers runs partly on your AI, by none falls back '
      'as chosen', () {
    OwnAiStatusConnection connection({
      required bool quickTools,
      required bool everydayTools,
      String whenUnable = 'RELENTLESS',
    }) => OwnAiStatusConnection.fromJson({
      ..._connection(),
      'whenUnable': whenUnable,
      'checks': {
        'quick': _abilities('a', tools: quickTools),
        'everyday': _abilities('b', tools: everydayTools),
        'strongest': _abilities('c', tools: everydayTools),
      },
    });

    expect(
      whereItRuns(
        OwnAiNeed.tools,
        connection(quickTools: true, everydayTools: true),
        providerReadsDocuments: true,
      ),
      OwnAiWhere.yours,
    );
    expect(
      whereItRuns(
        OwnAiNeed.tools,
        connection(quickTools: false, everydayTools: true),
        providerReadsDocuments: true,
      ),
      OwnAiWhere.partly,
    );
    expect(
      whereItRuns(
        OwnAiNeed.tools,
        connection(quickTools: false, everydayTools: false, whenUnable: 'OFF'),
        providerReadsDocuments: true,
      ),
      OwnAiWhere.off,
    );
    expect(
      whereItRuns(
        OwnAiNeed.documents,
        connection(quickTools: true, everydayTools: true),
        providerReadsDocuments: false,
      ),
      OwnAiWhere.relentless,
    );
  });
}
