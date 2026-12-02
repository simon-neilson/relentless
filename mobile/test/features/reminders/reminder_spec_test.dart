import 'dart:ui';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/reminders/reminder_facts.dart';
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

  group('measurements and unlogged days', () {
    const facts = ReminderFacts(
      dueMeasurements: ['Weight', 'Waist'],
      unloggedDays: 3,
    );
    const neither = ReminderSettings(
      morningEnabled: false,
      eveningEnabled: false,
    );

    test('need facts: without them, they are left out', () {
      expect(buildReminderSpecs(neither, l10n), isEmpty);
    });

    test('a measurement reminder when something is due', () {
      final spec = buildReminderSpecs(neither, l10n, facts: facts).first;

      expect(spec.kind, ReminderKind.measurements);
      expect(spec.minuteOfDay, 435);
      expect(spec.repeats, isTrue);
      expect(spec.skipToday, isFalse);
    });

    test('none when nothing is due, and tomorrow once it is all done', () {
      expect(
        buildReminderSpecs(
          neither,
          l10n,
          facts: const ReminderFacts(unloggedDays: 0),
        ),
        isEmpty,
      );
      expect(
        buildReminderSpecs(
          neither,
          l10n,
          facts: const ReminderFacts(
            dueMeasurements: ['Weight'],
            measuredToday: true,
          ),
        ).single.skipToday,
        isTrue,
      );
    });

    test('the unlogged-day prompt shows once', () {
      final spec = buildReminderSpecs(neither, l10n, facts: facts).last;

      expect(spec.kind, ReminderKind.unlogged);
      expect(spec.minuteOfDay, 720);
      expect(spec.repeats, isFalse);
    });

    test('no health details unless the user opts in (FR-NOT-02)', () {
      final private = buildReminderSpecs(neither, l10n, facts: facts);
      expect(private.map((spec) => spec.body), [
        "Tap to log today's measurements.",
        'Tell your coach roughly what happened.',
      ]);
      for (final spec in private) {
        expect(spec.title, isNot(contains('Weight')));
        expect(spec.body, isNot(contains('Weight')));
        expect(spec.body, isNot(contains('3')));
      }

      final detailed = buildReminderSpecs(
        const ReminderSettings(
          morningEnabled: false,
          eveningEnabled: false,
          lockScreenDetails: true,
        ),
        l10n,
        facts: facts,
      );
      expect(detailed.map((spec) => spec.body), [
        'Due today: Weight, Waist.',
        '3 recent days have nothing logged. Tell your coach roughly what '
            'happened.',
      ]);
    });
  });

  group('the evening nudge follows logging (FR-NOT-01)', () {
    const settings = ReminderSettings(morningEnabled: false);

    test('on while food is logged, as before', () {
      expect(
        buildReminderSpecs(
          settings,
          l10n,
          facts: const ReminderFacts(goalNudge: 'Steps'),
        ).map((spec) => spec.kind),
        [ReminderKind.evening],
      );
    });

    test('without food logged, a goal nudge instead, once', () {
      final specs = buildReminderSpecs(
        settings,
        l10n,
        facts: const ReminderFacts(
          foodLoggedRecently: false,
          goalNudge: 'Steps',
        ),
      );
      expect(specs.map((spec) => spec.kind), [ReminderKind.goal]);
      expect(specs.single.minuteOfDay, settings.eveningMinute);
      expect(specs.single.repeats, isFalse);
      // No goal named on the lock screen unless the user opts in.
      expect(specs.single.body, isNot(contains('Steps')));
      expect(specs.single.route, isNull);
      expect(ReminderKind.goal.route, AppRoutes.today);
    });

    test('nothing when no goal is close', () {
      expect(
        buildReminderSpecs(
          settings,
          l10n,
          facts: const ReminderFacts(foodLoggedRecently: false),
        ),
        isEmpty,
      );
    });

    test('a nudge the user switched on stays on', () {
      expect(
        buildReminderSpecs(
          const ReminderSettings(morningEnabled: false, eveningSetByUser: true),
          l10n,
          facts: const ReminderFacts(foodLoggedRecently: false),
        ).map((spec) => spec.kind),
        [ReminderKind.evening],
      );
    });

    test('switched off by the user, no goal nudge either', () {
      expect(
        buildReminderSpecs(
          const ReminderSettings(
            morningEnabled: false,
            eveningEnabled: false,
            eveningSetByUser: true,
          ),
          l10n,
          facts: const ReminderFacts(
            foodLoggedRecently: false,
            goalNudge: 'Steps',
          ),
        ),
        isEmpty,
      );
    });
  });

  test('the morning reminder opens the briefing, the evening one the log', () {
    expect(ReminderKind.morning.route, AppRoutes.coach);
    expect(ReminderKind.evening.route, AppRoutes.log);
    expect(ReminderKind.measurements.route, '/log?start=measurement');
    expect(ReminderKind.unlogged.route, '/log?start=backfill');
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
