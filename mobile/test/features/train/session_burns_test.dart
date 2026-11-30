import 'package:flutter_test/flutter_test.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

void main() {
  testWidgets(
    'opening the app has the coach estimate session burns still to do, '
    'asking again while some remain (FR-TRN-14)',
    (tester) async {
      tester.usePhoneScreen();
      final replies = [
        {'estimated': 10, 'remaining': 3},
        {'estimated': 3, 'remaining': 0},
      ];
      final backend = FakeBackend()
        ..handlers['POST /api/v1/workouts/burns'] = (_) =>
            FakeBackend.json(200, replies.removeAt(0));

      await tester.pumpApp(backend: backend);
      await tester.skipSplash();
      await tester.settle();

      expect(backend.sentTo('POST /api/v1/workouts/burns'), hasLength(2));
      expect(replies, isEmpty);
    },
  );

  testWidgets('with nothing to estimate it asks once', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()
      ..handlers['POST /api/v1/workouts/burns'] = (_) =>
          FakeBackend.json(200, {'estimated': 0, 'remaining': 0});

    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.settle();

    expect(backend.sentTo('POST /api/v1/workouts/burns'), hasLength(1));
  });
}
