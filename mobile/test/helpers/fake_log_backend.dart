import 'package:dio/dio.dart';

import 'fake_backend.dart';

typedef Json = Map<String, Object?>;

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
      'POST /api/v1/conversations': (_) => FakeBackend.json(201, _view()),
      'GET $_conversation': (_) => FakeBackend.json(200, _view()),
      'POST $_conversation/messages': (request) {
        final body = request.body! as Json;
        final text = body['text']! as String;
        messages.add({'from': 'person', 'text': text});
        return _turn(onMessage(text, body['screen'] as Json?));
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
        return _turn(onAnswer(body));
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
      'GET /api/v1/library/chips': (_) => FakeBackend.json(200, {
        'foods': chipFoods,
        'meals': chipMeals,
        'activities': chipActivities,
      }),
    });
  }

  final FakeBackend backend;

  static const conversationId = 'c0000000-0000-4000-8000-000000000001';
  static const _conversation = '/api/v1/conversations/$conversationId';

  /// What's been said, as `GET /conversations/{id}` returns it.
  final messages = <Json>[];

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

  // --- Events ---

  static Json text(String text) => {'type': 'TEXT', 'text': text};

  static Json error(String text) => {'type': 'ERROR', 'text': text};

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
    String provenance = 'ESTIMATED',
    String? time,
    String on = '2026-11-29',
  }) => _entry({
    'kind': 'FOOD',
    'occurredOn': on,
    'time': time,
    'description': description,
    'source': 'CHAT',
    'provenance': provenance,
    'confidence': 0.7,
    'food': {'mealSlot': 'SNACK', 'kcal': kcal},
    'activity': null,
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
    final entry = <String, Object?>{
      'id': id,
      ...fields,
      'assumptions': <String>[],
      'deleted': false,
      'excluded': false,
      'createdAt': '2026-11-29T01:00:00Z',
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
      return _changed([entry]);
    };
    backend.handlers['DELETE $path'] = (_) {
      entry['deleted'] = true;
      return _changed([entry]);
    };
    backend.handlers['POST $path/restore'] = (_) {
      entry['deleted'] = false;
      return _changed([entry]);
    };
  }

  /// An EntryChangeResult for [touched], as a new changeset.
  ResponseBody _changed(List<Json> touched, {int status = 200}) =>
      FakeBackend.json(status, {
        'changesetId': _changeset([
          for (final entry in touched) entry['id']! as String,
        ]),
        'entries': touched,
        'undoSeconds': 10,
      });

  String _changeset(List<String> entryIds, {String? description}) {
    final id = _id('c5000000');
    changesets[id] = entryIds;
    changesetDescriptions[id] =
        description ??
        entryIds.map((entryId) => entries[entryId]?['description']).join(', ');
    backend.handlers['POST /api/v1/changesets/$id/undo'] = (request) {
      final body = request.body as Json?;
      final mode = body?['conflictMode'] as String?;
      if (conflicted.contains(id) && (mode == null || mode == 'ASK')) {
        return ResponseBody.fromString(
          '{"status":409,"detail":"Later changes touched the same entries.",'
          '"conflicts":[{"entityType":"entry","entityId":"${entryIds.first}",'
          '"action":"CHANGED","description":"Flat white","occurredOn":"2026-11-29"}]}',
          409,
          headers: {
            Headers.contentTypeHeader: ['application/problem+json'],
          },
        );
      }
      undone.add(id);
      for (final entryId in entryIds) {
        entries[entryId]?['deleted'] = true;
      }
      return FakeBackend.json(200, {
        'changeset': null,
        'changes': <Json>[],
        'conflicts': <Json>[],
        'dryRun': false,
      });
    };
    return id;
  }

  // --- The library ---

  /// A food chip, which logs one entry when tapped.
  void addFoodChip(String name, {num kcal = 100}) {
    final id = _id('f0000000');
    chipFoods.add({
      'id': id,
      'name': name,
      'aliases': <String>[],
      'basis': 'PER_SERVING',
      'servingNote': null,
      'kcal': kcal,
      'proteinG': null,
      'carbsG': null,
      'fatG': null,
      'sugarG': null,
      'fibreG': null,
      'alcoholStd': null,
      'provenance': 'PRECISE',
      'useCount': 3,
      'lastUsedAt': null,
    });
    backend.handlers['POST /api/v1/library/foods/$id/log'] = (request) {
      final body = request.body! as Json;
      final entry = food(
        name,
        kcal: kcal,
        provenance: 'PRECISE',
        on: body['occurredOn'] as String? ?? '2026-11-29',
      );
      return _changed([entry], status: 201);
    };
  }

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
    final logged = [
      for (final entry in entries.values)
        if (entry['occurredOn'] == date && entry['deleted'] != true) entry,
    ];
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
      'closedAt': null,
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
    'createdAt': '2026-11-29T01:00:00Z',
    'undoes': null,
    'revertedAt': undone.contains(id) ? '2026-11-29T02:00:00Z' : null,
    'revertedBy': null,
    'changes': [
      for (final entryId in changesets[id] ?? const <String>[])
        {
          'entityType': 'entry',
          'entityId': entryId,
          'action': 'CREATED',
          'description': entries[entryId]?['description'],
          'occurredOn': entries[entryId]?['occurredOn'],
        },
    ],
  };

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
        },
    ],
  };

  ResponseBody _turn(List<Json> events) {
    final waiting = pendingQuestion != null;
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
    return FakeBackend.json(200, {
      'conversationId': conversationId,
      'status': waiting ? 'WAITING' : 'ACTIVE',
      'events': [
        ...events,
        {'type': 'DONE', 'text': waiting ? 'WAITING' : 'ACTIVE'},
      ],
    });
  }
}
