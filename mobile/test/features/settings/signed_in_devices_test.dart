import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/settings/signed_in_devices_screen.dart';
import 'package:relentless/features/train/rest_alerts.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_rest_alerts.dart';

// Signed-in devices under Settings (FR-WEB-04): the list, signing one out, and
// signing out everywhere else after asking. Made-up devices.
void main() {
  List<Map<String, Object?>> devices() => [
    {
      'id': 'd0',
      'kind': 'APP',
      'label': 'Android app',
      'current': true,
      'signedInAt': '2026-11-01T02:00:00Z',
      'lastUsedAt': DateTime.now().toUtc().toIso8601String(),
    },
    {
      'id': 'd1',
      'kind': 'WEB',
      'label': 'Chrome on macOS',
      'current': false,
      'signedInAt': '2026-11-20T02:00:00Z',
      'lastUsedAt': DateTime.now()
          .subtract(const Duration(minutes: 5))
          .toUtc()
          .toIso8601String(),
    },
    {
      'id': 'd2',
      'kind': 'WEB',
      'label': 'Firefox on Windows',
      'current': false,
      'signedInAt': '2026-11-21T02:00:00Z',
      'lastUsedAt': '2026-11-22T02:00:00Z',
    },
  ];

  Future<FakeBackend> openDevices(WidgetTester tester) async {
    final backend = await tester.pumpApp(
      overrides: [restAlertsProvider.overrideWithValue(FakeRestAlerts())],
    );
    final signedIn = devices();
    backend.handlers['GET /api/v1/me/sessions'] = (_) =>
        FakeBackend.json(200, signedIn);
    for (final id in ['d1', 'd2']) {
      backend.handlers['DELETE /api/v1/me/sessions/$id'] = (_) {
        signedIn.removeWhere((device) => device['id'] == id);
        return ResponseBody.fromString('', 204);
      };
    }
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Privacy & security'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Signed-in devices'), 200);
    await tester.tap(find.text('Signed-in devices'));
    await tester.pumpAndSettle();
    expect(find.byType(SignedInDevicesScreen), findsOneWidget);
    return backend;
  }

  testWidgets('lists the devices, this one marked, and signs one out', (
    tester,
  ) async {
    final backend = await openDevices(tester);

    expect(find.text('Android app'), findsOneWidget);
    expect(find.text('This one'), findsOneWidget);
    expect(find.text('Chrome on macOS'), findsOneWidget);
    expect(find.textContaining('used 5 minutes ago'), findsOneWidget);

    await tester.tap(find.bySemanticsLabel('Sign out Chrome on macOS'));
    await tester.pumpAndSettle();

    expect(backend.sentTo('DELETE /api/v1/me/sessions/d1'), hasLength(1));
    expect(find.text('Chrome on macOS'), findsNothing);
    expect(find.text('Signed out'), findsOneWidget);
  });

  testWidgets('signs out everywhere else only after asking', (tester) async {
    final backend = await openDevices(tester);

    await tester.tap(find.text('Sign out everywhere else'));
    await tester.pumpAndSettle();
    expect(find.text('Sign out the other 2 devices?'), findsOneWidget);
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(backend.sentTo('DELETE /api/v1/me/sessions/d1'), isEmpty);

    await tester.tap(find.text('Sign out everywhere else'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Sign them out'));
    await tester.pumpAndSettle();

    expect(backend.sentTo('DELETE /api/v1/me/sessions/d1'), hasLength(1));
    expect(backend.sentTo('DELETE /api/v1/me/sessions/d2'), hasLength(1));
    expect(backend.sentTo('DELETE /api/v1/me/sessions/d0'), isEmpty);
    expect(find.text('Signed out 2 devices'), findsOneWidget);
    expect(find.text('Sign out everywhere else'), findsNothing);
  });

  test('says when a device signed in and was last used', () {
    final l10n = AppLocalizationsEn();
    final now = DateTime(2026, 12, 2, 12);
    final line = deviceLine(
      l10n,
      SignedInDevice(
        current: false,
        id: '',
        kind: SignedInDeviceKind.app,
        label: '',
        signedInAt: DateTime(2025, 3, 3).toUtc(),
        lastUsedAt: now.subtract(const Duration(hours: 3)).toUtc(),
      ),
      now,
    );
    expect(line, 'Signed in 3 Mar 2025 · used 3 hours ago');
  });
}
