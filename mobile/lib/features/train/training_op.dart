import '../../api/generated/relentless_api.dart';

/// A change to the session still to reach the server: replayed in order.
/// Every one carries ids made on the phone, so replaying it twice is harmless.
///
/// Each kind is made from the API's own request type, so a body can only hold
/// what the API takes: a field renamed or dropped there fails to compile here,
/// rather than being lost on the way, offline (FR-TRN-15). Stored as method,
/// path and body with the [format] it was made in, so changes queued by an
/// older version of the app still go: when a body's shape changes, raise
/// [format] and bring older ones up to it in [TrainingOp.fromJson].
class TrainingOp {
  const TrainingOp._(this.method, this.path, this.body);

  /// The shape of the bodies this version of the app queues. 0 is the shape
  /// before ops carried one, which is the same as 1.
  static const format = 1;

  /// An op as stored. Formats 0 and 1 have the same bodies, so nothing needs
  /// bringing up yet. One from a newer app goes as it is, and the server says
  /// if it can't take it.
  factory TrainingOp.fromJson(Map<String, Object?> json) {
    return TrainingOp._(
      json['method']! as String,
      json['path']! as String,
      json['body'] as Map<String, Object?>?,
    );
  }

  /// Starts a session, with the time it started on the phone.
  factory TrainingOp.start(StartWorkoutRequest request) =>
      TrainingOp._('POST', '/api/v1/workouts', request.toJson());

  /// Adds an exercise to the session.
  factory TrainingOp.addExercise(
    String workoutId,
    AddWorkoutExerciseRequest request,
  ) => TrainingOp._(
    'POST',
    '/api/v1/workouts/$workoutId/exercises',
    request.toJson(),
  );

  /// Changes an exercise of the session: its planned sets, say.
  factory TrainingOp.updateExercise(
    String workoutId,
    String entryId,
    UpdateWorkoutExerciseRequest request,
  ) => TrainingOp._(
    'PATCH',
    '/api/v1/workouts/$workoutId/exercises/$entryId',
    request.toJson(),
  );

  /// Logs a set.
  factory TrainingOp.logSet(String workoutId, LogSetRequest request) =>
      TrainingOp._(
        'POST',
        '/api/v1/workouts/$workoutId/sets',
        request.toJson(),
      );

  /// Changes a set that was logged.
  factory TrainingOp.updateSet(String setId, UpdateSetRequest request) =>
      TrainingOp._('PATCH', '/api/v1/sets/$setId', request.toJson());

  /// Changes the session: its notes, say.
  factory TrainingOp.updateWorkout(
    String workoutId,
    UpdateWorkoutRequest request,
  ) => TrainingOp._('PATCH', '/api/v1/workouts/$workoutId', request.toJson());

  /// Changes an exercise in the library: its notes or bar, say.
  factory TrainingOp.updateLibraryExercise(
    String exerciseId,
    UpdateExerciseRequest request,
  ) => TrainingOp._('PATCH', '/api/v1/exercises/$exerciseId', request.toJson());

  /// Finishes the session.
  factory TrainingOp.finish(String workoutId, FinishWorkoutRequest request) =>
      TrainingOp._(
        'POST',
        '/api/v1/workouts/$workoutId/finish',
        request.toJson(),
      );

  /// Discards the session.
  factory TrainingOp.discard(String workoutId) =>
      TrainingOp._('DELETE', '/api/v1/workouts/$workoutId', null);

  final String method;
  final String path;
  final Map<String, Object?>? body;

  static final _finishPath = RegExp(r'^/api/v1/workouts/([^/]+)/finish$');

  /// The session this finishes, if it's a finish.
  String? get finishes => _finishPath.firstMatch(path)?.group(1);

  /// Whether this starts a session.
  bool get starts => method == 'POST' && path == '/api/v1/workouts';

  /// Whether this belongs to session [workoutId]: starts it, or changes it
  /// by its path.
  bool isFor(String workoutId) =>
      body?['id'] == workoutId ||
      path == '/api/v1/workouts/$workoutId' ||
      path.startsWith('/api/v1/workouts/$workoutId/');

  /// Whether this changes the same thing as [other], the same way, so a
  /// change still waiting can be replaced rather than added to.
  bool sameChangeAs(TrainingOp other) =>
      method == other.method &&
      path == other.path &&
      body?.keys.join() == other.body?.keys.join();

  static final _setPath = RegExp(r'^/api/v1/sets/([^/]+)$');

  /// The logged set this changes, if it changes or logs over one: its id.
  String? get setId {
    if (_setPath.firstMatch(path)?.group(1) case final id?) return id;
    if (method == 'POST' && path.endsWith('/sets')) {
      return body?['id'] as String?;
    }
    return null;
  }

  /// This change, made from version [version] of its set (FR-SYNC-05): the
  /// server refuses it if the set has moved on since. A change that already
  /// names a version, or one to no known set, goes as it is.
  TrainingOp madeFrom(int? version) {
    final body = this.body;
    if (version == null ||
        body == null ||
        body.containsKey('expectedVersion')) {
      return this;
    }
    return TrainingOp._(method, path, {...body, 'expectedVersion': version});
  }

  Map<String, Object?> toJson() => {
    'format': format,
    'method': method,
    'path': path,
    'body': body,
  };
}
