import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/train/training_providers.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_device_auth.dart';

const _next = 'GET /api/v1/training/next';

/// A next session as the server sends it. Made-up figures.
Map<String, Object?> _session(String name, int week) => {
  'blockId': 'block-1',
  'blockName': 'Block 4',
  'weekNo': week,
  'weeks': 4,
  'name': name,
  'exercises': 5,
  'sets': 18,
  'blockComplete': false,
};

void main() {
  late FakeBackend backend;
  late ProviderContainer container;

  Future<void> start({Map<String, Object?>? kept}) async {
    final store = await phoneStorage();
    if (kept != null) {
      await store.setString(DeviceKeys.trainingNext, jsonEncode(kept));
    }
    backend = FakeBackend();
    container = ProviderContainer(
      overrides: fakeOverrides(
        store: store,
        backend: backend,
        deviceAuth: FakeDeviceAuth(),
      ),
    );
    addTearDown(container.dispose);
  }

  test(
    'opens on the copy kept on the phone while the server answers',
    () async {
      await start(kept: _session('Pull', 2));
      final answer = Completer<ResponseBody>();
      backend.slowHandlers[_next] = (_) => answer.future;

      final seen = <String?>[];
      container.listen(
        nextSessionProvider,
        (_, next) => seen.add(next.value?.name),
        fireImmediately: true,
      );
      await pumpEventQueue();
      expect(seen.last, 'Pull');

      answer.complete(FakeBackend.json(200, _session('Push', 3)));
      await pumpEventQueue();
      expect(seen.last, 'Push');
      // Kept for next time.
      final store = container.read(deviceStoreProvider);
      expect(
        (jsonDecode(store.getString(DeviceKeys.trainingNext)!) as Map)['name'],
        'Push',
      );
    },
  );

  test('keeps the phone copy up when the server fails', () async {
    await start(kept: _session('Pull', 2));
    backend.handlers[_next] = (_) => FakeBackend.json(500, {'title': 'Down'});

    container.listen(nextSessionProvider, (_, _) {});
    await pumpEventQueue();
    final next = container.read(nextSessionProvider);
    expect(next.hasError, isFalse);
    expect(next.value?.name, 'Pull');
  });

  test('shows the error with no copy on the phone', () async {
    await start();
    backend.handlers[_next] = (_) => FakeBackend.json(500, {'title': 'Down'});

    container.listen(nextSessionProvider, (_, _) {});
    await pumpEventQueue();
    expect(container.read(nextSessionProvider).hasError, isTrue);
  });
}
