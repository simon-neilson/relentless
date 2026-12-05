// The app's generated client against the real API (TEST-STRATEGY §5.3): proves
// the app and the API agree on the wire, not just in openapi.json.
//
// Runs against the end-to-end stack (web/e2e/compose.yml, or the API jar with
// the e2e profile), which signs in with `e2e|<subject>` tokens and hands out
// invites. Kept out of test/ because flutter_test's binding blocks real HTTP.
//
//   E2E_BASE_URL=http://localhost:8080 flutter test contract_test
//
// Without E2E_BASE_URL every test is skipped.
import 'dart:io';
import 'dart:math';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/training_ids.dart';
import 'package:relentless/features/train/training_op.dart';

final _baseUrl = Platform.environment['E2E_BASE_URL'];
const _timezone = 'Australia/Melbourne';

void main() {
  final skip = _baseUrl == null ? 'Set E2E_BASE_URL to run' : null;

  late Dio dio;
  late RelentlessApi api;
  late String yesterday;

  setUp(() async {
    dio = Dio(BaseOptions(baseUrl: _baseUrl ?? ''));
    api = RelentlessApi(dio);

    final invite = await dio.post<Map<String, dynamic>>(
      '/api/v1/auth/e2e/invites',
    );
    final subject = 'contract-${Random.secure().nextInt(1 << 32)}';
    final tokens = await api.auth.postAuthGoogle(
      body: GoogleSignInRequest(
        idToken: 'e2e|$subject',
        inviteCode: invite.data!['code'] as String,
        timezone: _timezone,
      ),
    );
    dio.options.headers['Authorization'] = 'Bearer ${tokens.accessToken}';

    // Each at its current version, which goes up when a document changes.
    final current = await api.consents.getMeConsents();
    const wanted = {'TERMS', 'PRIVACY', 'HEALTH_DATA'};
    await api.consents.postMeConsents(
      body: RecordConsentsRequest(
        decisions: [
          for (final consent in current.consents ?? const <ConsentStatus>[])
            if (wanted.contains(consent.kind?.toJson()))
              ConsentDecision(
                kind: ConsentDecisionKind.fromJson(consent.kind!.toJson()),
                action: ConsentDecisionAction.grant,
                version: consent.currentVersion,
              ),
        ],
      ),
    );
    // A day that's over everywhere, so it's never in the account's future.
    yesterday = DateTime.now()
        .toUtc()
        .subtract(const Duration(days: 1))
        .toIso8601String()
        .substring(0, 10);
  });

  test('a new account reads its profile and settings', () async {
    final me = await api.me.getMe();
    expect(me.timezone, _timezone);
    expect(me.email, endsWith('@e2e.example.test'));

    final settings = await api.settings.getSettings();
    expect(settings.settings, isNotEmpty);

    final ai = await api.aiSettings.getAiStatus();
    expect(ai.simulated, isTrue);
  }, skip: skip);

  test('a logged reading comes back on the day and in its stats', () async {
    final logged = await api.entries.postEntries(
      idempotencyKey: 'contract-${Random.secure().nextInt(1 << 32)}',
      body: LogEntriesRequest(
        description: 'Contract test',
        entries: [
          EntryInput(
            kind: EntryInputKind.measurement,
            occurredOn: yesterday,
            time: '07:30',
            measurement: const EntryInputMeasurement(
              typeKey: 'weight',
              value: 80.5,
            ),
          ),
        ],
      ),
    );
    expect(logged.changesetId, isNotNull);
    expect(logged.entries, hasLength(1));

    final entries = await api.entries.getEntries(
      from: yesterday,
      to: yesterday,
    );
    expect(entries.entries, hasLength(1));

    final day = await api.stats.getStatsDaysByDate(date: yesterday);
    expect(day.weight?.value, 80.5);
  }, skip: skip);

  test('a Health Connect batch is stored and read back as the day', () async {
    final sent = await api.deviceSync.postSyncHealthConnect(
      body: SyncBatchRequest(
        days: [
          DeviceDayTotals(
            date: yesterday,
            asOf: DateTime.now().toUtc(),
            steps: 8421,
            activeKcal: 412,
          ),
        ],
      ),
    );
    expect(sent, isNotNull);

    final day = await api.stats.getStatsDaysByDate(date: yesterday);
    expect(day.steps, 8421);
  }, skip: skip);

  test('each app\'s daily totals go up, and the largest of each counts '
      '(D74)', () async {
    await api.deviceSync.postSyncHealthConnect(
      body: SyncBatchRequest(
        days: [
          DeviceDayTotals(
            date: yesterday,
            asOf: DateTime.now().toUtc(),
            apps: const [
              AppDayTotals(dataOrigin: 'com.example.watch', steps: 9100),
              AppDayTotals(dataOrigin: 'com.example.phone', steps: 7300),
            ],
          ),
        ],
      ),
    );

    final day = await api.stats.getStatsDaysByDate(date: yesterday);
    expect(day.steps, 9100);
  }, skip: skip);

  test('a problem comes back in the shape the app reads', () async {
    try {
      await api.stats.getStatsDaysByDate(date: 'not-a-date');
      fail('The API took a bad date');
    } on DioException catch (error) {
      expect(error.response?.statusCode, 400);
      final body = error.response?.data as Map<String, dynamic>;
      expect(body['status'], 400);
      expect(body['title'], isA<String>());
    }
  }, skip: skip);

  test('every change the phone queues offline replays as the API takes it '
      '(FR-TRN-15)', () async {
    // Sent as the phone's outbox sends them, method, path and body as stored.
    Future<void> replay(TrainingOp op) async {
      final stored = TrainingOp.fromJson(op.toJson());
      await dio.request<Object?>(
        stored.path,
        data: stored.body,
        options: Options(method: stored.method),
      );
    }

    final exercise = await api.training.postExercises(
      body: CreateExerciseRequest(
        name: 'Contract press ${Random.secure().nextInt(1 << 20)}',
        equipment: CreateExerciseRequestEquipment.barbell,
        weightRule: CreateExerciseRequestWeightRule.asShown,
        weightStep: 2.5,
      ),
    );
    final workoutId = TrainingIds.next();
    final entryId = TrainingIds.next();
    final setId = TrainingIds.next();
    final started = DateTime.now().toUtc().subtract(const Duration(hours: 1));

    await replay(
      TrainingOp.start(
        StartWorkoutRequest(
          id: workoutId,
          name: 'Contract session',
          startedAt: started,
        ),
      ),
    );
    await replay(
      TrainingOp.addExercise(
        workoutId,
        AddWorkoutExerciseRequest(id: entryId, exerciseId: exercise.id!),
      ),
    );
    await replay(
      TrainingOp.updateExercise(
        workoutId,
        entryId,
        const UpdateWorkoutExerciseRequest(plannedSets: 4, warmupSets: 1),
      ),
    );
    await replay(
      TrainingOp.logSet(
        workoutId,
        LogSetRequest(
          id: setId,
          workoutExerciseId: entryId,
          setNo: 1,
          kind: LogSetRequestKind.working,
          loadEntered: 60,
          unit: LogSetRequestUnit.kg,
          reps: 8,
          rpe: 8,
          restSecondsActual: 120,
          completedAt: started.add(const Duration(minutes: 5)),
        ),
      ),
    );
    // Sending a set twice logs it once (SPEC §8.9).
    await replay(
      TrainingOp.logSet(
        workoutId,
        LogSetRequest(
          id: setId,
          workoutExerciseId: entryId,
          setNo: 1,
          kind: LogSetRequestKind.working,
          loadEntered: 60,
          unit: LogSetRequestUnit.kg,
          reps: 8,
          completedAt: started.add(const Duration(minutes: 5)),
        ),
      ),
    );
    await replay(
      TrainingOp.updateSet(
        setId,
        const UpdateSetRequest(
          kind: UpdateSetRequestKind.working,
          loadEntered: 62.5,
          unit: UpdateSetRequestUnit.kg,
          reps: 7,
          clearRpe: true,
          restSecondsActual: 150,
        ),
      ),
    );
    await replay(TrainingOp.updateSet(setId, const UpdateSetRequest(rpe: 9)));
    await replay(
      TrainingOp.updateWorkout(
        workoutId,
        const UpdateWorkoutRequest(notes: 'Felt strong'),
      ),
    );
    await replay(
      TrainingOp.updateLibraryExercise(
        exercise.id!,
        const UpdateExerciseRequest(notes: 'Grip wide', barLoad: 20),
      ),
    );
    await replay(
      TrainingOp.finish(
        workoutId,
        FinishWorkoutRequest(endedAt: started.add(const Duration(minutes: 50))),
      ),
    );

    final view = await api.training.getWorkoutsById(id: workoutId);
    expect(view.status?.toJson(), 'FINISHED');
    expect(view.notes, 'Felt strong');
    final entry = view.exercises!.single;
    expect(entry.id, entryId);
    expect(entry.warmupSets, 1);
    final set = entry.sets!.firstWhere((s) => s.id == setId);
    expect(set.done, isTrue);
    expect(set.loadEntered, 62.5);
    expect(set.reps, 7);
    expect(set.rpe, 9);
    expect(set.restSeconds, 150);

    // A session discarded offline goes when the delete reaches the server.
    final other = TrainingIds.next();
    await replay(
      TrainingOp.start(
        StartWorkoutRequest(id: other, name: 'Discarded', startedAt: started),
      ),
    );
    await replay(TrainingOp.discard(other));
    try {
      await api.training.getWorkoutsById(id: other);
      fail('A discarded session is still there');
    } on DioException catch (error) {
      expect(error.response?.statusCode, 404);
    }
  }, skip: skip);
}
