import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';

/// Stands in for the API: answers requests from canned handlers, in-process,
/// and records what was sent. Handlers are keyed like `POST /api/v1/auth/login`.
class FakeBackend implements HttpClientAdapter {
  FakeBackend({
    bool consentsComplete = true,
    bool profileComplete = true,
    bool lockEnabled = false,
    int lockTimeoutMinutes = 0,
  }) {
    consents = [
      for (final kind in ['TERMS', 'PRIVACY', 'HEALTH_DATA', 'AI_PROCESSING'])
        {
          'kind': kind,
          'currentVersion': 1,
          'grantedVersion': consentsComplete ? 1 : null,
          'grantedAt': consentsComplete ? '2026-11-01T02:00:00Z' : null,
          'withdrawnAt': null,
          'current': consentsComplete,
        },
    ];
    _settings = {
      'appLock.enabled': lockEnabled,
      'appLock.timeoutMinutes': lockTimeoutMinutes,
    };
    profile = {
      'id': '0b0f4e9c-1c5e-4c62-9d0e-3f1f8f0f6a11',
      'email': 'someone@example.test',
      'preferredName': 'Sam',
      'timezone': 'Australia/Sydney',
      'units': 'METRIC',
      'weekStart': 'MONDAY',
      'dob': profileComplete ? '1990-06-15' : null,
      'sex': profileComplete ? 'FEMALE' : null,
      'heightCm': profileComplete ? 170.5 : null,
      'createdAt': '2026-11-01T00:00:00Z',
    };
    sections = [
      for (final (index, (type, title, covers)) in _defaultSections.indexed)
        {
          'id': '5e0c7a10-0000-4000-8000-${'$index'.padLeft(12, '0')}',
          'type': type,
          'title': title,
          'covers': covers,
          'bodyMd': '',
          'status': 'DRAFT',
          'validFrom': null,
          'validTo': null,
          'taskScope': ['briefing', 'weekly_review', 'ask'],
          'version': 1,
          'updatedAt': '2026-11-29T01:00:00Z',
          'sensitive': type == 'health_medical',
          'custom': false,
        },
    ];
    sections.forEach(_serveSection);
    handlers.addAll({
      'GET /api/v1/context/sections': (_) => json(200, {'sections': sections}),
      'POST /api/v1/context/sections': (request) {
        final section = <String, Object?>{
          'id':
              '5e0c7a10-0000-4000-8000-${'${sections.length}'.padLeft(12, '0')}',
          'type': 'custom_${sections.length}',
          'title': ((request.body! as Map)['title'] as String).trim(),
          'covers': null,
          'bodyMd': '',
          'status': 'DRAFT',
          'validFrom': null,
          'validTo': null,
          'taskScope': <String>[],
          'version': 1,
          'updatedAt': '2026-11-29T02:00:00Z',
          'sensitive': false,
          'custom': true,
        };
        sections.add(section);
        _serveSection(section);
        return json(201, section);
      },
      'GET /api/v1/me': (_) => json(200, profile),
      'PATCH /api/v1/me': (request) {
        profile.addAll(request.body! as Map<String, Object?>);
        return json(200, profile);
      },
      'GET /api/v1/me/consents': (_) => json(200, _consents()),
      'POST /api/v1/me/consents': (request) {
        final decisions = (request.body! as Map)['decisions'] as List;
        for (final decision in decisions.cast<Map<String, Object?>>()) {
          final consent = consents.firstWhere(
            (consent) => consent['kind'] == decision['kind'],
          );
          if (decision['action'] == 'GRANT') {
            consent.addAll({
              'grantedVersion': decision['version'],
              'grantedAt': '2026-11-29T01:00:00Z',
              'withdrawnAt': null,
              'current': true,
            });
          } else {
            consent.addAll({
              'withdrawnAt': '2026-11-29T01:00:00Z',
              'current': false,
            });
          }
        }
        return json(200, _consents());
      },
      'POST /api/v1/me/export': (_) => json(200, {
        'formatVersion': 1,
        'exportedAt': '2026-11-29T01:00:00Z',
        'sections': {'profile': profile, 'consents': consents},
      }),
      'DELETE /api/v1/me': (request) =>
          (request.body! as Map)['password'] == goodPassword
          ? ResponseBody.fromString('', 204)
          : problem(403, 'The password is incorrect.'),
      'GET /api/v1/settings': (_) => json(200, _settingsBody()),
      'PATCH /api/v1/settings': (request) {
        _settings.addAll(request.body! as Map<String, Object?>);
        return json(200, _settingsBody());
      },
      'POST /api/v1/auth/login': (request) =>
          (request.body! as Map)['password'] == goodPassword
          ? json(200, tokens())
          : problem(401, 'The email or password is incorrect.'),
      'POST /api/v1/auth/register': (request) =>
          (request.body! as Map)['inviteCode'] == goodInviteCode
          ? json(201, tokens())
          : problem(400, 'The invite code is invalid or has expired.'),
      'POST /api/v1/auth/refresh': (_) => json(200, tokens()),
      'POST /api/v1/auth/logout': (_) => ResponseBody.fromString('', 204),
    });
  }

  /// The default section types (SPEC FR-CTX-02): type, title, what it covers.
  static const _defaultSections = [
    ('profile', 'Profile', 'Age, build, background, lifestyle, work pattern'),
    (
      'goals_phases',
      'Goals & phases',
      'Targets, dates, priorities, why they matter, phase definitions',
    ),
    (
      'health_medical',
      'Health & medical',
      'Conditions, medications and timing, clearances, injuries, warning signs',
    ),
    (
      'training',
      'Training',
      'Program philosophy and structure, progression and deload rules',
    ),
    (
      'nutrition',
      'Nutrition',
      'Targets, preferred foods, foods to limit, rules of thumb',
    ),
    (
      'lifestyle_social',
      'Lifestyle & social',
      'Alcohol approach, social eating, sleep, stress',
    ),
    ('events', 'Events', 'Travel, illness, holidays, with dates'),
    (
      'coach_persona',
      'Coach persona',
      'Voice, tone, directness, what to avoid',
    ),
    (
      'logging_style',
      'Logging style',
      'How much to ask, what to assume, estimation rules',
    ),
    ('reports', 'Reports', 'What each briefing and review contains'),
  ];

  static const goodPassword = 'correct-horse-battery';
  static const goodInviteCode = 'GOOD-CODE';

  final handlers = <String, ResponseBody Function(FakeRequest request)>{};
  final requests = <FakeRequest>[];

  /// Each consent, as `GET /api/v1/me/consents` returns it.
  late List<Map<String, Object?>> consents;

  /// The context sections, as `GET /api/v1/context/sections` returns them:
  /// an empty draft of each default type until a test writes one.
  late List<Map<String, Object?>> sections;

  /// The signed-in user's profile, as `GET /api/v1/me` returns it.
  late Map<String, Object?> profile;
  late Map<String, Object?> _settings;
  final _history = <String, List<Map<String, Object?>>>{};
  int _issued = 0;

  /// Requests sent to [key], such as `POST /api/v1/auth/refresh`.
  List<FakeRequest> sentTo(String key) => [
    for (final request in requests)
      if (request.key == key) request,
  ];

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    final request = FakeRequest(options);
    requests.add(request);
    final handler = handlers[request.key];
    return handler == null ? problem(404, 'Not found.') : handler(request);
  }

  @override
  void close({bool force = false}) {}

  /// A fresh pair of tokens, different every time.
  Map<String, Object?> tokens({int expiresIn = 900}) {
    _issued++;
    return {
      'accessToken': 'access-$_issued',
      'tokenType': 'Bearer',
      'expiresIn': expiresIn,
      'refreshToken': 'refresh-$_issued',
      'refreshTokenExpiresIn': 2592000,
    };
  }

  /// Answers the requests about one section: change, history, restore, delete.
  void _serveSection(Map<String, Object?> section) {
    final path = '/api/v1/context/sections/${section['id']}';
    handlers['PATCH $path'] = (request) => _changeSection(section, request);
    handlers['GET $path/versions'] = (_) =>
        json(200, {'versions': _versionsOf(section).reversed.toList()});
    // A handful of versions is plenty for a test to restore from.
    for (var version = 1; version <= 9; version++) {
      handlers['POST $path/versions/$version/restore'] = (_) =>
          _restoreSection(section, version);
    }
    handlers['DELETE $path'] = (_) {
      if (section['custom'] != true) {
        return problem(409, 'A default section can be archived, not deleted.');
      }
      sections.remove(section);
      return ResponseBody.fromString('', 204);
    };
  }

  /// Saves a change to a section as the backend does: only from the current
  /// version, as a new version, and never active with nothing in it.
  ResponseBody _changeSection(
    Map<String, Object?> section,
    FakeRequest request,
  ) {
    final changes = request.body! as Map<String, Object?>;
    if (changes['expectedVersion'] != section['version']) {
      return problem(
        409,
        'This section has changed since you opened it. Load it again.',
      );
    }
    final body = (changes['bodyMd'] ?? section['bodyMd'])! as String;
    if ((changes['status'] ?? section['status']) == 'ACTIVE' &&
        body.trim().isEmpty) {
      return problem(400, 'Write something before making the section active.');
    }
    _versionsOf(section);
    section.addAll({
      for (final key in ['title', 'bodyMd', 'status', 'taskScope'])
        if (changes[key] != null) key: changes[key],
      // Both dates are set together; one left out is cleared.
      if (changes['validity'] case final Map<String, Object?> validity) ...{
        'validFrom': validity['from'],
        'validTo': validity['to'],
      },
      'version': (section['version']! as int) + 1,
      'updatedAt': '2026-11-29T03:00:00Z',
    });
    _versionsOf(section).add(_snapshot(section));
    return json(200, section);
  }

  /// Saves new text to the section at [index], as the app's editor would:
  /// for tests that need a section with some history.
  void saveSection(int index, String bodyMd) {
    final section = sections[index];
    _changeSection(
      section,
      FakeRequest(
        RequestOptions(
          method: 'PATCH',
          path: '/api/v1/context/sections/${section['id']}',
          data: {'expectedVersion': section['version'], 'bodyMd': bodyMd},
        ),
      ),
    );
  }

  /// Brings an earlier version's title and text back as a new version.
  ResponseBody _restoreSection(Map<String, Object?> section, int version) {
    final earlier = _versionsOf(section)
        .where((snapshot) => snapshot['version'] == version)
        .firstOrNull;
    if (earlier == null) return problem(404, 'No such version');
    section.addAll({
      'title': earlier['title'],
      'bodyMd': earlier['bodyMd'],
      'version': (section['version']! as int) + 1,
      'updatedAt': '2026-11-29T04:00:00Z',
    });
    _versionsOf(section).add(_snapshot(section));
    return json(200, section);
  }

  /// The section's history, oldest first. It starts with the section as it is
  /// when first asked, as the backend's does.
  List<Map<String, Object?>> _versionsOf(Map<String, Object?> section) =>
      _history.putIfAbsent(
        section['id']! as String,
        () => [_snapshot(section)],
      );

  static Map<String, Object?> _snapshot(Map<String, Object?> section) => {
    for (final key in [
      'version',
      'title',
      'bodyMd',
      'status',
      'validFrom',
      'validTo',
      'taskScope',
    ])
      key: section[key],
    'changedBy': 'USER',
    'changedAt': section['updatedAt'],
  };

  Map<String, Object?> _consents() => {
    'complete': consents.every((consent) => consent['current'] == true),
    'consents': consents,
  };

  Map<String, Object?> _settingsBody() => {
    'version': 1,
    'settings': [
      for (final MapEntry(:key, :value) in _settings.entries)
        {'key': key, 'value': value},
    ],
  };

  static ResponseBody json(int status, Object body) => ResponseBody.fromString(
    jsonEncode(body),
    status,
    headers: {
      Headers.contentTypeHeader: ['application/json'],
    },
  );

  /// An RFC 9457 error, as the backend sends them.
  static ResponseBody problem(
    int status,
    String detail, {
    List<Map<String, String>>? errors,
  }) => ResponseBody.fromString(
    jsonEncode({'status': status, 'detail': detail, 'errors': ?errors}),
    status,
    headers: {
      Headers.contentTypeHeader: ['application/problem+json'],
    },
  );
}

class FakeRequest {
  FakeRequest(this.options);

  final RequestOptions options;

  String get key => '${options.method} ${options.path}';

  String? get authorization => options.headers['Authorization'] as String?;

  /// The decoded JSON body.
  Object? get body => switch (options.data) {
    final String text when text.isNotEmpty => jsonDecode(text),
    _ => options.data,
  };
}
