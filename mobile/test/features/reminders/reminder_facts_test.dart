import 'package:dio/dio.dart' show BaseOptions, Dio;
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/reminders/reminder_facts.dart';
import 'package:relentless/features/reminders/reminder_settings.dart';

import '../../helpers/fake_backend.dart';

class _Synced implements DeviceSyncedMeasurements {
  _Synced(this.keys);

  final Set<String> keys;

  @override
  Future<Set<String>> typeKeys() async => keys;
}

void main() {
  final now = DateTime(2026, 11, 30, 10);
  final today = DateTime(2026, 11, 30);
  DateTime daysAgo(int days) => today.subtract(Duration(days: days));

  late FakeBackend backend;

  ApiReminderFacts facts({Set<String> synced = const {}}) => ApiReminderFacts(
    // Signed in: the fake backend, like the API, refuses calls without a token.
    api: RelentlessApi(
      Dio(BaseOptions(headers: {'Authorization': 'Bearer access-1'}))
        ..httpClientAdapter = backend,
    ),
    synced: _Synced(synced),
  );

  setUp(() => backend = FakeBackend());

  group('measurements', () {
    test('the types logged by hand lately are due, latest first', () async {
      backend
        ..measurement('waist', 'Waist', daysAgo(6))
        ..measurement('weight', 'Weight', daysAgo(1))
        ..measurement('weight', 'Weight', daysAgo(2));

      final result = await facts().load(const ReminderSettings(), now);

      expect(result.dueMeasurements, ['Weight', 'Waist']);
      expect(result.measuredToday, isFalse);
    });

    test(
      'a type that syncs from a device gets no reminder (FR-DEV-09)',
      () async {
        backend
          ..measurement('weight', 'Weight', daysAgo(1))
          ..measurement('weight', 'Weight', daysAgo(2), fromDevice: true)
          ..measurement('waist', 'Waist', daysAgo(1))
          ..measurement('blood_pressure', 'Blood pressure', daysAgo(1));

        final result = await facts(synced: {'blood_pressure'})
            .load(const ReminderSettings(), now);

        expect(result.dueMeasurements, ['Waist']);
      },
    );

    test('done for today once every due type is logged today', () async {
      backend
        ..measurement('weight', 'Weight', today)
        ..measurement('waist', 'Waist', daysAgo(3));
      expect(
        (await facts().load(const ReminderSettings(), now)).measuredToday,
        isFalse,
      );

      backend.measurement('waist', 'Waist', today);
      expect(
        (await facts().load(const ReminderSettings(), now)).measuredToday,
        isTrue,
      );
    });

    test('nothing taken in the last 30 days: nothing due', () async {
      backend.measurement('weight', 'Weight', daysAgo(31));

      final result = await facts().load(const ReminderSettings(), now);

      expect(result.dueMeasurements, isEmpty);
      expect(result.measuredToday, isFalse);
    });

    test('not asked for when the reminder is off', () async {
      backend.measurement('weight', 'Weight', daysAgo(1));

      final result = await facts().load(
        const ReminderSettings(
          measurementsEnabled: false,
          eveningSetByUser: true,
        ),
        now,
      );

      expect(result.dueMeasurements, isEmpty);
      expect(backend.sentTo('GET /api/v1/entries'), isEmpty);
    });
  });

  group('the evening nudge (FR-NOT-01)', () {
    test('food logged in the last 7 days counts as logging', () async {
      backend = FakeBackend(logsFood: false)..food(daysAgo(6));
      final result = await facts().load(const ReminderSettings(), now);
      expect(result.foodLoggedRecently, isTrue);
    });

    test('no food in the last 7 days: not logging', () async {
      backend = FakeBackend(logsFood: false);
      backend
        ..food(daysAgo(7))
        ..measurement('weight', 'Weight', daysAgo(1));
      final result = await facts().load(const ReminderSettings(), now);
      expect(result.foodLoggedRecently, isFalse);
    });

    test('the goal nudge picks a daily goal one push from done', () async {
      backend.goals.addAll([
        {
          'name': 'Walk',
          'kind': 'MEASURED',
          'cadence': 'DAILY',
          'status': 'TO_GO',
          'progress': 0.3,
          'showOnToday': true,
        },
        {
          'name': 'Weekly runs',
          'kind': 'MEASURED',
          'cadence': 'WEEKLY',
          'status': 'BEHIND',
          'progress': 0.6,
          'showOnToday': true,
        },
        {
          'name': 'Stretch',
          'kind': 'HABIT',
          'cadence': 'DAILY',
          'status': 'TO_GO',
          'ticked': false,
          'showOnToday': true,
        },
      ]);
      final result = await facts().load(const ReminderSettings(), now);
      expect(result.goalNudge, 'Stretch');
    });

    test('a nudge the user set needs neither fact', () async {
      final result = await facts().load(
        const ReminderSettings(eveningSetByUser: true),
        now,
      );
      expect(result.foodLoggedRecently, isTrue);
      expect(result.goalNudge, isNull);
    });
  });

  group('unlogged days', () {
    test('counts the gaps the API lists', () async {
      // The API leaves out today and the days before the user started.
      backend.unloggedDates.addAll(['2026-11-27', '2026-11-29']);

      final result = await facts().load(const ReminderSettings(), now);

      expect(result.unloggedDays, 2);
      expect(backend.sentTo('GET /api/v1/days/gaps'), hasLength(1));
    });

    test(
      'not asked for when the prompt is off, or looks back 0 days',
      () async {
        backend.unloggedDates.add('2026-11-29');

        for (final settings in const [
          ReminderSettings(unloggedEnabled: false),
          ReminderSettings(unloggedWindowDays: 0),
        ]) {
          expect((await facts().load(settings, now)).unloggedDays, 0);
        }
        expect(backend.sentTo('GET /api/v1/days/gaps'), isEmpty);
      },
    );
  });

  test('offline, it throws, so the caller keeps what it had', () async {
    backend.handlers['GET /api/v1/entries'] = (_) =>
        FakeBackend.problem(503, 'Unavailable');

    expect(facts().load(const ReminderSettings(), now), throwsA(anything));
  });
}
