import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import 'effort.dart';
import 'live_state.dart';
import 'rest_buzz.dart';
import 'watch_settings.dart';

// What the phone and the watch say to each other (SPEC §8.9): the session
// the watch is sent, what it can start, and its operations and their
// answers. The wire format is JSON; these give it types.

/// The version of the watch protocol this phone speaks (SPEC §8.9). The
/// watch's copy is `Protocol.VERSION` in mobile/android/wear.
const watchProtocolVersion = 1;

/// The session as the watch is sent it (SPEC §8.9): the phone's own view of
/// it, with the sets still to do as planned, in WorkoutView's field names, so
/// both sides read the same cases (mobile/test/fixtures/set_flow). Null
/// [state] or no session sends none, which the watch shows as nothing
/// running.
Map<String, Object?> watchSessionItem(
  LiveSessionState state, {
  required EffortScale effortScale,
  required RestBuzzSettings buzz,
  WatchSettings settings = const WatchSettings(),
  List<String> applied = const [],
  bool burns = true,
  Map<String, Object?>? start,
  String? update,
}) {
  final workout = state.workout;
  final running = workout != null && state.view?['status'] != 'FINISHED';
  final exercises = workout?.exercises ?? const <ExerciseView>[];
  final setNo = state.currentSetNo;
  return {
    'v': watchProtocolVersion,
    'session': running
        ? {
            'id': workout.id,
            'name': workout.name ?? '',
            'startedAt': workout.startedAt?.toUtc().toIso8601String(),
            'exercises': [for (final e in exercises) _exercise(e)],
            if (setNo != null && exercises.isNotEmpty)
              'at': {
                'exercise': state.exerciseIndex.clamp(0, exercises.length - 1),
                'setNo': setNo,
              },
            'effortScale': effortScale.name,
            // Only a session that burns energy is recorded as a workout on
            // the watch, for its heart rate and burn (FR-WATCH-08).
            'burns': burns,
          }
        : null,
    // Settings → Watch (FR-WATCH-11), and the phone's buzz for the watch.
    'settings': settings.toWatch(buzz),
    // What can be started from the watch while nothing runs (FR-WATCH-02).
    if (!running && start != null) 'start': start,
    // What the phone has done lately, so the watch stops sending it.
    'applied': applied,
    // `watch` or `phone`: which needs updating before the watch can start
    // anything (FR-UPD-06). A session already running carries on.
    'update': ?update,
  };
}

/// What the watch offers to start (FR-WATCH-02, FR-WATCH-10): the next
/// session in the block with its size and the volume to beat, any session of
/// the block (FR-TRN-07), a quick workout (FR-TRN-28), and the person's other
/// workout types (FR-TRN-46, [startsOnWatch]). [quickName] names a quick
/// workout, as on the phone.
Map<String, Object?> watchStartList({
  required NextSession? next,
  required BlockGrid? grid,
  required List<SessionCategoryView> categories,
  required String quickName,
}) => {
  'next': ?_next(next),
  'sessions': _sessions(grid),
  'types': _types(categories),
  'quickName': quickName,
};

/// The next session in the block, unless the block is done.
Map<String, Object?>? _next(NextSession? next) {
  if (next == null ||
      next.sessionTemplateId == null ||
      next.blockComplete == true) {
    return null;
  }
  return {
    'ref': next.sessionTemplateId,
    'name': next.name ?? '',
    'weekNo': next.weekNo,
    'exercises': next.exercises,
    'sets': next.sets,
    'volumeToBeat': next.volumeToBeat,
  };
}

/// Every session of the block (FR-TRN-07).
List<Map<String, Object?>> _sessions(BlockGrid? grid) => [
  for (final s in grid?.sessions ?? const <BlockGridSession>[])
    if (s.sessionTemplateId != null)
      {'ref': s.sessionTemplateId, 'name': s.name ?? ''},
];

/// The person's other workout types that start on the watch (FR-TRN-46).
List<Map<String, Object?>> _types(List<SessionCategoryView> categories) => [
  for (final c in categories)
    if (c.archived != true && _runsAProgramme(c))
      for (final t in c.types ?? const <SessionTypeView>[])
        if (t.archived != true && t.id != null && startsOnWatch(t))
          {'ref': t.id, 'name': t.name ?? ''},
];

/// The quantities [type]'s sets record, in lower case as the server names
/// them.
Set<String> _records(SessionTypeView type) => {
  for (final r in type.setRecords ?? const <String>[]) r.toLowerCase(),
};

/// Whether [category] runs a programme: one of its types logs sets of weight
/// and reps, so its sessions are logged set by set, as the watch does.
bool _runsAProgramme(SessionCategoryView category) =>
    (category.types ?? const <SessionTypeView>[]).any((t) {
      final records = _records(t);
      return t.archived != true &&
          records.contains('weight') &&
          records.contains('reps');
    });

/// Whether [type], in a category that runs a programme, is offered on its own
/// in the watch's start list. Not one whose sets record weight: the next
/// session, Choose another and Quick workout start those. Not one whose sets
/// record a distance: a run or a ride is recorded by the watch's own GPS
/// workout and comes in from the person's devices (FR-DEV-06). Every rule is
/// on the type's own data, so a type the person adds follows it.
bool startsOnWatch(SessionTypeView type) {
  final records = _records(type);
  return !records.contains('weight') && !records.contains('distance');
}

Map<String, Object?> _exercise(ExerciseView e) => {
  'id': e.id,
  'exerciseId': e.exerciseId,
  'name': e.name ?? '',
  'weightUnit': e.weightUnit?.value,
  'weightStep': e.weightStep,
  'records': [for (final r in e.records ?? const []) r.value],
  'supersetWithNext': e.supersetWithNext ?? false,
  'restSeconds': e.restSeconds,
  'restAfter': e.restAfter ?? true,
  'targetSeconds': e.targetSeconds,
  'previousVolume': e.previousVolume,
  'volume': e.volume,
  'sets': [
    for (final s in e.sets ?? const <SetView>[])
      {
        'setNo': s.setNo,
        'id': s.id,
        'done': s.done ?? false,
        'kind': s.kind?.value,
        'restSeconds': s.restSeconds,
        'restOff': s.restOff ?? false,
        'enteredAmount': s.enteredAmount,
        'loadCounted': s.loadCounted,
        'reps': s.reps,
        'durationSeconds': s.durationSeconds,
        'distanceMeters': s.distanceMeters,
        'count': s.count,
        'value': s.value,
        'rpe': s.rpe,
        if (s.suggestion case final t?)
          'suggestion': {
            'amount': t.amount,
            'load': t.load,
            'reps': t.reps,
            'basis': t.basis,
          },
        if (s.last case final l?)
          'last': {
            'enteredAmount': l.enteredAmount,
            'loadCounted': l.loadCounted,
            'reps': l.reps,
            'durationSeconds': l.durationSeconds,
            'distanceMeters': l.distanceMeters,
            'count': l.count,
            'value': l.value,
            'kind': l.kind?.value,
          },
      },
  ],
};

/// What an operation from the watch asks for (SPEC §8.9).
enum WatchOpName {
  start,
  finish,
  discard,
  goTo,
  log,
  fix,
  save,
  rest,
  skip,
  effort,
  addSet,

  /// A name this phone doesn't know.
  unknown;

  static WatchOpName of(Object? name) =>
      values.where((n) => n != unknown && n.name == name).firstOrNull ??
      unknown;
}

/// An operation from the watch, typed over its JSON (SPEC §8.9). Each field
/// is read when it's asked for, so one the operation doesn't need is never
/// looked at.
extension type const WatchOp(Map<String, Object?> json) {
  /// The watch's id for it: the same id sent twice is done once.
  Object? get id => json['id'];

  /// The protocol version it was sent in, if given.
  int? get version => switch (json['v']) {
    final int v => v,
    _ => null,
  };

  WatchOpName get name => WatchOpName.of(json['op']);

  /// The session it's for, as the watch names it.
  Object? get workoutId => json['workoutId'];

  /// The exercise entry and set it's about.
  Object? get entryId => json['entryId'];
  int? get setNo => json['setNo'] as int?;

  /// The set's id, when the watch logged it.
  String? get setId => json['setId'] as String?;

  /// When the watch logged it.
  DateTime? get at => DateTime.tryParse(json['at'] as String? ?? '');

  String get kind => json['kind'] as String? ?? 'WORKING';

  /// How hard the set was, as RPE, as the watch gave it.
  Object? get rpe => json['rpe'];

  /// The set's Rest tick, as the watch left it (FR-TRN-10).
  bool? get restOff => switch (json['restOff']) {
    final bool off => off,
    _ => null,
  };

  /// A set's rest, for a `rest` operation.
  int get restSeconds => json['restSeconds']! as int;

  /// A new set copies the one before (Do again).
  bool get again => json['again'] == true;

  /// What a `start` starts: the next session, another, a quick workout or
  /// a type, and its template or type.
  Object? get from => json['from'];
  String? get ref => json['ref'] as String?;
  int? get weekNo => json['weekNo'] as int?;

  /// What the watch measured (FR-WATCH-08), as whole numbers.
  int? get kcal => _int(json['kcal']);
  int? get heartRateAvg => _int(json['heartRateAvg']);
  int? get heartRateMax => _int(json['heartRateMax']);

  /// The set's figures, each one the watch sent.
  WatchFigures get figures => (
    load: _num(json['enteredAmount'] ?? json['load']),
    reps: _whole(json['reps']),
    seconds: _whole(json['durationSeconds']),
    meters: _num(json['distanceMeters'] ?? json['meters']),
    count: _whole(json['count']),
    value: _num(json['value']),
    rest: _whole(json['restSeconds']),
  );

  /// A whole number the watch sent, if it sent one.
  static int? _int(Object? value) => value is num ? value.round() : null;

  static num? _num(Object? value) => value is num ? value : null;

  static int? _whole(Object? value) => value is int ? value : null;
}

/// A set's figures from the watch, each null where it sent none.
typedef WatchFigures = ({
  num? load,
  int? reps,
  int? seconds,
  num? meters,
  int? count,
  num? value,
  int? rest,
});

/// Why the phone didn't do an operation, as the watch knows it.
enum WatchProblem {
  badOp('bad-op'),
  unsupported('unsupported'),
  noSession('no-session'),
  unknownSet('unknown-set'),
  loggedAlready('logged-already'),
  notReady('not-ready'),
  tooMany('too-many'),
  running('running'),

  /// What it changes isn't on the server any more (D80).
  gone('gone'),

  /// It clashes with a change made elsewhere first (D80).
  conflict('conflict'),
  refused('refused');

  const WatchProblem(this.wire);

  /// The problem for a change the server let go, by the rule every queue
  /// shares (D80); never [QueuedAnswer.retry], which the watch keeps.
  static WatchProblem of(QueuedAnswer answer) =>
      values.firstWhere((p) => p.wire == answer.name);

  /// Its name on the wire.
  final String wire;
}

/// The phone's answer to operation [id]: done, or not and why.
class WatchAck {
  const WatchAck(this.id, [this.problem]);

  final String id;
  final WatchProblem? problem;

  bool get ok => problem == null;

  Map<String, Object?> toJson() => {
    'v': watchProtocolVersion,
    'id': id,
    'ok': ok,
    'problem': ?problem?.wire,
  };
}
