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
    for (final section in sections) {
      handlers['PATCH /api/v1/context/sections/${section['id']}'] = (request) =>
          _changeSection(section, request);
    }
    handlers.addAll({
      'GET /api/v1/context/sections': (_) => json(200, {'sections': sections}),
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
    section.addAll({
      for (final key in ['title', 'bodyMd', 'status'])
        if (changes[key] != null) key: changes[key],
      'version': (section['version']! as int) + 1,
      'updatedAt': '2026-11-29T03:00:00Z',
    });
    return json(200, section);
  }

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
