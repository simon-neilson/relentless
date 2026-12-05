import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/update/app_update.dart';
import 'package:relentless/features/update/update_gate.dart';

import '../../helpers/app_harness.dart';

// The update check (SPEC §4.29) against a made-up server. Builds are made up.
const _build = 29400000;
const _latest = 29412345;

AppVersionResponse _answer(
  AppUpdateAnswerStatus app, {
  int? minimum,
  AppUpdateAnswerStatus? watch,
}) => AppVersionResponse(
  app: AppUpdateAnswer(
    platform: 'android',
    build: _build,
    status: app,
    minimumBuild: minimum,
    latest: const AppUpdateAnswerLatest(build: _latest, version: '0.1.0'),
    downloadUrl: 'https://example.test/relentless.apk',
  ),
  watch: watch == null
      ? null
      : AppVersionResponseWatch(
          platform: 'wear',
          build: _build,
          status: watch,
          downloadUrl: 'https://example.test/relentless-watch.apk',
        ),
);

class _Server {
  AppVersionResponse? answer;
  int asked = 0;
  int? watchBuild;

  Future<AppVersionResponse> fetch({
    required String platform,
    required int build,
    int? watchBuild,
  }) async {
    asked++;
    this.watchBuild = watchBuild;
    final a = answer;
    if (a == null) throw Exception('offline');
    return a;
  }
}

List<Override> _overrides(
  _Server server, {
  int? build = _build,
  int? watchBuild,
  List<String>? opened,
  DateTime Function()? now,
}) => [
  currentBuildProvider.overrideWithValue(build),
  appVersionFetchProvider.overrideWithValue(server.fetch),
  installedWatchBuildProvider.overrideWithValue(() async => watchBuild),
  openDownloadProvider.overrideWithValue((url) async {
    opened?.add(url);
    return true;
  }),
  clockProvider.overrideWithValue(now ?? DateTime.now),
];

Future<ProviderContainer> _container(
  _Server server, {
  int? build = _build,
  int? watchBuild,
}) async {
  final store = await phoneStorage();
  final container = ProviderContainer(
    overrides: [
      deviceStoreProvider.overrideWithValue(store),
      ..._overrides(server, build: build, watchBuild: watchBuild),
    ],
  );
  addTearDown(container.dispose);
  return container;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('a build without a number never asks', () async {
    final server = _Server()
      ..answer = _answer(AppUpdateAnswerStatus.updateNeeded);
    final container = await _container(server, build: null);

    container.read(appUpdateProvider);
    await container.read(appUpdateProvider.notifier).check();

    expect(server.asked, 0);
    expect(container.read(appUpdateProvider).needed, isFalse);
  });

  test('a newer build shows the strip until it is closed', () async {
    final server = _Server()
      ..answer = _answer(AppUpdateAnswerStatus.updateAvailable);
    final container = await _container(server);

    await container.read(appUpdateProvider.notifier).check();
    expect(container.read(appUpdateProvider).strip, UpdateStrip.app);
    expect(container.read(appUpdateProvider).latestBuild, _latest);

    await container.read(appUpdateProvider.notifier).dismiss();
    expect(container.read(appUpdateProvider).strip, isNull);

    // Still closed for the same build after the next check.
    await container.read(appUpdateProvider.notifier).check();
    expect(container.read(appUpdateProvider).strip, isNull);
  });

  test(
    'update needed is kept, offline too, until the server says otherwise',
    () async {
      final server = _Server()
        ..answer = _answer(
          AppUpdateAnswerStatus.updateNeeded,
          minimum: _latest,
        );
      final store = await phoneStorage();
      ProviderContainer open() {
        final c = ProviderContainer(
          overrides: [
            deviceStoreProvider.overrideWithValue(store),
            ..._overrides(server),
          ],
        );
        addTearDown(c.dispose);
        return c;
      }

      final first = open();
      await first.read(appUpdateProvider.notifier).check();
      expect(first.read(appUpdateProvider).needed, isTrue);
      expect(first.read(appUpdateProvider).watchNotice, 'phone');
      first.dispose();

      // Started again with no connection: still stopped.
      server.answer = null;
      final second = open();
      expect(second.read(appUpdateProvider).needed, isTrue);
      await second.read(appUpdateProvider.notifier).check(byHand: true);
      expect(second.read(appUpdateProvider).needed, isTrue);
      expect(second.read(appUpdateProvider).failed, isTrue);

      // The minimum was lowered: it lifts.
      server.answer = _answer(AppUpdateAnswerStatus.upToDate);
      await second.read(appUpdateProvider.notifier).check();
      expect(second.read(appUpdateProvider).needed, isFalse);
      expect(store.getInt(DeviceKeys.updateNeededBelow), isNull);
    },
  );

  test('the watch app is asked about with the phone', () async {
    final server = _Server()
      ..answer = _answer(
        AppUpdateAnswerStatus.upToDate,
        watch: AppUpdateAnswerStatus.updateNeeded,
      );
    final container = await _container(server, watchBuild: 29300000);

    await container.read(appUpdateProvider.notifier).check();

    expect(server.watchBuild, 29300000);
    final state = container.read(appUpdateProvider);
    expect(state.strip, UpdateStrip.watchNeeded);
    expect(state.watchNotice, 'watch');
    expect(state.needed, isFalse);
  });

  testWidgets('a build that is too old is stopped, and can download', (
    tester,
  ) async {
    final opened = <String>[];
    final server = _Server()
      ..answer = _answer(AppUpdateAnswerStatus.updateNeeded, minimum: _latest);
    await tester.pumpApp(overrides: _overrides(server, opened: opened));
    await tester.skipSplash();
    await tester.pumpAndSettle();

    expect(find.byType(UpdateNeededScreen), findsOneWidget);
    expect(find.text('Update Relentless to carry on'), findsOneWidget);

    await tester.tap(find.text('Download the update'));
    await tester.pumpAndSettle();
    expect(opened, ['https://example.test/relentless.apk']);
  });

  testWidgets('a newer build shows the strip, and ✕ hides it', (tester) async {
    final server = _Server()
      ..answer = _answer(AppUpdateAnswerStatus.updateAvailable);
    await tester.pumpApp(overrides: _overrides(server));
    await tester.skipSplash();
    await tester.pumpAndSettle();

    expect(find.text('A newer Relentless is ready'), findsOneWidget);
    expect(find.byType(UpdateNeededScreen), findsNothing);

    await tester.tap(find.bySemanticsLabel('Hide for now'));
    await tester.pumpAndSettle();
    expect(find.text('A newer Relentless is ready'), findsNothing);
  });
}
