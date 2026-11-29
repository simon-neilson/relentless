import 'dart:ui';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/reminders/reminder_settings.dart';
import 'package:relentless/features/reminders/reminder_spec.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/routing/app_routes.dart';

void main() {
  final l10n = lookupAppLocalizations(const Locale('en'));

  test('a reminder for each one switched on, at its own time', () {
    final specs = buildReminderSpecs(
      const ReminderSettings(morningMinute: 6 * 60 + 15, eveningMinute: 1290),
      l10n,
    );

    expect(
      [for (final spec in specs) (spec.kind, spec.minuteOfDay)],
      [(ReminderKind.morning, 375), (ReminderKind.evening, 1290)],
    );
    expect(specs.first.title, 'Your morning briefing');
    expect(specs.last.title, "Finish today's log");
  });

  test('a reminder switched off is left out', () {
    expect(
      buildReminderSpecs(
        const ReminderSettings(morningEnabled: false),
        l10n,
      ).map((spec) => spec.kind),
      [ReminderKind.evening],
    );
    expect(
      buildReminderSpecs(
        const ReminderSettings(morningEnabled: false, eveningEnabled: false),
        l10n,
      ),
      isEmpty,
    );
  });

  test('hidden on the lock screen unless the user opts in (FR-NOT-02)', () {
    expect(
      buildReminderSpecs(
        const ReminderSettings(),
        l10n,
      ).map((spec) => spec.showOnLockScreen),
      everyElement(isFalse),
    );
    expect(
      buildReminderSpecs(
        const ReminderSettings(lockScreenDetails: true),
        l10n,
      ).map((spec) => spec.showOnLockScreen),
      everyElement(isTrue),
    );
  });

  test('the morning reminder opens the briefing, the evening one the log', () {
    expect(ReminderKind.morning.route, AppRoutes.coach);
    expect(ReminderKind.evening.route, AppRoutes.log);
    expect(ReminderKind.fromPayload('evening'), ReminderKind.evening);
    expect(ReminderKind.fromPayload('something else'), isNull);
    expect(ReminderKind.fromPayload(null), isNull);
  });

  test('a spec survives being stored as JSON', () {
    final spec = buildReminderSpecs(const ReminderSettings(), l10n).first;

    expect(ReminderSpec.fromJson(spec.toJson()), spec);
  });

  test("stored JSON this version doesn't understand is dropped", () {
    final json = buildReminderSpecs(
      const ReminderSettings(),
      l10n,
    ).first.toJson();

    expect(ReminderSpec.fromJson({...json, 'kind': 'bedtime'}), isNull);
    expect(ReminderSpec.fromJson({...json, 'minuteOfDay': 1440}), isNull);
    expect(ReminderSpec.fromJson({...json}..remove('title')), isNull);
  });

  test('settings from the server: bad values fall back to the defaults', () {
    final settings = ReminderSettings.fromJson({
      ReminderSettings.morningEnabledKey: false,
      ReminderSettings.morningMinuteKey: 1440,
      ReminderSettings.eveningMinuteKey: 1300.0,
      ReminderSettings.lockScreenDetailsKey: 'yes',
    });

    expect(
      settings,
      const ReminderSettings(morningEnabled: false, eveningMinute: 1300),
    );
    expect(ReminderSettings.fromJson(settings.toJson()), settings);
  });
}
