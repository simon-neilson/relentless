import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';

import 'fake_backend.dart';
import 'recorded.dart';

typedef Json = Map<String, Object?>;

/// What the API answered for a made-up account's Log (recorded.dart): the
/// fake's answers take their shape from it, and
/// test/fakes/fake_log_backend_matches_api_test.dart holds its rules to it.
final _log = Recorded('log');

/// The [kind] of entry as the API sent it.
Json _recordedEntry(String kind) => [
  for (final entry
      in (_log.response('POST /api/v1/entries')['entries']! as List)
          .cast<Json>())
    if (entry['kind'] == kind) entry,
].single;

/// [fields] over every key of [recorded], the rest null.
Json _shaped(Json recorded, Json fields) => {
  for (final key in recorded.keys) key: null,
  ...fields,
};

/// When the fake says something happened.
const _now = '2026-11-29T01:00:00Z';

/// The Log tab's endpoints (M4) on top of a [FakeBackend]: today's assistant
/// conversation, entries and their changesets, and the library chips.
///
/// It only adds handlers to [FakeBackend.handlers], so the shared fake stays
/// as it is. A test scripts the coach with [onMessage] and [onAnswer], using
/// the event builders below:
///
/// ```dart
/// final log = FakeLogBackend(backend)
///   ..onMessage = (text, screen) => [
///     log.logged([log.food('Flat white', kcal: 120)]),
///     FakeLogBackend.text('Logged a flat white.'),
///   ];
/// ```
class FakeLogBackend {
  FakeLogBackend(this.backend) {
    backend.handlers.addAll({
      'POST /api/v1/conversations': (request) {
        final task = (request.body! as Json)['task'];
        if (task == 'assistant') return FakeBackend.json(201, _view());
        return FakeBackend.json(201, _startSide(task! as String));
      },
      'GET /api/v1/days/gaps': (_) =>
          FakeBackend.json(200, {'days': gaps, 'windowDays': 14}),
      'GET $_conversation': (_) => FakeBackend.json(200, _view()),
      'POST $_conversation/messages': (request) {
        final body = request.body! as Json;
        final text = body['text']! as String;
        // Like the server, a message sent again with the same id runs once.
        if (body['clientId'] case final String clientId
            when !received.add(clientId)) {
          return FakeBackend.json(200, {
            'conversationId': conversationId,
            'status': 'ACTIVE',
            'events': [
              {'type': 'STATUS', 'text': 'duplicate'},
              {'type': 'DONE', 'text': 'ACTIVE'},
            ],
          });
        }
        final said = <String, Object?>{'from': 'person', 'text': text};
        messages.add(said);
        final events = onMessage(text, body['screen'] as Json?);
        // A prompt to seek care is kept with what the person said.
        said['events'] = [
          for (final event in events)
            if (event['type'] == 'ALERT') event,
        ];
        return _turn(events, request: request);
      },
      'POST $_conversation/answers': (request) {
        final body = request.body! as Json;
        if (pendingQuestion?['toolUseId'] != body['toolUseId']) {
          return FakeBackend.problem(
            409,
            'That question has already been answered.',
          );
        }
        pendingQuestion = null;
        return _turn(onAnswer(body), request: request);
      },
      'GET /api/v1/entries': (request) {
        final query = request.options.queryParameters;
        final includeDeleted = query['includeDeleted'] == true;
        return FakeBackend.json(200, {
          'entries': [
            for (final entry in entries.values)
              if (entry['occurredOn'] == query['from'] &&
                  (includeDeleted || entry['deleted'] != true))
                entry,
          ],
        });
      },
      'GET /api/v1/history': (request) {
        final date = request.options.queryParameters['from'];
        return FakeBackend.json(200, {
          'changesets': [
            for (final MapEntry(key: id, value: entryIds)
                in changesets.entries.toList().reversed)
              if (entryIds.any(
                (entryId) => entries[entryId]?['occurredOn'] == date,
              ))
                _changesetView(id),
          ],
        });
      },
      'POST /api/v1/revert': (request) {
        final body = request.body! as Json;
        final dryRun = body['dryRun'] == true;
        return FakeBackend.json(200, {
          'changeset': dryRun
              ? null
              : _changesetView(
                  _changeset(const [], description: 'Put the day back'),
                ),
          'changes': revertChanges,
          'conflicts': revertConflicts,
          'dryRun': dryRun,
        });
      },
      'POST /api/v1/measurement-types': (request) {
        final body = request.body! as Json;
        createdTypes.add(body);
        final type =
            addMeasurementType(
                body['key']! as String,
                body['label']! as String,
                body['unit']! as String,
                confirmed: true,
              )
              ..['valueKind'] = body['valueKind']
              ..['aliases'] = body['aliases'] ?? const <String>[]
              ..['definition'] = body['definition']
              ..['seeded'] = false;
        return FakeBackend.json(201, type);
      },
      'GET /api/v1/library/foods/day': (request) {
        final date = request.options.queryParameters['date'] as String?;
        return FakeBackend.json(200, {
          'date': date,
          'foods': [
            for (final f in foodsOnDay.values)
              if (f['on'] == date) {...f}..remove('on'),
          ],
        });
      },
      'GET /api/v1/library/chips': (_) => FakeBackend.json(200, {
        'foods': chipFoods,
        'meals': chipMeals,
        'activities': chipActivities,
        'measurements': chipMeasurements,
      }),
    });
  }

  final FakeBackend backend;

  static const conversationId = 'c0000000-0000-4000-8000-000000000001';
  static const _conversation = '/api/v1/conversations/$conversationId';

  /// Conversations whose failed last turn was removed from the chat.
  final dismissed = <String>[];

  /// Serves removing [id]'s failed turn (`DELETE .../failure`).
  void serveDismiss(String id) {
    backend.handlers['DELETE /api/v1/conversations/$id/failure'] = (_) {
      dismissed.add(id);
      return ResponseBody.fromString('', 204);
    };
  }

  /// A message from earlier today that got no reply, as the API returns it:
  /// the person's words, then the note, both marked failed.
  List<Json> noReply(
    String text, {
    String? conversation,
    String task = 'assistant',
  }) {
    final id = conversation ?? conversationId;
    serveDismiss(id);
    return [
      {
        'from': 'person',
        'text': text,
        'conversationId': id,
        'task': task,
        'failed': true,
      },
      {
        'from': 'coach',
        'text': null,
        'events': [
          {
            'type': 'ERROR',
            'text':
                "This one didn't get a reply, so nothing from it was saved.",
          },
        ],
        'conversationId': id,
        'task': task,
        'failed': true,
      },
    ];
  }

  /// When streaming, the wait before each event, to see text arrive.
  Duration? streamPause;

  /// What's been said, as `GET /conversations/{id}` returns it.
  final messages = <Json>[];

  /// The client ids of the messages received, so one sent again runs once.
  final received = <String>{};

  /// The question waiting for an answer.
  Json? pendingQuestion;

  /// What the coach does with a message: the events, without DONE.
  List<Json> Function(String text, Json? screen) onMessage = (_, _) => [
    text('Noted.'),
  ];

  /// What the coach does with an answer: the events, without DONE.
  List<Json> Function(Json answer) onAnswer = (_) => [text('Thanks.')];

  /// The favourites, as `GET /library/chips` returns them.
  final chipFoods = <Json>[];
  final chipMeals = <Json>[];
  final chipActivities = <Json>[];
  final chipMeasurements = <Json>[];

  /// Every entry by id, deleted ones included.
  final entries = <String, Json>{};

  /// Changesets by id: the entries each one touched.
  final changesets = <String, List<String>>{};

  /// Changesets whose undo meets later changes, so the first try answers 409.
  final conflicted = <String>{};

  /// Changesets that have been undone.
  final undone = <String>{};

  /// What each changeset did, in a few words, for the history.
  final changesetDescriptions = <String, String>{};

  /// Days that have been closed.
  final closedDays = <String>{};

  /// What `POST /revert` says it would change, and the later changes in the
  /// way, for a dry run.
  List<Json> revertChanges = [];
  List<Json> revertConflicts = [];

  int _ids = 0;

  String _id(String prefix) =>
      '$prefix-0000-4000-8000-${'${++_ids}'.padLeft(12, '0')}';

  /// Unlogged days, newest first, as `GET /days/gaps` returns them.
  final gaps = <String>[];

  /// Photo and back-fill conversations started, by id, with their task.
  final sideConversations = <String, String>{};

  /// What the coach does with a message in a photo or back-fill
  /// conversation: the events, without DONE.
  List<Json> Function(String task, String text) onSideMessage = (_, _) => [
    text('Got it.'),
  ];

  /// What the coach does with photos: how many came, and what was said.
  List<Json> Function(int photos, String? text) onPhotos = (_, _) => [
    text('Looks good.'),
  ];

  /// The photos each `POST /photos` carried, and the text with them.
  final photoUploads = <({int photos, String? text, List<String> types})>[];

  Json _startSide(String task) {
    final id = _id('c1000000');
    sideConversations[id] = task;
    final path = '/api/v1/conversations/$id';
    backend.handlers['POST $path/messages'] = (request) {
      final text = (request.body! as Json)['text']! as String;
      return _turn(
        onSideMessage(task, text),
        conversationId: id,
        request: request,
      );
    };
    backend.handlers['POST $path/answers'] = (request) {
      final body = request.body! as Json;
      if (pendingQuestion?['toolUseId'] != body['toolUseId']) {
        return FakeBackend.problem(
          409,
          'That question has already been answered.',
        );
      }
      pendingQuestion = null;
      return _turn(onAnswer(body), conversationId: id, request: request);
    };
    backend.handlers['POST $path/photos'] = (request) {
      final form = request.options.data as FormData;
      final text = form.fields
          .where((field) => field.key == 'text')
          .map((field) => field.value)
          .firstOrNull;
      final files = form.files.where((file) => file.key == 'photos').toList();
      photoUploads.add((
        photos: files.length,
        text: text,
        types: [for (final file in files) '${file.value.contentType}'],
      ));
      return _turn(onPhotos(files.length, text), conversationId: id);
    };
    return {
      'id': id,
      'task': task,
      'status': 'ACTIVE',
      'day': '2026-11-29',
      'pendingQuestion': null,
      'messages': <Json>[],
    };
  }

  /// The id of the photo or back-fill conversation started last.
  String get lastSide => sideConversations.keys.last;

  // --- Events ---

  /// The APPLIED event for a proposed draft (FR-FOOD-04, FR-BACK-03).
  static Json draftProposed(
    String draftId, {
    String summary = 'Draft: 2 items to review',
  }) => {
    'type': 'APPLIED',
    'applied': {
      'kind': 'draft_proposed',
      'summary': summary,
      'changesetId': null,
      'detail': {'draftId': draftId},
    },
  };

  static Json text(String text) => {'type': 'TEXT', 'text': text};

  /// More of the reply as it's written; only when streaming.
  static Json delta(String text) => {'type': 'DELTA', 'text': text};

  /// Drop what's streamed so far; only when streaming.
  static Json reset() => {'type': 'STATUS', 'text': 'reset'};

  static Json error(String text) => {'type': 'ERROR', 'text': text};

  /// A prompt to seek medical care, for [signs] in what was written
  /// (FR-COACH-09). The API sends it before the reply and anything saved.
  static Json alert(
    String signs, {
    String level = 'URGENT',
    String careLine = 'Call 000 or go to the nearest emergency department.',
  }) => {
    'type': 'ALERT',
    'alert': {
      'level': level,
      'signs': signs,
      'advice':
          'Please get this checked rather than waiting to see if it passes.',
      'careLine': careLine,
    },
  };

  static Json navigate(
    String screen, [
    Map<String, String> params = const {},
  ]) => {
    'type': 'NAVIGATE',
    'navigation': {'screen': screen, 'params': params},
  };

  static Json handoff(String task, String input) => {
    'type': 'HANDOFF',
    'handoff': {'task': task, 'input': input},
  };

  /// A question, which leaves the conversation waiting for its answer.
  Json question(
    String type,
    String prompt, {
    List<(String, String)> options = const [],
    String? unit,
    num? min,
    num? max,
    bool allowSkip = true,
    String? why,
  }) => _ask({
    'toolUseId': _id('toolu'),
    'type': type,
    'prompt': prompt,
    'options': [
      for (final (value, label) in options) {'value': value, 'label': label},
    ],
    'unit': unit,
    'min': min,
    'max': max,
    'allowSkip': allowSkip,
    'why': why,
    'preview': null,
  });

  /// A change to confirm, with its preview.
  Json confirm(String prompt, {Object? preview, String? why}) => _ask({
    'toolUseId': _id('toolu'),
    'type': 'confirm',
    'prompt': prompt,
    'options': <Json>[],
    'unit': null,
    'min': null,
    'max': null,
    'allowSkip': false,
    'why': why,
    'preview': preview,
  });

  Json _ask(Json question) {
    pendingQuestion = question;
    return {
      'type': question['type'] == 'confirm' ? 'CONFIRM' : 'QUESTION',
      'question': question,
    };
  }

  /// Saves [logged] as one changeset, and the APPLIED event for it.
  Json logged(List<Json> logged, {String? summary}) {
    final changesetId = _changeset([
      for (final entry in logged) entry['id']! as String,
    ]);
    return {
      'type': 'APPLIED',
      'applied': {
        'kind': 'entries_logged',
        'summary':
            summary ??
            'Logged ${logged.map((entry) => entry['description']).join(', ')}',
        'changesetId': changesetId,
        'detail': logged,
      },
    };
  }

  // --- Entries ---

  /// A food entry, stored and served.
  Json food(
    String description, {
    num? kcal,
    num? protein,
    num? carbs,
    num? fat,
    String provenance = 'ESTIMATED',
    String? time,
    String on = '2026-11-29',
    Json? more,
  }) => _entry({
    'kind': 'FOOD',
    'occurredOn': on,
    'time': time,
    'description': description,
    'source': 'CHAT',
    'provenance': provenance,
    'confidence': provenance == 'PRECISE' ? 1.0 : 0.7,
    'food': {
      'mealSlot': 'SNACK',
      'kcal': kcal,
      'proteinG': ?protein,
      'carbsG': ?carbs,
      'fatG': ?fat,
      ...?more,
    },
    'activity': null,
    'measurement': null,
  });

  /// An activity, stored and served.
  Json activity(
    String description, {
    String? type,
    num? durationMin,
    num? activeKcal,
    String provenance = 'ESTIMATED',
    String? time,
    String on = '2026-11-29',
  }) => _entry({
    'kind': 'ACTIVITY',
    'occurredOn': on,
    'time': time,
    'description': description,
    'source': 'CHAT',
    'provenance': provenance,
    'confidence': provenance == 'PRECISE' ? 1.0 : 0.7,
    'food': null,
    'activity': {
      'type': type,
      'durationMin': durationMin,
      'activeKcal': activeKcal,
    },
    'measurement': null,
  });

  /// A measurement, stored and served.
  Json measurement(
    String typeKey,
    String label,
    num value,
    String unit, {
    String on = '2026-11-29',
    String? time,
  }) => _entry({
    'kind': 'MEASUREMENT',
    'occurredOn': on,
    'time': time,
    'description': label,
    'source': 'CHAT',
    'provenance': null,
    'confidence': null,
    'food': null,
    'activity': null,
    'measurement': {
      'typeKey': typeKey,
      'label': label,
      'unit': unit,
      'valueKind': 'NUMBER',
      'value': value,
      'value2': null,
      'text': null,
      'note': null,
      'definitionVersion': 1,
    },
  });

  Json _entry(Json fields) {
    final id = _id('e0000000');
    final recorded = _recordedEntry(fields['kind']! as String);
    final entry = <String, Object?>{
      ..._shaped(recorded, {
        'assumptions': <String>[],
        'deleted': false,
        'excluded': false,
        'createdAt': _now,
        'version': 0,
      }),
      'id': id,
      ...fields,
      for (final part in const ['food', 'activity', 'measurement'])
        part: switch (fields[part]) {
          final Json given => _shaped(
            (recorded[part] ?? _recordedEntry('FOOD')['food'])! as Json,
            given,
          ),
          _ => null,
        },
    };
    entries[id] = entry;
    _serveEntry(entry);
    return entry;
  }

  void _serveEntry(Json entry) {
    final path = '/api/v1/entries/${entry['id']}';
    backend.handlers['GET $path'] = (_) => FakeBackend.json(200, entry);
    backend.handlers['PATCH $path'] = (request) {
      final patch = request.body! as Json;
      if (_stale(entry, patch['expectedVersion'])) return _changedElsewhere();
      final before = jsonEncode(entry);
      for (final key in ['description', 'time', 'occurredOn', 'provenance']) {
        if (patch[key] != null) entry[key] = patch[key];
      }
      if (patch['clearTime'] == true) entry['time'] = null;
      for (final kind in ['food', 'activity', 'measurement']) {
        if (patch[kind] case final Json changes) {
          (entry[kind]! as Json).addAll({
            for (final MapEntry(:key, :value) in changes.entries) key: ?value,
          });
        }
      }
      // As the database: only a change that changed something raises it.
      if (jsonEncode(entry) != before) {
        entry['version'] = (entry['version']! as int) + 1;
      }
      return _changed([entry]);
    };
    backend.handlers['DELETE $path'] = (request) {
      final expected = request.options.queryParameters['expectedVersion'];
      if (_stale(entry, expected)) return _changedElsewhere();
      entry['version'] = (entry['version']! as int) + 1;
      entry['deleted'] = true;
      return _changed([entry], deleting: true);
    };
    backend.handlers['POST $path/restore'] = (_) {
      entry['version'] = (entry['version']! as int) + 1;
      entry['deleted'] = false;
      return _changed([entry]);
    };
  }

  /// Whether a change made from [expected] is refused, because [entry] has
  /// moved on since (FR-SYNC-05). No version isn't checked.
  bool _stale(Json entry, Object? expected) =>
      expected != null && expected != entry['version'];

  ResponseBody _changedElsewhere() => FakeBackend.problem(
    409,
    'Changed on another device',
    reason: 'CHANGED_ELSEWHERE',
  );

  /// An EntryChangeResult for [touched], as a new changeset.
  ResponseBody _changed(
    List<Json> touched, {
    int status = 200,
    bool deleting = false,
  }) => FakeBackend.json(status, {
    'changesetId': _changeset(
      [for (final entry in touched) entry['id']! as String],
      description: deleting
          ? 'Deleted ${touched.map((entry) => entry['description']).join(', ')}'
          : null,
      deleting: deleting,
    ),
    'entries': touched,
    'undoSeconds': 10,
  });

  /// What a change to [entryId] looks like in a changeset, as the API
  /// describes it.
  Json _change(String entryId, String action) {
    final entry = entries[entryId];
    final measurement = entry?['measurement'] as Json?;
    String figure(Object? value) => switch (value) {
      final num n when n == n.roundToDouble() => '${n.round()}',
      _ => '$value',
    };
    return {
      'entityType': switch (entry?['kind']) {
        'MEASUREMENT' => 'measurement',
        'ACTIVITY' => 'activity_entry',
        _ => 'food_entry',
      },
      'entityId': entryId,
      'action': action,
      'description': switch (measurement) {
        null => entry?['description'],
        final m => '${m['label']} ${figure(m['value'])} ${m['unit']}',
      },
      'occurredOn': entry?['occurredOn'],
    };
  }

  String _changeset(
    List<String> entryIds, {
    String? description,
    bool deleting = false,
  }) {
    final id = _id('c5000000');
    changesets[id] = entryIds;
    changesetDescriptions[id] =
        description ??
        entryIds.map((entryId) => entries[entryId]?['description']).join(', ');
    backend.handlers['POST /api/v1/changesets/$id/undo'] = (request) {
      final body = request.body as Json?;
      final mode = body?['conflictMode'] as String?;
      // Undoing a log deletes its entries; undoing a delete brings them back.
      // Newest first, as the API undoes them.
      final changes = [
        for (final entryId in entryIds.reversed)
          _change(entryId, deleting ? 'RESTORED' : 'DELETED'),
      ];
      final conflicts = conflicted.contains(id) ? [changes.last] : <Json>[];
      if (conflicts.isNotEmpty && (mode == null || mode == 'ASK')) {
        return ResponseBody.fromString(
          jsonEncode({
            'detail': _undoConflict['detail'],
            'status': 409,
            'title': 'Conflict',
            'conflicts': conflicts,
          }),
          409,
          headers: {
            Headers.contentTypeHeader: ['application/problem+json'],
          },
        );
      }
      undone.add(id);
      for (final entryId in entryIds) {
        final entry = entries[entryId];
        if (entry == null || entry['deleted'] == !deleting) continue;
        entry['deleted'] = !deleting;
        entry['version'] = (entry['version']! as int) + 1;
      }
      final undo = _id('c5000000');
      return FakeBackend.json(200, {
        'changeset': {
          'id': undo,
          'origin': 'UNDO',
          'description': 'Undo: ${changesetDescriptions[id]}',
          'createdAt': _now,
          'undoes': id,
          'revertedAt': null,
          'revertedBy': null,
          'changes': changes,
          'changeCount': changes.length,
        },
        'changes': changes,
        'conflicts': conflicts,
        'dryRun': false,
      });
    };
    return id;
  }

  /// The API's answer to an undo that later changes are in the way of.
  static final _undoConflict =
      _log.exchanges.firstWhere((exchange) => exchange.status == 409).response!
          as Json;

  // --- The library ---

  /// A chip for a measurement logged often; a tap asks for the number, which
  /// goes to `POST /entries` and comes back as a measurement entry.
  void addMeasurementChip(String typeKey, String label, String unit, num last) {
    chipMeasurements.add({
      'typeKey': typeKey,
      'label': label,
      'unit': unit,
      'last': last,
      'times': 3,
    });
    backend.handlers['POST /api/v1/entries'] = (request) {
      final input =
          ((request.body! as Json)['entries']! as List).single as Json;
      final sent = input['measurement']! as Json;
      return _changed([
        measurement(
          sent['typeKey']! as String,
          label,
          sent['value']! as num,
          sent['unit']! as String,
          on: input['occurredOn'] as String? ?? '2026-11-29',
        ),
      ], status: 201);
    };
  }

  /// A food chip, which logs one entry when tapped.
  void addFoodChip(
    String name, {
    num kcal = 100,
    num? carbs,
    String basis = 'PER_SERVING',
    num? serveSize,
    String? servingNote,
  }) {
    final id = _id('f0000000');
    chipFoods.add(
      _shaped(_recordedFood, {
        'id': id,
        'name': name,
        'aliases': <String>[],
        'basis': basis,
        'servingNote': servingNote,
        'serveSize': serveSize,
        'kcal': kcal,
        'carbsG': carbs,
        'provenance': 'PRECISE',
        'useCount': 3,
        'version': 1,
      }),
    );
    // The unit an entry of it is counted in, and the one serves are set in.
    final countUnit = switch (basis) {
      'PER_100G' => 'g',
      'PER_100ML' => 'ml',
      'PER_PIECE' => 'piece',
      _ => 'serving',
    };
    final measured = countUnit == 'g' || countUnit == 'ml';
    String described(num? serves) =>
        serves == 1 ? name : '${serves ?? '?'} × $name';
    Json amounts(num? serves, {num? quantity, String? unit}) => {
      'kcal': kcal * (serves ?? 1),
      'carbsG': carbs == null ? null : carbs * (serves ?? 1),
      'quantity':
          quantity ??
          (measured ? (serveSize ?? 0) * (serves ?? 1) : serves ?? 1),
      'unit': unit ?? countUnit,
      'foodItemId': id,
    };
    Json logged(num? serves, String on, {num? quantity, String? unit}) => food(
      described(serves),
      provenance: 'PRECISE',
      on: on,
      more: amounts(serves, quantity: quantity, unit: unit),
    );
    backend.handlers['POST /api/v1/library/foods/$id/log'] = (request) {
      final body = request.body! as Json;
      final on = body['occurredOn'] as String? ?? '2026-11-29';
      return _changed([logged(1, on)], status: 201);
    };
    // A tap adds a serve to the day's entry of the food, and the day's amount
    // can be set; both keep one entry a day (D76).
    ResponseBody setServes(
      Json body,
      num? serves, {
      num? quantity,
      String? unit,
    }) {
      final on = body['occurredOn'] as String? ?? '2026-11-29';
      final key = '$id@$on';
      final existing = foodsOnDay[key];
      final entry = existing == null
          ? logged(serves, on, quantity: quantity, unit: unit)
          : (entries[existing['entryId']]!
              ..['version'] =
                  (entries[existing['entryId']]!['version']! as int) + 1
              ..['description'] = described(serves)
              ..['food'] = {
                ...(entries[existing['entryId']]!['food']! as Json),
                ...amounts(serves, quantity: quantity, unit: unit),
              });
      foodsOnDay[key] = {
        'foodItemId': id,
        'entryId': entry['id'],
        'serves': serves,
        'quantity': quantity ?? serves ?? 1,
        'unit': unit ?? (measured ? 'serve' : countUnit),
        'kcal': kcal * (serves ?? 1),
        'on': on,
      };
      return _changed([entry], status: 200);
    }

    backend.handlers['POST /api/v1/library/foods/$id/tap'] = (request) {
      final body = request.body! as Json;
      final on = body['occurredOn'] as String? ?? '2026-11-29';
      final now = foodsOnDay['$id@$on']?['serves'] as num? ?? 0;
      return setServes(body, now + 1);
    };
    backend.handlers['PUT /api/v1/library/foods/$id/day'] = (request) {
      final body = request.body! as Json;
      final quantity = body['quantity']! as num;
      final unit = body['unit'] as String?;
      final inUnit = unit == 'ml' || unit == 'g';
      return setServes(
        body,
        !inUnit
            ? quantity
            : serveSize == null
            ? null
            : quantity / serveSize,
        quantity: quantity,
        unit: unit,
      );
    };
  }

  /// A library food as the API sent it.
  static final _recordedFood = _log.response('POST /api/v1/library/foods');

  /// Each library food's entry on a day, by "id@date", as
  /// `GET /library/foods/day` returns them.
  final foodsOnDay = <String, Json>{};

  // --- Days ---

  /// Serves the days from [from] to [to], as `GET /days/{date}` and closing
  /// and reopening them.
  void serveDays(DateTime from, DateTime to) {
    for (
      var day = from;
      !day.isAfter(to);
      day = day.add(const Duration(days: 1))
    ) {
      final date =
          '${day.year}-${'${day.month}'.padLeft(2, '0')}-${'${day.day}'.padLeft(2, '0')}';
      final path = '/api/v1/days/$date';
      backend.handlers['GET $path'] = (_) => FakeBackend.json(200, _day(date));
      backend.handlers['POST $path/close'] = (_) {
        closedDays.add(date);
        return FakeBackend.json(200, _day(date));
      };
      backend.handlers['POST $path/reopen'] = (_) {
        closedDays.remove(date);
        return FakeBackend.json(200, _day(date));
      };
    }
  }

  Json _day(String date) {
    final onDay = [
      for (final entry in entries.values)
        if (entry['occurredOn'] == date && entry['deleted'] != true) entry,
    ];
    // By time, those with none last, then as logged, as the API lists them.
    final ordered = [for (final (index, entry) in onDay.indexed) (index, entry)]
      ..sort((a, b) {
        final (at, bt) = (a.$2['time'] as String?, b.$2['time'] as String?);
        if (at == bt) return a.$1.compareTo(b.$1);
        if (at == null || bt == null) return at == null ? 1 : -1;
        return at.compareTo(bt);
      });
    final logged = [for (final (_, entry) in ordered) entry];
    num sum(String kind, String field) => logged.fold<num>(
      0,
      (total, entry) => total + (((entry[kind] as Json?)?[field] as num?) ?? 0),
    );
    return {
      'date': date,
      'status': closedDays.contains(date)
          ? 'CLOSED'
          : logged.isEmpty
          ? 'UNLOGGED'
          : 'OPEN',
      'closedAt': closedDays.contains(date) ? _now : null,
      'autoClosed': false,
      'totals': {
        'kcal': sum('food', 'kcal'),
        'proteinG': sum('food', 'proteinG'),
        'carbsG': sum('food', 'carbsG'),
        'fatG': sum('food', 'fatG'),
        'sugarG': 0,
        'fibreG': 0,
        'alcoholStd': 0,
        'activeKcal': sum('activity', 'activeKcal'),
        'steps': 0,
        'foodCount': logged.where((e) => e['kind'] == 'FOOD').length,
        'activityCount': logged.where((e) => e['kind'] == 'ACTIVITY').length,
        'measurementCount': logged
            .where((e) => e['kind'] == 'MEASUREMENT')
            .length,
      },
      'entries': logged,
    };
  }

  Json _changesetView(String id) => {
    'id': id,
    'origin': 'CHAT',
    'description': changesetDescriptions[id] ?? '',
    'createdAt': _now,
    'undoes': null,
    'revertedAt': undone.contains(id) ? '2026-11-29T02:00:00Z' : null,
    'revertedBy': null,
    'changes': [
      for (final entryId in changesets[id] ?? const <String>[])
        _change(entryId, 'CREATED'),
    ],
    'changeCount': (changesets[id] ?? const <String>[]).length,
  };

  // --- Drafts ---

  /// Drafts by id, as the fake keeps them.
  final drafts = <String, Json>{};

  /// A draft to review: food items by day (description and kcal), and any
  /// proposals as (title, body).
  String addDraft(
    String title,
    Map<String, List<(String, num)>> days, {
    List<(String, String)> proposals = const [],
  }) {
    final id = _id('d0000000');
    final draft = <String, Object?>{
      'id': id,
      'origin': 'BACKFILL',
      'status': 'OPEN',
      'title': title,
      'createdAt': '2026-11-29T01:00:00Z',
      'conversationId': null,
      'importJobId': null,
      'items': [
        for (final MapEntry(key: date, value: items) in days.entries)
          for (final (description, kcal) in items)
            <String, Object?>{
              'id': _id('a0000000'),
              'status': 'INCLUDED',
              'entry': {
                'kind': 'FOOD',
                'occurredOn': date,
                'time': null,
                'description': description,
                'provenance': 'RECONSTRUCTED',
                'confidence': 0.5,
                'assumptions': <String>[],
                'food': {'kcal': kcal},
                'activity': null,
                'measurement': null,
              },
              'sourceRef': null,
              'note': null,
              'committedEntryId': null,
            },
      ],
      'proposals': [
        for (final (title, body) in proposals)
          <String, Object?>{
            'id': _id('b0000000'),
            'kind': 'CONTEXT_EVENT',
            'title': title,
            'body': body,
            'validFrom': days.keys.first,
            'validTo': days.keys.last,
            'status': 'PROPOSED',
          },
      ],
    };
    drafts[id] = draft;
    final path = '/api/v1/drafts/$id';
    backend.handlers['GET /api/v1/drafts'] = (_) => FakeBackend.json(200, {
      'drafts': [for (final draft in drafts.values) _draftSummary(draft)],
    });
    backend.handlers['GET $path'] = (_) =>
        FakeBackend.json(200, _draftView(draft));
    backend.handlers['DELETE $path'] = (_) {
      draft['status'] = 'DISCARDED';
      return ResponseBody.fromString('', 204);
    };
    backend.handlers['PATCH $path'] = (request) {
      final body = request.body! as Json;
      final items = (draft['items']! as List).cast<Json>();
      for (final change in (body['items'] as List? ?? const []).cast<Json>()) {
        final item = items.firstWhere((item) => item['id'] == change['id']);
        switch (change['op']) {
          case 'EXCLUDE':
            item['status'] = 'EXCLUDED';
          case 'INCLUDE':
            item['status'] = 'INCLUDED';
          case 'UPDATE':
            item['entry'] = change['entry'];
          case 'REMOVE':
            items.remove(item);
        }
      }
      final proposals = (draft['proposals']! as List).cast<Json>();
      for (final decision
          in (body['proposalDecisions'] as List? ?? const []).cast<Json>()) {
        proposals.firstWhere(
          (proposal) => proposal['id'] == decision['id'],
        )['status'] = decision['status'];
      }
      return FakeBackend.json(200, _draftView(draft));
    };
    backend.handlers['POST $path/commit'] = (request) {
      final dates = ((request.body as Json?)?['dates'] as List?)
          ?.cast<String>();
      final saved = <String>[];
      for (final item in (draft['items']! as List).cast<Json>()) {
        final entry = item['entry']! as Json;
        if (item['status'] != 'INCLUDED' ||
            (dates != null && !dates.contains(entry['occurredOn']))) {
          continue;
        }
        final logged = food(
          entry['description']! as String,
          kcal: (entry['food']! as Json)['kcal'] as num?,
          provenance: 'RECONSTRUCTED',
          on: entry['occurredOn']! as String,
        );
        item
          ..['status'] = 'COMMITTED'
          ..['committedEntryId'] = logged['id'];
        saved.add(logged['id']! as String);
      }
      if ((draft['items']! as List).cast<Json>().every(
        (item) => item['status'] != 'INCLUDED',
      )) {
        draft['status'] = 'COMMITTED';
      }
      final changesetId = saved.isEmpty ? null : _changeset(saved);
      if (changesetId != null) {
        ((draft['changesets'] ??= <Json>[]) as List).add(<String, Object?>{
          'id': changesetId,
          'createdAt': '2026-11-29T02:00:00Z',
          'revertedAt': null,
        });
      }
      return FakeBackend.json(200, {
        'changesetId': changesetId,
        'draft': _draftView(draft),
      });
    };
    return id;
  }

  Json _draftView(Json draft) {
    final items = (draft['items']! as List).cast<Json>();
    final dates = <String>{
      for (final item in items)
        (item['entry']! as Json)['occurredOn']! as String,
    }.toList()..sort();
    return {
      for (final key in [
        'id',
        'origin',
        'status',
        'title',
        'createdAt',
        'conversationId',
        'importJobId',
        'proposals',
      ])
        key: draft[key],
      'changesets': draft['changesets'] ?? const <Json>[],
      'days': [
        for (final date in dates)
          () {
            final onDay = [
              for (final item in items)
                if ((item['entry']! as Json)['occurredOn'] == date) item,
            ];
            return {
              'date': date,
              'kcal': onDay
                  .where((item) => item['status'] != 'EXCLUDED')
                  .fold<num>(
                    0,
                    (total, item) =>
                        total +
                        ((((item['entry']! as Json)['food'] as Json?)?['kcal']
                                as num?) ??
                            0),
                  ),
              'committed': onDay.every((item) => item['status'] != 'INCLUDED'),
              'items': onDay,
            };
          }(),
      ],
    };
  }

  Json _draftSummary(Json draft) {
    final view = _draftView(draft);
    return {
      for (final key in ['id', 'origin', 'status', 'title', 'createdAt'])
        key: draft[key],
      'days': (view['days']! as List).length,
      'items': (draft['items']! as List).length,
    };
  }

  // --- Library management ---

  /// The library's foods, meals and activities, archived ones removed.
  final libraryFoods = <Json>[];
  final libraryMeals = <Json>[];
  final libraryActivities = <Json>[];

  /// What `GET /library/suggestions` offers.
  Json suggestions = {'foods': <Json>[], 'meals': <Json>[]};

  /// Serves the library's lists, and adding to them.
  void serveLibrary() {
    final kinds = {
      'foods': (libraryFoods, 'f1000000'),
      'meals': (libraryMeals, 'f2000000'),
      'activities': (libraryActivities, 'f3000000'),
    };
    for (final MapEntry(key: kind, value: (list, prefix)) in kinds.entries) {
      final path = '/api/v1/library/$kind';
      backend.handlers['GET $path'] = (_) =>
          FakeBackend.json(200, {kind: list});
      backend.handlers['POST $path'] = (request) {
        final fields = <String, Object?>{
          'id': _id(prefix),
          'aliases': <String>[],
          ...(request.body! as Json),
          'useCount': 0,
          'lastUsedAt': null,
          'version': 1,
        };
        // Foods come back with every field, as the API sends them.
        final item = kind == 'foods' ? _shaped(_recordedFood, fields) : fields;
        _serveLibraryItem(kind, list, item);
        list.add(item);
        return FakeBackend.json(201, item);
      };
      for (final item in list) {
        _serveLibraryItem(kind, list, item);
      }
    }
    backend.handlers['GET /api/v1/library/suggestions'] = (_) =>
        FakeBackend.json(200, suggestions);
  }

  /// A food in the library, for [serveLibrary] to serve.
  Json libraryFood(
    String name, {
    num kcal = 100,
    String basis = 'PER_SERVING',
  }) {
    final food = _shaped(_recordedFood, {
      'id': _id('f1000000'),
      'name': name,
      'aliases': <String>[],
      'basis': basis,
      'kcal': kcal,
      'provenance': 'PRECISE',
      'useCount': 4,
      'version': 1,
    });
    libraryFoods.add(food);
    return food;
  }

  void _serveLibraryItem(String kind, List<Json> list, Json item) {
    final path = '/api/v1/library/$kind/${item['id']}';
    backend.handlers['PUT $path'] = (request) {
      final body = {...request.body! as Json};
      if (_stale(item, body.remove('expectedVersion'))) {
        return _changedElsewhere();
      }
      item
        ..addAll(body)
        ..['version'] = ((item['version'] as int?) ?? 1) + 1;
      return FakeBackend.json(200, item);
    };
    backend.handlers['DELETE $path'] = (request) {
      final expected = request.options.queryParameters['expectedVersion'];
      if (_stale(item, expected)) return _changedElsewhere();
      list.remove(item);
      return ResponseBody.fromString('', 204);
    };
  }

  // --- Measurement types ---

  final measurementTypes = <Json>[];

  /// The bodies sent to `POST /measurement-types`.
  final createdTypes = <Json>[];
  final _definitionVersions = <String, List<Json>>{};

  /// A measurement type with a seeded definition.
  /// A measurement type as the API sent it.
  static final _recordedType =
      (_log.response('GET /api/v1/measurement-types')['types']! as List).first
          as Json;

  Json addMeasurementType(
    String key,
    String label,
    String unit, {
    bool confirmed = false,
  }) {
    final id = _id('m0000000');
    final type = <String, Object?>{
      ..._shaped(_recordedType, {}),
      'id': id,
      'key': key,
      'label': label,
      'unit': unit,
      'valueKind': 'NUMBER',
      'aliases': <String>[],
      'accepts': <String>[unit],
      'definition': {
        'what': 'Around the belly, just below the navel',
        'how': 'Tape snug, after a relaxed breath out',
        'timing': 'Morning, before food',
        'equipment': 'The same tape',
      },
      'definitionVersion': 1,
      'definitionConfirmed': confirmed,
      'seeded': true,
      'sensitive': false,
      'archivedAt': null,
    };
    measurementTypes.add(type);
    _definitionVersions[id] = [
      {
        'version': 1,
        'definition': type['definition'],
        'equivalentToPrevious': false,
        'changedAt': '2026-11-01T00:00:00Z',
      },
    ];
    backend.handlers['GET /api/v1/measurement-types'] = (_) =>
        FakeBackend.json(200, {'types': measurementTypes});
    backend.handlers['PATCH /api/v1/measurement-types/$id'] = (request) {
      final change = request.body! as Json;
      if (change['confirm'] == true) type['definitionConfirmed'] = true;
      if (change['archived'] case final bool archived) {
        type['archivedAt'] = archived ? '2026-11-29T02:00:00Z' : null;
      }
      if (change['definition'] case final Json definition) {
        final version = (type['definitionVersion']! as int) + 1;
        type
          ..['definition'] = definition
          ..['definitionVersion'] = version
          ..['definitionConfirmed'] = true;
        _definitionVersions[id]!.add({
          'version': version,
          'definition': definition,
          'equivalentToPrevious': change['equivalentToPrevious'] ?? false,
          'changedAt': '2026-11-29T02:00:00Z',
        });
      }
      return FakeBackend.json(200, type);
    };
    backend.handlers['GET /api/v1/measurement-types/$id/versions'] = (_) =>
        FakeBackend.json(200, {'versions': _definitionVersions[id]});
    return type;
  }

  // --- Responses ---

  Json _view() => {
    'id': conversationId,
    'task': 'assistant',
    'status': pendingQuestion == null ? 'ACTIVE' : 'WAITING',
    'day': '2026-11-29',
    'pendingQuestion': pendingQuestion,
    'messages': [
      for (final (index, message) in messages.indexed)
        {
          'seq': index + 1,
          'from': message['from'],
          'text': message['text'],
          'events': message['events'] ?? <Json>[],
          'at': '2026-11-29T01:00:00Z',
          'conversationId': message['conversationId'] ?? conversationId,
          'task': message['task'] ?? 'assistant',
          'failed': message['failed'] ?? false,
        },
    ],
  };

  ResponseBody _turn(
    List<Json> events, {
    String? conversationId,
    FakeRequest? request,
  }) {
    final waiting = pendingQuestion != null;
    final done = {'type': 'DONE', 'text': waiting ? 'WAITING' : 'ACTIVE'};
    if (request?.options.responseType == ResponseType.stream) {
      return _stream([...events, done]);
    }
    events = [
      for (final event in events)
        if (!_streamingOnly(event)) event,
    ];
    // Only the assistant's turns are in its history.
    if (conversationId == null) {
      messages.add({
        'from': 'coach',
        'text': events
            .where((event) => event['type'] == 'TEXT')
            .map((event) => event['text'])
            .join('\n'),
        'events': [
          for (final event in events)
            if (event['type'] == 'APPLIED') event,
        ],
      });
    }
    return FakeBackend.json(200, {
      'conversationId': conversationId ?? FakeLogBackend.conversationId,
      'status': waiting ? 'WAITING' : 'ACTIVE',
      'events': [...events, done],
    });
  }

  static bool _streamingOnly(Json event) =>
      event['type'] == 'DELTA' ||
      (event['type'] == 'STATUS' && event['text'] == 'reset');

  /// The turn as Server-Sent Events, as `text/event-stream` sends it: each
  /// reply first in DELTA pieces, a word at a time, then whole.
  ResponseBody _stream(List<Json> events) {
    final chunks = <String>[];
    void send(Json event) =>
        chunks.add('event:${event['type']}\ndata:${jsonEncode(event)}\n\n');
    for (final event in events) {
      if (event['type'] == 'TEXT') {
        final words = (event['text']! as String).split(' ');
        for (final (index, word) in words.indexed) {
          send(delta(index == 0 ? word : ' $word'));
        }
      }
      send(event);
    }
    final pause = streamPause;
    return ResponseBody(
      Stream.fromIterable(chunks).asyncMap((chunk) async {
        if (pause != null) await Future<void>.delayed(pause);
        return Uint8List.fromList(utf8.encode(chunk));
      }),
      200,
      headers: {
        Headers.contentTypeHeader: ['text/event-stream'],
      },
    );
  }
}
