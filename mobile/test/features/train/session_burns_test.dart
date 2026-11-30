import 'package:flutter_test/flutter_test.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

void main() {
  testWidgets(
    'opening the app has the server work through the session burns still to '
    'do, and follows along until none remain (FR-TRN-14)',
    (tester) async {
      tester.usePhoneScreen();
      final statuses = [
        {'running': true, 'remaining': 1},
        {'running': false, 'remaining': 0},
      ];
      final backend = FakeBackend()
        ..handlers['POST /api/v1/workouts/burns/start'] = ((_) =>
            FakeBackend.json(200, {'running': true, 'remaining': 3}))
        ..handlers['GET /api/v1/workouts/burns/status'] = (_) =>
            FakeBackend.json(200, statuses.removeAt(0));

      await tester.pumpApp(backend: backend);
      await tester.skipSplash();
      await tester.settle();
      for (var i = 0; i < 3; i++) {
        await tester.pump(const Duration(seconds: 10));
      }

      expect(backend.sentTo('POST /api/v1/workouts/burns/start'), hasLength(1));
      expect(statuses, isEmpty);
      // The app no longer asks for the estimates batch by batch itself.
      expect(backend.sentTo('POST /api/v1/workouts/burns'), isEmpty);
    },
  );

  testWidgets('with nothing to estimate it asks once', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()
      ..handlers['POST /api/v1/workouts/burns/start'] = (_) =>
          FakeBackend.json(200, {'running': false, 'remaining': 0});

    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.settle();
    await tester.pump(const Duration(seconds: 30));

    expect(backend.sentTo('POST /api/v1/workouts/burns/start'), hasLength(1));
    expect(backend.sentTo('GET /api/v1/workouts/burns/status'), isEmpty);
  });

  testWidgets('a server that stopped without progress is started again twice, '
      'then left until the app next opens', (tester) async {
    tester.usePhoneScreen();
    final stuck = {'running': false, 'remaining': 2};
    final backend = FakeBackend()
      ..handlers['POST /api/v1/workouts/burns/start'] = ((_) =>
          FakeBackend.json(200, stuck))
      ..handlers['GET /api/v1/workouts/burns/status'] = (_) =>
          FakeBackend.json(200, stuck);

    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.settle();
    for (var i = 0; i < 20; i++) {
      await tester.pump(const Duration(seconds: 10));
    }

    expect(backend.sentTo('POST /api/v1/workouts/burns/start'), hasLength(3));
  });
}
