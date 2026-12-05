// Apple Health on iPhone (FR-DEV-11, FR-IOS-03, DESIGN IPHONE.md §3): the
// rules that live in Dart, run against a fake of the Swift channel. All
// figures are made up.
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/health_connect/device_hub.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';
import 'package:relentless/features/health_connect/sync/hc_records.dart';
import 'package:relentless/features/health_connect/sync/health_sync.dart';
import 'package:relentless/features/health_connect/sync/healthkit_channel.dart';
import 'package:relentless/features/health_connect/sync/healthkit_source.dart';
import 'package:relentless/features/health_connect/sync/sync_types.dart';
import 'package:relentless/features/iphone/ios_preview.dart';

import '../../helpers/fake_health_sync.dart';

const _steps = 'HKQuantityTypeIdentifierStepCount';
const _sleep = 'HKCategoryTypeIdentifierSleepAnalysis';
const _oxygen = 'HKQuantityTypeIdentifierOxygenSaturation';
const _glucose = 'HKQuantityTypeIdentifierBloodGlucose';
const _weight = 'HKQuantityTypeIdentifierBodyMass';
const _basal = 'HKQuantityTypeIdentifierBasalEnergyBurned';
const _watch = 'com.example.watch';
const _phone = 'com.example.phone';

class FakeHealthKitChannel implements HealthKitChannel {
  final samplesByType = <String, List<HkSample>>{};
  final hourlyByType = <String, List<HcTotal>>{};
  final pages = <String, List<HkChangePage>>{};
  final asks = <List<String>>[];
  final askedTypes = <String>{};
  final enabled = <String>[];
  bool disabled = false;
  bool done = false;

  void add(HkSample sample) =>
      samplesByType.putIfAbsent(sample.type, () => []).add(sample);

  @override
  Future<bool> available() async => true;

  @override
  Future<bool> requestRead(List<String> types) async {
    asks.add(types);
    askedTypes.addAll(types);
    return true;
  }

  @override
  Future<bool> asked(List<String> types) async =>
      types.every(askedTypes.contains);

  @override
  Future<List<HkSample>> samples(
    String type,
    DateTime from,
    DateTime to,
  ) async => [
    for (final sample in samplesByType[type] ?? const <HkSample>[])
      if (!sample.start.isBefore(from) && sample.start.isBefore(to)) sample,
  ];

  @override
  Future<String> anchor(String type) async => 'anchor-$type-0';

  @override
  Future<HkChangePage> changes(String type, String anchor) async {
    final queue = pages[type];
    if (queue == null || queue.isEmpty) {
      return HkChangePage(
        added: const [],
        deleted: const [],
        anchor: anchor,
        more: false,
      );
    }
    return queue.removeAt(0);
  }

  @override
  Future<List<HcTotal>> hourly(String type, DateTime from, DateTime to) async =>
      [
        for (final total in hourlyByType[type] ?? const <HcTotal>[])
          if (!total.start.isBefore(from) && total.start.isBefore(to)) total,
      ];

  @override
  Future<double?> total(String type, DateTime from, DateTime to) async {
    final inside = [
      for (final sample in samplesByType[type] ?? const <HkSample>[])
        if (!sample.start.isBefore(from) && sample.start.isBefore(to))
          sample.value ?? 0,
    ];
    return inside.isEmpty ? null : inside.reduce((a, b) => a + b);
  }

  @override
  Future<void> enableBackground(List<String> types) async =>
      enabled.addAll(types);

  @override
  Future<void> disableBackground() async => disabled = true;

  @override
  Future<void> backgroundDone() async => done = true;

  @override
  Future<void> openHealthApp() async {}
}

class _Preview extends IosPreviewController {
  _Preview(this.on);

  final bool on;

  @override
  bool build() => on;
}

var _ids = 0;

HkSample _sample(
  String type,
  DateTime start, {
  Duration length = const Duration(minutes: 1),
  double? value,
  int? category,
  String? source = _watch,
  String? uuid,
}) => HkSample(
  uuid: uuid ?? 'uuid-${_ids++}',
  type: type,
  start: start,
  end: start.add(length),
  value: value,
  category: category,
  source: source,
  device: 'Watch',
);

void main() {
  final now = DateTime(2026, 12, 5, 9);
  late FakeHealthKitChannel channel;
  late InMemorySleepMemory memory;
  late HealthKitSyncSource source;

  setUp(() {
    channel = FakeHealthKitChannel();
    memory = InMemorySleepMemory();
    source = HealthKitSyncSource(channel, memory, clock: () => now);
  });

  group('sleep', () {
    test('groups each app\'s samples into nights, split by a gap', () {
      final night = DateTime(2026, 12, 4, 23);
      final sessions = HealthKitSyncSource.groupSleep([
        _sample(_sleep, night, length: const Duration(hours: 8), category: 0),
        _sample(_sleep, night, length: const Duration(hours: 3), category: 3),
        _sample(
          _sleep,
          night.add(const Duration(hours: 3)),
          length: const Duration(hours: 1),
          category: 4,
        ),
        _sample(
          _sleep,
          night.add(const Duration(hours: 4, minutes: 20)),
          length: const Duration(hours: 2),
          category: 5,
        ),
        // A nap the next afternoon: well past the gap.
        _sample(
          _sleep,
          DateTime(2026, 12, 5, 14),
          length: const Duration(minutes: 40),
          category: 1,
        ),
        // The phone's own guess at the same night is its own session.
        _sample(
          _sleep,
          night.add(const Duration(minutes: 10)),
          length: const Duration(hours: 7),
          category: 1,
          source: _phone,
        ),
        // What Relentless wrote is never read back.
        _sample(_sleep, night, category: 1, source: 'app.relentless'),
      ]);

      expect(sessions, hasLength(3));
      final main = sessions.firstWhere(
        (s) => s.origin == _watch && s.start == night,
      );
      expect(main.end, night.add(const Duration(hours: 8)));
      expect(
        main.id,
        '$_watch|${night.toUtc().toIso8601String().substring(0, 16)}',
      );
      // Being in bed bounds the night but isn't a stage.
      expect(
        [for (final stage in main.stages) stage.stage],
        ['light', 'deep', 'rem'],
      );
      expect(sessions.where((s) => s.origin == _phone), hasLength(1));
    });

    test(
      'a deleted sample regroups the month and deletes what\'s gone',
      () async {
        final night = DateTime(2026, 12, 3, 23);
        final first = _sample(
          _sleep,
          night,
          length: const Duration(hours: 2),
          category: 3,
        );
        final second = _sample(
          _sleep,
          night.add(const Duration(hours: 4)),
          length: const Duration(hours: 3),
          category: 3,
        );
        channel
          ..add(first)
          ..add(second);
        final read = await source.read(
          SyncType.sleep,
          DateTime(2026, 12, 3),
          DateTime(2026, 12, 5),
        );
        // Two hours apart: two sessions, both remembered.
        expect(read.sleep, hasLength(2));
        expect(memory.sessions, hasLength(2));

        // The person deletes the later part in the Health app.
        channel.samplesByType[_sleep]!.remove(second);
        final token = await source.changesToken(SyncType.sleep);
        channel.pages[_sleep] = [
          HkChangePage(
            added: const [],
            deleted: [second.uuid],
            anchor: 'anchor-1',
            more: false,
          ),
        ];
        final changes = await source.changes(SyncType.sleep, token);

        expect(changes.records.sleep.map((s) => s.id), [read.sleep.first.id]);
        expect(changes.deletedIds, [read.sleep.last.id]);
        expect(memory.sessions.map((s) => s.id), [read.sleep.first.id]);
        expect(jsonDecode(changes.nextToken), {_sleep: 'anchor-1'});
      },
    );
  });

  group('readings', () {
    test('fractions become percentages and glucose mmol/L', () async {
      channel
        ..add(_sample(_oxygen, now, value: 0.97))
        ..add(_sample(_glucose, now, value: 99));
      final oxygen = await source.read(
        SyncType.oxygenSaturation,
        now,
        now.add(const Duration(hours: 1)),
      );
      final glucose = await source.read(
        SyncType.bloodGlucose,
        now,
        now.add(const Duration(hours: 1)),
      );
      expect(oxygen.readings.single.value, closeTo(97, 0.001));
      expect(glucose.readings.single.value, closeTo(5.5, 0.001));
    });

    test('resting burn is each whole day\'s resting energy', () async {
      for (final hour in [1, 9, 17]) {
        channel.add(_sample(_basal, DateTime(2026, 12, 4, hour), value: 500));
      }
      // Today isn't over yet, so it waits.
      channel.add(_sample(_basal, DateTime(2026, 12, 5, 1), value: 300));
      final read = await source.read(
        SyncType.basalMetabolicRate,
        DateTime(2026, 12, 4),
        now,
      );
      expect(read.readings.single.id, 'basal|2026-12-04');
      expect(read.readings.single.value, 1500);
    });

    test(
      'a measurement\'s deletion is sent; a daily total\'s is not',
      () async {
        final token = await source.changesToken(SyncType.weight);
        channel.pages[_weight] = [
          HkChangePage(
            added: [_sample(_weight, now, value: 80.4)],
            deleted: const ['gone-weight'],
            anchor: 'w1',
            more: false,
          ),
        ];
        final weight = await source.changes(SyncType.weight, token);
        expect(weight.records.readings.single.value, 80.4);
        expect(weight.deletedIds, ['gone-weight']);

        final stepsToken = await source.changesToken(SyncType.steps);
        channel.pages[_steps] = [
          HkChangePage(
            added: [_sample(_steps, now, value: 120)],
            deleted: const ['gone-steps'],
            anchor: 's1',
            more: true,
          ),
        ];
        final steps = await source.changes(SyncType.steps, stepsToken);
        expect(steps.records.touched, [now]);
        expect(steps.deletedIds, isEmpty);
        expect(steps.hasMore, isTrue);
      },
    );

    test('a token it didn\'t make reads the type again', () async {
      final changes = await source.changes(SyncType.steps, 'not-a-token');
      expect(changes.expired, isTrue);
    });
  });

  group('daily totals', () {
    test('each app and Apple Health\'s own total are candidates', () async {
      final hour = DateTime(2026, 12, 4, 10);
      channel
        ..add(_sample(_steps, hour, value: 3000))
        ..add(_sample(_steps, hour, value: 2000, source: _phone))
        ..hourlyByType[_steps] = [HcTotal(hour, 3400)];
      final totals = await source.hourlyByApp(
        SyncType.steps,
        DateTime(2026, 12, 4),
        DateTime(2026, 12, 5),
      );
      expect(
        {for (final total in totals) total.origins.single: total.value},
        {_watch: 3000, _phone: 2000, HealthKitSyncSource.combinedOrigin: 3400},
      );
    });

    test('the engine sends each app and Apple Health\'s own total, for the '
        'server to choose (D74)', () async {
      final hour = DateTime(2026, 12, 4, 10);
      channel
        ..add(_sample(_steps, hour, value: 3000))
        ..add(_sample(_steps, hour, value: 2000, source: _phone))
        ..hourlyByType[_steps] = [HcTotal(hour, 3400)];
      channel.askedTypes.add(_steps);
      final backend = FakeSyncBackend(
        types: [
          const TypeStatus(
            aggregation: TypeStatusAggregation.sum,
            claudeSees: false,
            count: 0,
            countLast7Days: 0,
            defaultState: TypeStatusDefaultState.enabled,
            health: TypeStatusHealth.off,
            ignored: false,
            record: '',
            sources: [],
            storedAs: TypeStatusStoredAs.dailyActivity,
            key: 'steps',
            enabled: true,
            importable: true,
          ),
        ],
        historyDays: 2,
      );
      final run = await HealthSync(
        source: source,
        backend: backend,
        clock: () => now,
      ).run();

      expect(run.outcome, SyncOutcome.done);
      final day = backend
          .all((b) => b.days)
          .firstWhere((d) => d.date == '2026-12-04');
      expect(
        {for (final app in day.apps!) app.dataOrigin: app.steps},
        {_watch: 3000, _phone: 2000, HealthKitSyncSource.combinedOrigin: 3400},
      );
    });
  });

  group('permissions', () {
    test('asks for the Apple Health types and reads what was asked', () async {
      await source.requestRead([SyncType.steps, SyncType.totalCalories]);
      expect(channel.asks.single, [
        _steps,
        'HKQuantityTypeIdentifierActiveEnergyBurned',
        _basal,
      ]);
      expect(await source.canRead(SyncType.steps), isTrue);
      expect(await source.canRead(SyncType.weight), isFalse);
      // Health Connect's own measure of variability isn't in Apple Health.
      expect(await source.canRead(SyncType.heartRateVariability), isFalse);
      expect(await source.availability(), HealthConnectAvailability.available);
    });
  });

  group('the hub', () {
    tearDown(() => debugDefaultTargetPlatformOverride = null);

    test('Apple Health on iPhone only with ios.preview on', () {
      debugDefaultTargetPlatformOverride = TargetPlatform.iOS;
      final off = ProviderContainer(
        overrides: [iosPreviewProvider.overrideWith(() => _Preview(false))],
      );
      final on = ProviderContainer(
        overrides: [iosPreviewProvider.overrideWith(() => _Preview(true))],
      );
      addTearDown(off.dispose);
      addTearDown(on.dispose);
      expect(off.read(deviceHubProvider), isNull);
      expect(on.read(deviceHubProvider), DeviceHub.appleHealth);
    });
  });
}
