// The iPhone's platform touches (FR-IOS-04 to FR-IOS-06): what the app says
// differently on an iPhone. The Swift halves (secure screens, haptics) are
// covered by the iPhone build only.
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';
import 'package:relentless/features/settings/connection_health/connection_health.dart';
import 'package:relentless/features/settings/connection_health/connection_health_screen.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

void main() {
  final AppLocalizations l10n = AppLocalizationsEn();
  final now = DateTime.utc(2026, 12, 5, 9);

  HealthReport report({required bool connected}) => HealthReport(
    checkedAt: now,
    server: const ServerReach(reach: Reach.reached, medianMs: 120),
    healthConnect: PhoneHealthConnect(
      availability: HealthConnectAvailability.available,
      connected: connected,
      background: true,
    ),
  );

  List<HealthLine> device(HealthReport report, {required bool apple}) =>
      healthSections(
        l10n,
        report,
        now: now,
        appleHealth: apple,
      ).firstWhere((section) => section.$1 == l10n.healthSectionDevice).$2;

  test('connection health names Apple Health and says iOS decides', () {
    final connected = device(report(connected: true), apple: true);
    expect(connected.first.name, 'Apple Health');
    expect(connected.first.meaning, l10n.healthAppleOk);

    final off = device(report(connected: false), apple: true);
    expect(off.first.meaning, l10n.healthAppleNotConnected);
    expect(off.last.meaning, l10n.healthSyncNeedsAppleHealth);

    // Android's rows are unchanged.
    final android = device(report(connected: true), apple: false);
    expect(android.first.name, l10n.healthHealthConnect);
    expect(android.first.meaning, l10n.healthHcOk);
  });
}
