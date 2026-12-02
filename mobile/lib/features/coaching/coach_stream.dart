import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// One event from a coaching run streamed over Server-Sent Events (SPEC §6.6,
/// NFR-UX-02). The backend sends `phase`, `text`, `reset`, then `done` or
/// `error`.
sealed class CoachEvent {
  const CoachEvent();
}

/// What the coach is doing now: thinking, checking data or revising.
final class CoachPhase extends CoachEvent {
  const CoachPhase(this.phase);
  final String phase;
}

/// More of the answer.
final class CoachText extends CoachEvent {
  const CoachText(this.delta);
  final String delta;
}

/// The text so far was a step on the way; drop it.
final class CoachReset extends CoachEvent {
  const CoachReset();
}

/// The finished output.
final class CoachDone extends CoachEvent {
  const CoachDone(this.output);
  final CoachOutput output;
}

/// The run couldn't finish.
final class CoachFailed extends CoachEvent {
  const CoachFailed(this.code, this.message);
  final String code;
  final String message;
}

/// Why the coach couldn't start: the backend's problem `code`, such as
/// `AI_CONSENT_NEEDED`, `BUDGET_PAUSED` or `ALREADY_GENERATING`, or `OFFLINE`.
class CoachProblem implements Exception {
  const CoachProblem(this.code, this.detail, {this.status});

  final String code;
  final String? detail;
  final int? status;

  @override
  String toString() => 'CoachProblem($code, $status)';
}

/// Calls the coach's streaming endpoints. The generated client can't stream,
/// so these go through the same Dio, marked as secured so the token is added.
class CoachStreams {
  const CoachStreams(this._dio);

  final Dio _dio;

  static const _secured = {
    'openapi.security': [
      {'bearer': <String>[]},
    ],
  };

  /// Today's briefing; `regenerate` writes a new one even if today's is ready.
  Stream<CoachEvent> briefing({bool regenerate = false}) => _post(
    '/api/v1/briefings/today',
    query: {if (regenerate) 'regenerate': true},
  );

  /// The weekly review of the last full week (FR-COACH-04).
  Stream<CoachEvent> weeklyReview({bool regenerate = false}) => _post(
    '/api/v1/reviews/weekly',
    query: {if (regenerate) 'regenerate': true},
  );

  /// The review of a gym session just finished (FR-COACH-03). A review
  /// already written for the session comes back at once as `done`.
  Stream<CoachEvent> sessionReview(String sessionId) =>
      _post('/api/v1/reviews/sessions/$sessionId');

  /// A question, or a follow-up to an earlier answer (FR-COACH-05).
  Stream<CoachEvent> ask(String question, {String? followUpOf}) => _post(
    '/api/v1/coach/questions',
    data: {'question': question, 'followUpOf': followUpOf},
  );

  /// A question about one figure on a Show the working sheet, or a follow-up
  /// to an earlier answer about it (FR-TRD-11).
  Stream<CoachEvent> askAboutWorking({
    required String figure,
    String? date,
    required String question,
    String? followUpOf,
  }) => _post(
    '/api/v1/stats/working/questions',
    data: {
      'figure': figure,
      'date': date,
      'question': question,
      'followUpOf': followUpOf,
    },
  );

  Stream<CoachEvent> _post(
    String path, {
    Map<String, Object?>? query,
    Object? data,
  }) async* {
    Response<ResponseBody> response;
    try {
      response = await _dio.post<ResponseBody>(
        path,
        queryParameters: query,
        data: data,
        options: Options(
          responseType: ResponseType.stream,
          extra: _secured,
          headers: {'Accept': 'text/event-stream'},
          // Coaching can take a few minutes; the stream ends it, not a timer.
          receiveTimeout: const Duration(minutes: 6),
          validateStatus: (_) => true,
        ),
      );
    } on DioException catch (e) {
      throw CoachProblem('OFFLINE', null, status: e.response?.statusCode);
    }
    final body = response.data;
    final status = response.statusCode ?? 0;
    if (body == null) {
      throw CoachProblem('FAILED', null, status: status);
    }
    final lines = body.stream
        .cast<List<int>>()
        .transform(utf8.decoder)
        .transform(const LineSplitter());
    if (status != 200) {
      throw await _problem(lines, status);
    }
    yield* parseEvents(lines);
  }

  static Future<CoachProblem> _problem(Stream<String> lines, int status) async {
    final text = (await lines.toList()).join('\n');
    try {
      final body = jsonDecode(text);
      if (body is Map) {
        return CoachProblem(
          body['code'] as String? ?? 'FAILED',
          body['detail'] as String?,
          status: status,
        );
      }
    } on FormatException {
      // Not a problem document: fall through.
    }
    return CoachProblem('FAILED', null, status: status);
  }

  /// Turns Server-Sent Event lines into events. Unknown events are skipped.
  static Stream<CoachEvent> parseEvents(Stream<String> lines) async* {
    String? name;
    final data = StringBuffer();
    await for (final line in lines) {
      if (line.isEmpty) {
        if (name != null) {
          final event = _event(name, data.toString());
          if (event != null) yield event;
        }
        name = null;
        data.clear();
      } else if (line.startsWith('event:')) {
        name = line.substring(6).trim();
      } else if (line.startsWith('data:')) {
        data.write(line.substring(5));
      }
    }
    if (name != null) {
      final event = _event(name, data.toString());
      if (event != null) yield event;
    }
  }

  static CoachEvent? _event(String name, String data) {
    final Object? json = data.trim().isEmpty ? null : jsonDecode(data);
    final map = json is Map<String, Object?> ? json : const <String, Object?>{};
    return switch (name) {
      'phase' => CoachPhase(map['phase'] as String? ?? 'THINKING'),
      'text' => CoachText(map['delta'] as String? ?? ''),
      'reset' => const CoachReset(),
      'done' => CoachDone(CoachOutput.fromJson(map)),
      'error' => CoachFailed(
        map['code'] as String? ?? 'FAILED',
        map['message'] as String? ?? '',
      ),
      _ => null,
    };
  }
}

final coachStreamsProvider = Provider<CoachStreams>(
  (ref) => CoachStreams(ref.watch(dioProvider)),
);

/// A coaching run as the screen shows it: the text so far, then the output,
/// or why it stopped.
class CoachRun {
  const CoachRun({
    this.text = '',
    this.phase,
    this.output,
    this.failure,
    this.problem,
  });

  final String text;
  final String? phase;
  final CoachOutput? output;

  /// The run started but couldn't finish: the backend's code and message.
  final CoachFailed? failure;

  /// The run couldn't start.
  final CoachProblem? problem;

  bool get running => output == null && failure == null && problem == null;

  CoachRun copyWith({
    String? text,
    String? phase,
    CoachOutput? output,
    CoachFailed? failure,
    CoachProblem? problem,
  }) => CoachRun(
    text: text ?? this.text,
    phase: phase ?? this.phase,
    output: output ?? this.output,
    failure: failure ?? this.failure,
    problem: problem ?? this.problem,
  );
}

/// Folds a stream of events into what the screen shows, step by step.
Stream<CoachRun> follow(Stream<CoachEvent> events) async* {
  var run = const CoachRun();
  yield run;
  try {
    await for (final event in events) {
      run = switch (event) {
        CoachPhase(:final phase) => run.copyWith(phase: phase),
        CoachText(:final delta) => run.copyWith(text: run.text + delta),
        CoachReset() => CoachRun(phase: run.phase),
        CoachDone(:final output) => run.copyWith(output: output),
        CoachFailed() => run.copyWith(failure: event),
      };
      yield run;
    }
  } on CoachProblem catch (problem) {
    yield run.copyWith(problem: problem);
    return;
  }
  if (run.running) {
    // The stream ended without done or error: the connection dropped.
    yield run.copyWith(problem: const CoachProblem('OFFLINE', null));
  }
}
