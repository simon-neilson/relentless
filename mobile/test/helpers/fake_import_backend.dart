import 'package:dio/dio.dart';

import 'fake_backend.dart';
import 'fake_log_backend.dart';

/// The import endpoints (FR-BACK-06) on top of the Log fakes: upload, the
/// mapping Claude proposes or the user sets, the run and its draft.
///
/// [nextUpload] is the import the next upload makes, such as [dietSheet] or
/// [otherSheet]. Daily totals are ready at once; itemising advances by
/// [daysPerPoll] each time the import is fetched, then makes its draft.
class FakeImportBackend {
  FakeImportBackend(this.log) {
    backend.handlers.addAll({
      'GET /api/v1/imports': (_) => FakeBackend.json(200, {
        'imports': [
          for (final job in jobs.values.toList().reversed) _summary(job),
        ],
      }),
      'POST /api/v1/imports': (request) {
        final file = (request.options.data! as FormData).files.single.value;
        uploads.add((name: file.filename!, length: file.length));
        final job = add(nextUpload..['fileName'] = file.filename);
        return FakeBackend.json(200, job);
      },
    });
  }

  final FakeLogBackend log;

  FakeBackend get backend => log.backend;

  /// Imports by id.
  final jobs = <String, Json>{};

  /// What was uploaded: each file's name and size.
  final uploads = <({String name, int length})>[];

  /// The sheets sent to `POST /imports/{id}/gym-grid`.
  final gymGridRequests = <String>[];

  /// Exercise names in Train's library, as the gym-grid import adds them.
  final library = <String>{};

  /// The bodies sent to `POST /imports/{id}/mapping`.
  final mappingRequests = <Json>[];

  /// The import the next upload makes.
  Json nextUpload = otherSheet();

  /// What Claude proposes for a sheet it's asked to map.
  Json proposed = {
    'dateColumn': 'Day',
    'kcal': 'Energy',
    'notes': 'Food eaten',
    'provenance': 'ESTIMATED',
  };

  /// What itemising would cost, as the API estimates it.
  Json estimate = {
    'model': 'claude-sonnet-5-5',
    'days': 30,
    'inputTokens': 24000,
    'outputTokens': 9000,
    'costAud': 0.42,
  };

  /// A problem for `POST /imports/{id}/run` to answer with, such as a paused
  /// budget, as (status, detail).
  (int, String)? runProblem;

  int daysPerPoll = 15;
  int _ids = 0;

  /// The old Diet sheet as a workbook: recognised from its headers, with its
  /// gym grid left for Train.
  static Json dietSheet() => {
    'kind': 'XLSX',
    'status': 'MAPPED',
    'sheets': [
      {
        'name': 'Diet',
        'headers': ['Date', 'Kcal', 'Protein', 'Workout', 'Notes'],
        'rows': 30,
        'gymGrid': false,
      },
      {
        'name': 'Gym',
        'headers': <String>[],
        'rows': 12,
        'gymGrid': true,
        'sessions': [
          {
            'name': 'Push',
            'exercises': ['Machine decline press', 'Cable flies flat'],
          },
          {
            'name': 'Pull',
            'exercises': ['Iso lateral row'],
          },
        ],
      },
    ],
    'sheet': 'Diet',
    'headers': ['Date', 'Kcal', 'Protein', 'Workout', 'Notes'],
    'preview': [
      ['2/3/2026', '2100', '160', 'x', 'Eggs, chicken salad, steak'],
      ['3/3/2026', '1950', '150', '', 'Oats, wrap, curry'],
    ],
    'rows': 30,
    'mapping': {
      'sheet': 'Diet',
      'dateColumn': 'Date',
      'kcal': 'Kcal',
      'proteinG': 'Protein',
      'notes': 'Notes',
      'activities': [
        {'column': 'Workout', 'type': 'workout'},
      ],
      'provenance': 'PRECISE',
    },
    'mappingSource': 'DETECTED',
    'notes': [
      'The sheet "Gym" is a gym-block grid with 3 exercises in 2 sessions. '
          "It isn't logged here, but its exercises can start Train's exercise "
          'library.',
    ],
  };

  /// A sheet the importer doesn't know: it needs a mapping.
  static Json otherSheet() => {
    'kind': 'CSV',
    'status': 'NEEDS_MAPPING',
    'sheets': [
      {
        'name': 'Sheet1',
        'headers': ['Day', 'Energy', 'Food eaten'],
        'rows': 30,
        'gymGrid': false,
      },
    ],
    'sheet': 'Sheet1',
    'headers': ['Day', 'Energy', 'Food eaten'],
    'preview': [
      ['2026-03-02', '2100', 'Eggs on toast, a pie, pasta'],
    ],
    'rows': 30,
    'notes': <String>[],
  };

  /// Adds an import, as an upload would, and serves it.
  Json add(Json fields) {
    final id = 'f0000000-0000-4000-8000-${'${++_ids}'.padLeft(12, '0')}';
    final job = <String, Object?>{
      'fileName': 'food.csv',
      'mapping': null,
      'mappingSource': null,
      'mode': null,
      'draftId': null,
      'estimate': null,
      'progress': {'daysTotal': 0, 'daysDone': 0},
      'error': null,
      'createdAt': '2026-11-29T01:00:00Z',
      'updatedAt': '2026-11-29T01:00:00Z',
      ...fields,
      'id': id,
    };
    if (job['mapping'] case final Json mapping? when mapping['notes'] != null) {
      job['estimate'] = estimate;
    }
    jobs[id] = job;
    _serve(job);
    return job;
  }

  void _serve(Json job) {
    final path = '/api/v1/imports/${job['id']}';
    backend.handlers['GET $path'] = (_) {
      if (job['status'] == 'RUNNING') _advance(job);
      return FakeBackend.json(200, job);
    };
    backend.handlers['POST $path/propose-mapping'] = (_) {
      job
        ..['mapping'] = proposed
        ..['mappingSource'] = 'AI'
        ..['status'] = 'MAPPED'
        ..['estimate'] = proposed['notes'] == null ? null : estimate;
      return FakeBackend.json(200, job);
    };
    backend.handlers['POST $path/mapping'] = (request) {
      final body = request.body! as Json;
      mappingRequests.add(body);
      final mapping = body['mapping']! as Json;
      job
        ..['mappingSource'] = _same(job['mapping'] as Json?, mapping)
            ? job['mappingSource']
            : 'USER'
        ..['mapping'] = mapping
        ..['mode'] = body['mode']
        ..['status'] = 'MAPPED'
        ..['estimate'] = mapping['notes'] == null ? null : estimate;
      return FakeBackend.json(200, job);
    };
    backend.handlers['POST $path/gym-grid'] = (request) {
      final sheet = (request.body! as Json)['sheet'];
      gymGridRequests.add(sheet! as String);
      final names = <String>{
        for (final view in (job['sheets']! as List).cast<Json>())
          if (view['name'] == sheet)
            for (final session
                in (view['sessions'] as List? ?? const []).cast<Json>())
              ...(session['exercises']! as List).cast<String>(),
      };
      final created = [
        for (final name in names)
          if (!library.contains(name)) name,
      ];
      library.addAll(names);
      return FakeBackend.json(200, {
        'created': [
          for (final name in created) {'id': 'e-$name', 'name': name},
        ],
        'existing': [
          for (final name in names)
            if (!created.contains(name)) {'id': 'e-$name', 'name': name},
        ],
        'proposedByCoach': true,
      });
    };
    backend.handlers['POST $path/run'] = (_) {
      if (runProblem case (final status, final detail)) {
        return FakeBackend.problem(status, detail);
      }
      if (job['mode'] == 'DAILY_TOTALS') {
        _finish(job);
      } else {
        job
          ..['status'] = 'RUNNING'
          ..['progress'] = {'daysTotal': estimate['days'], 'daysDone': 0};
      }
      return FakeBackend.json(200, job);
    };
  }

  void _advance(Json job) {
    final progress = job['progress']! as Json;
    final total = progress['daysTotal']! as int;
    final done = (progress['daysDone']! as int) + daysPerPoll;
    if (done >= total) {
      _finish(job);
    } else {
      job['progress'] = {'daysTotal': total, 'daysDone': done};
    }
  }

  void _finish(Json job) {
    final draftId = log.addDraft(job['fileName']! as String, {
      '2026-03-02': [('Daily total', 2100)],
      '2026-03-03': [('Daily total', 1950)],
    });
    log.drafts[draftId]!['origin'] = 'IMPORT';
    job
      ..['status'] = 'READY'
      ..['draftId'] = draftId;
  }

  static bool _same(Json? a, Json b) =>
      a != null && a.toString() == b.toString();

  static Json _summary(Json job) => {
    for (final key in [
      'id',
      'fileName',
      'kind',
      'status',
      'draftId',
      'createdAt',
    ])
      key: job[key],
  };
}
