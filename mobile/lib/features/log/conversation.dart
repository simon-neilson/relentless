import 'dart:typed_data';

import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_config.dart';
import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// The assistant conversation (§4.16, §8.5), called by hand rather than
/// through the generated client.
///
/// The generated client can't stream (Server-Sent Events), and it couldn't
/// read the free-form JSON fields (`MessageRequest.screen`,
/// `AnswerRequest.value`, `Applied.detail`, `Question.preview`) until #46
/// typed them as `JsonNode`. The JSON calls stay here too, so one set of
/// models ([Turn], [CoachEvent]) reads both the streamed and the plain replies.
class ConversationApi {
  ConversationApi(this._dio);

  final Dio _dio;

  static const _base = '/api/v1/conversations';

  /// Marks a call as needing the access token, as the generated client does.
  static final _secured = Options(
    extra: {
      'openapi.security': [
        {'bearer': <String>[]},
      ],
    },
    contentType: Headers.jsonContentType,
    responseType: ResponseType.json,
  );

  /// A turn with the coach: secured, and waiting as long as a turn can take.
  static final _turn = _secured.copyWith(
    receiveTimeout: ApiConfig.turnReceiveTimeout,
  );

  /// Today's assistant conversation, with what's been said so far.
  Future<ConversationSnapshot> open() => start('assistant');

  /// A conversation for [task]: `assistant`, `photo` or `backfill`. [fresh]
  /// starts a new one even if today's is open.
  Future<ConversationSnapshot> start(String task, {bool fresh = false}) async =>
      ConversationSnapshot.fromJson(await startJson(task, fresh: fresh));

  /// As [start], as the API's JSON, so the chat can be kept on the phone.
  Future<Map<String, Object?>> startJson(
    String task, {
    bool fresh = false,
  }) async {
    final response = await _dio.post<Map<String, Object?>>(
      _base,
      data: ConversationStartRequest(
        task: task,
        fresh: fresh ? true : null,
      ).toJson(),
      options: _secured,
    );
    return response.data!;
  }

  /// Sends 1 to 4 photos of a meal or a label, with an optional description,
  /// to a photo conversation (FR-FOOD-04).
  ///
  /// [clientId] and [saidAt] are for photos queued offline (NFR-UX-06): sent
  /// twice, they run once, and they're logged when they were taken.
  Future<Turn> sendPhotos(
    String conversationId,
    List<Uint8List> photos, {
    String? text,
    String? clientId,
    DateTime? saidAt,
  }) async {
    final form = FormData()
      ..files.addAll([
        for (final (index, photo) in photos.indexed)
          MapEntry(
            'photos',
            MultipartFile.fromBytes(
              photo,
              filename: 'photo-${index + 1}.jpg',
              contentType: DioMediaType('image', 'jpeg'),
            ),
          ),
      ]);
    if (text != null && text.trim().isNotEmpty) {
      form.fields.add(MapEntry('text', text.trim()));
    }
    if (clientId != null) form.fields.add(MapEntry('clientId', clientId));
    if (saidAt != null) {
      form.fields.add(MapEntry('saidAt', saidAt.toUtc().toIso8601String()));
    }
    final response = await _dio.post<Map<String, Object?>>(
      '$_base/${Uri.encodeComponent(conversationId)}/photos',
      data: form,
      options: _turn.copyWith(
        contentType: Headers.multipartFormDataContentType,
      ),
    );
    return Turn.fromJson(response.data!);
  }

  /// Sends what the person typed or said, with what's on screen (FR-NLI-04).
  /// [clientId] is made on the phone, so a message sent again after a dropped
  /// connection runs once; [saidAt] is when it was written, for one that
  /// waited in the queue (NFR-UX-06).
  Future<Turn> send(
    String conversationId,
    String text, {
    required Map<String, Object?> screen,
    String? clientId,
    DateTime? saidAt,
  }) async {
    final response = await _dio.post<Map<String, Object?>>(
      '$_base/${Uri.encodeComponent(conversationId)}/messages',
      data: _message(text, screen, clientId, saidAt),
      options: _turn,
    );
    return Turn.fromJson(response.data!);
  }

  static Map<String, Object?> _message(
    String text,
    Map<String, Object?> screen,
    String? clientId,
    DateTime? saidAt,
  ) => ConversationMessageRequest(
    text: text,
    screen: JsonNode(screen),
    clientId: clientId,
    saidAt: saidAt,
  ).toJson();

  static Map<String, Object?> _answer(
    String toolUseId,
    Object? value,
    bool? skipped,
    bool? confirmed,
  ) => ConversationAnswerRequest(
    toolUseId: toolUseId,
    value: value == null ? null : JsonNode(value),
    skipped: skipped,
    confirmed: confirmed,
  ).toJson();

  /// Removes a message that got no reply from the Log chat, for good: the
  /// conversation's last turn, and the note after it.
  Future<void> dismissFailure(String conversationId) => _dio.delete<void>(
    '$_base/${Uri.encodeComponent(conversationId)}/failure',
    options: _secured,
  );

  /// Answers a question, skips it, or confirms or cancels a change.
  Future<Turn> answer(
    String conversationId,
    String toolUseId, {
    Object? value,
    bool? skipped,
    bool? confirmed,
  }) async {
    final response = await _dio.post<Map<String, Object?>>(
      '$_base/${Uri.encodeComponent(conversationId)}/answers',
      data: _answer(toolUseId, value, skipped, confirmed),
      options: _turn,
    );
    return Turn.fromJson(response.data!);
  }

  /// As [send], streamed over Server-Sent Events (§6.6, NFR-UX-02): each
  /// event as it happens, with the reply in DELTA pieces before it comes
  /// whole in TEXT.
  Stream<CoachEvent> streamSend(
    String conversationId,
    String text, {
    required Map<String, Object?> screen,
    String? clientId,
    DateTime? saidAt,
  }) => _stream(
    '$_base/${Uri.encodeComponent(conversationId)}/messages',
    _message(text, screen, clientId, saidAt),
  );

  /// As [answer], streamed.
  Stream<CoachEvent> streamAnswer(
    String conversationId,
    String toolUseId, {
    Object? value,
    bool? skipped,
    bool? confirmed,
  }) => _stream(
    '$_base/${Uri.encodeComponent(conversationId)}/answers',
    _answer(toolUseId, value, skipped, confirmed),
  );

  Stream<CoachEvent> _stream(String path, Map<String, Object?> body) async* {
    final Response<ResponseBody> response;
    try {
      response = await _dio.post<ResponseBody>(
        path,
        data: body,
        options: _turn.copyWith(
          responseType: ResponseType.stream,
          headers: {'Accept': 'text/event-stream'},
        ),
      );
    } on DioException catch (error) {
      // A refusal's problem document arrives as a stream too.
      final failed = error.response;
      if (failed?.data case final ResponseBody problem) {
        throw await _problem(problem, failed!.statusCode);
      }
      rethrow;
    }
    yield* parseEvents(_lines(response.data!));
  }

  static Stream<String> _lines(ResponseBody body) => body.stream
      .cast<List<int>>()
      .transform(utf8.decoder)
      .transform(const LineSplitter());

  static Future<ApiProblem> _problem(ResponseBody body, int? status) async {
    final text = (await _lines(body).toList()).join('\n');
    try {
      if (jsonDecode(text) case final Map<String, Object?> problem) {
        return ApiProblem(
          kind: ApiProblemKind.refused,
          status: status,
          detail: problem['detail'] as String?,
          reason: problem['reason'] as String?,
        );
      }
    } on FormatException {
      // Not a problem document.
    }
    return ApiProblem(kind: ApiProblemKind.unexpected, status: status);
  }

  /// Turns Server-Sent Event lines into events: each event's `data` is one
  /// AgentEvent as JSON. Comments and unreadable events are skipped.
  static Stream<CoachEvent> parseEvents(Stream<String> lines) async* {
    final data = StringBuffer();
    CoachEvent? take() {
      final text = data.toString();
      data.clear();
      if (text.trim().isEmpty) return null;
      try {
        if (jsonDecode(text) case final Map<String, Object?> event) {
          return CoachEvent.fromJson(event);
        }
      } on FormatException {
        // Skipped.
      }
      return null;
    }

    await for (final line in lines) {
      if (line.isEmpty) {
        if (take() case final event?) yield event;
      } else if (line.startsWith('data:')) {
        if (data.isNotEmpty) data.write('\n');
        final value = line.substring(5);
        data.write(value.startsWith(' ') ? value.substring(1) : value);
      }
    }
    if (take() case final event?) yield event;
  }
}

final conversationApiProvider = Provider<ConversationApi>(
  (ref) => ConversationApi(ref.watch(dioProvider)),
);

/// A conversation as the chat shows it.
class ConversationSnapshot {
  const ConversationSnapshot({
    required this.id,
    required this.messages,
    this.pendingQuestion,
  });

  factory ConversationSnapshot.fromJson(Map<String, Object?> json) =>
      ConversationSnapshot(
        id: json['id']! as String,
        messages: [
          for (final message in _maps(json['messages']))
            ConversationMessage.fromJson(message),
        ],
        pendingQuestion: switch (json['pendingQuestion']) {
          final Map<String, Object?> question => CoachQuestion.fromJson(
            question,
          ),
          _ => null,
        },
      );

  final String id;
  final List<ConversationMessage> messages;

  /// The question waiting for an answer, if any.
  final CoachQuestion? pendingQuestion;
}

/// One message in the history: what someone said, and what came of it.
class ConversationMessage {
  const ConversationMessage({
    required this.fromPerson,
    this.text,
    this.events = const [],
    this.conversationId,
    this.task,
    this.failed = false,
  });

  factory ConversationMessage.fromJson(Map<String, Object?> json) =>
      ConversationMessage(
        fromPerson: json['from'] == 'person',
        text: json['text'] as String?,
        events: [
          for (final event in _maps(json['events'])) CoachEvent.fromJson(event),
        ],
        conversationId: json['conversationId'] as String?,
        task: json['task'] as String?,
        failed: json['failed'] == true,
      );

  final bool fromPerson;
  final String? text;
  final List<CoachEvent> events;

  /// The conversation it was said in: the day's chat spans several.
  final String? conversationId;

  /// That conversation's task: `assistant`, `photo` or `backfill`.
  final String? task;

  /// Said in a turn that got no reply, or the note saying so.
  final bool failed;
}

/// What came of a message or an answer.
class Turn {
  const Turn({
    required this.waiting,
    required this.events,
    this.conversationId,
  });

  factory Turn.fromJson(Map<String, Object?> json) => Turn(
    conversationId: json['conversationId'] as String?,
    waiting: json['status'] == 'WAITING',
    events: [
      for (final event in _maps(json['events'])) CoachEvent.fromJson(event),
    ],
  );

  /// Where later messages go. When a turn ended with no reply, the next
  /// message carries on in a new conversation, and this is its id.
  final String? conversationId;

  /// A question needs an answer before the coach carries on.
  final bool waiting;

  /// The message had already reached the server, so nothing ran again: the
  /// conversation has what came of it.
  bool get duplicate => events.any(
    (event) => event.type == CoachEventType.status && event.text == 'duplicate',
  );
  final List<CoachEvent> events;
}

/// One AgentEvent (§6.6). The field for its [type] is set.
class CoachEvent {
  const CoachEvent({
    required this.type,
    this.text,
    this.applied,
    this.question,
    this.navigation,
    this.handoffTask,
    this.handoffInput,
    this.conversationId,
    this.alert,
  });

  factory CoachEvent.fromJson(Map<String, Object?> json) => CoachEvent(
    type: CoachEventType.from(json['type']),
    text: json['text'] as String?,
    conversationId: json['conversationId'] as String?,
    alert: switch (json['alert']) {
      final Map<String, Object?> alert => _careAlert(alert),
      _ => null,
    },
    applied: switch (json['applied']) {
      final Map<String, Object?> applied => CoachApplied.fromJson(applied),
      _ => null,
    },
    question: switch (json['question']) {
      final Map<String, Object?> question => CoachQuestion.fromJson(question),
      _ => null,
    },
    navigation: switch (json['navigation']) {
      final Map<String, Object?> navigation => CoachNavigation.fromJson(
        navigation,
      ),
      _ => null,
    },
    handoffTask: switch (json['handoff']) {
      {'task': final String task} => task,
      _ => null,
    },
    handoffInput: switch (json['handoff']) {
      {'input': final String input} => input,
      _ => null,
    },
  );

  final CoachEventType type;
  final String? text;
  final CoachApplied? applied;
  final CoachQuestion? question;
  final CoachNavigation? navigation;
  final String? handoffTask;

  /// The request handed on, in the person's words.
  final String? handoffInput;

  /// On a STATUS of `continued`: the new conversation the chat moved to.
  final String? conversationId;

  /// On an ALERT: the prompt to seek medical care, for a warning sign in what
  /// the person wrote (FR-COACH-09).
  final MedicalAlert? alert;
}

/// A prompt to seek medical care, read so that it always shows: a field this
/// version of the app can't read is left empty, and a level it doesn't know is
/// shown as urgent, the safer of the two.
MedicalAlert _careAlert(Map<String, Object?> json) {
  String? words(String field) => switch (json[field]) {
    final String value => value,
    _ => null,
  };
  return MedicalAlert(
    level: MedicalAlertLevel.values.firstWhere(
      (level) => level.value == json['level'],
      orElse: () => MedicalAlertLevel.urgent,
    ),
    signs: words('signs') ?? '',
    advice: words('advice') ?? '',
    careLine: words('careLine') ?? '',
  );
}

enum CoachEventType {
  status,

  /// More of the reply as it's written, when streaming; TEXT then has it whole.
  delta,
  text,
  applied,
  question,
  confirm,
  navigate,
  handoff,

  /// A warning sign in what the person wrote: a prompt to seek medical care
  /// (FR-COACH-09). It comes before the reply and anything the turn saves.
  alert,
  error,
  done,

  /// A type this version of the app doesn't know. Ignored.
  unknown;

  static CoachEventType from(Object? json) => values.firstWhere(
    (type) => type.name.toUpperCase() == json,
    orElse: () => unknown,
  );
}

/// Something the coach did, with Undo when [changesetId] is set.
class CoachApplied {
  const CoachApplied({
    required this.kind,
    required this.summary,
    this.changesetId,
    this.entries = const [],
    this.draftId,
  });

  factory CoachApplied.fromJson(Map<String, Object?> json) => CoachApplied(
    draftId: switch (json['detail']) {
      {'draftId': final String id} => id,
      _ => null,
    },
    kind: json['kind'] as String? ?? '',
    summary: json['summary'] as String? ?? '',
    changesetId: json['changesetId'] as String?,
    // For logged and changed entries, the detail is the entries themselves.
    entries: switch (json['detail']) {
      final List<Object?> detail => [
        for (final item in detail)
          if (item case final Map<String, Object?> entry
              when entry.containsKey('kind') && entry.containsKey('id'))
            Entry.fromJson(entry),
      ],
      _ => const [],
    },
  );

  /// Such as `entries_logged`, `entries_changed` or `undone`.
  final String kind;

  /// One line, like "Logged 2 flat whites at 9:10 am".
  final String summary;
  final String? changesetId;
  final List<Entry> entries;

  /// For `draft_proposed`: the draft to review (FR-FOOD-04, FR-BACK-03).
  final String? draftId;
}

/// A question to answer with native controls, or a change to confirm
/// (FR-NLI-06).
class CoachQuestion {
  const CoachQuestion({
    required this.toolUseId,
    required this.type,
    required this.prompt,
    this.options = const [],
    this.unit,
    this.min,
    this.max,
    this.allowSkip = true,
    this.why,
    this.preview,
  });

  factory CoachQuestion.fromJson(Map<String, Object?> json) => CoachQuestion(
    toolUseId: json['toolUseId']! as String,
    type: QuestionType.from(json['type']),
    prompt: json['prompt'] as String? ?? '',
    options: [
      for (final option in _maps(json['options']))
        (
          value: option['value'] as String? ?? '',
          label: option['label'] as String? ?? '',
        ),
    ],
    unit: json['unit'] as String?,
    min: json['min'] as num?,
    max: json['max'] as num?,
    allowSkip: json['allowSkip'] as bool? ?? false,
    why: json['why'] as String?,
    preview: json['preview'],
  );

  final String toolUseId;
  final QuestionType type;
  final String prompt;
  final List<({String value, String label})> options;
  final String? unit;
  final num? min;
  final num? max;
  final bool allowSkip;
  final String? why;

  /// For a confirmation, what will change, as the tool described it.
  final Object? preview;
}

enum QuestionType {
  singleChoice('single_choice'),
  multipleChoice('multiple_choice'),
  number('number'),
  range('range'),
  date('date'),
  dateRange('date_range'),
  yesNo('yes_no'),
  shortText('short_text'),
  longText('long_text'),
  confirm('confirm');

  const QuestionType(this.value);

  final String value;

  /// An unknown type is asked as short text, which can answer anything.
  static QuestionType from(Object? json) =>
      values.firstWhere((type) => type.value == json, orElse: () => shortText);
}

/// A screen the coach wants to open (FR-NLI-02).
class CoachNavigation {
  const CoachNavigation({required this.screen, this.params = const {}});

  factory CoachNavigation.fromJson(
    Map<String, Object?> json,
  ) => CoachNavigation(
    screen: json['screen'] as String? ?? '',
    params: {
      for (final MapEntry(:key, :value)
          in ((json['params'] as Map<String, Object?>?) ?? const {}).entries)
        if (value is String) key: value,
    },
  );

  final String screen;
  final Map<String, String> params;
}

Iterable<Map<String, Object?>> _maps(Object? list) =>
    (list as List<Object?>? ?? const []).whereType<Map<String, Object?>>();
