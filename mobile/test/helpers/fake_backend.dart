import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';

import 'api_spec.dart';
import 'fake_stats.dart';

/// Stands in for the API: answers requests from canned handlers, in-process,
/// and records what was sent. Handlers are keyed like `POST /api/v1/auth/login`.
class FakeBackend implements HttpClientAdapter {
  FakeBackend({
    bool consentsComplete = true,
    bool profileComplete = true,
    bool lockEnabled = false,
    int lockTimeoutMinutes = 0,
    Map<String, Object?> settings = const {},
    this.googleAccountKnown = true,
    this.googleLinked = true,
    this.logsFood = true,
    this.microsoftAvailable = false,
    this.appleInBrowserAvailable = false,
    this.microsoftLinked = false,
    this.appleAvailable = false,
    this.appleLinked = false,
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
      // The defaults in the backend's settings/defaults.yml.
      'reminders.morning.enabled': true,
      'reminders.morning.minuteOfDay': 420,
      'reminders.evening.enabled': true,
      'reminders.evening.minuteOfDay': 1230,
      'reminders.measurements.enabled': true,
      'reminders.measurements.minuteOfDay': 435,
      'reminders.unlogged.enabled': true,
      'reminders.unlogged.minuteOfDay': 720,
      'gaps.promptWindowDays': 14,
      'reminders.lockScreenDetails': false,
      ...settings,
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
    _serveReminders();
    _serveSyncChanges();
    handlers.addAll({
      'GET /api/v1/session-categories': (_) =>
          json(200, starterSessionCatalog()),
      'GET /api/v1/session-categories/menu': (_) => json(200, menu),
      'PUT /api/v1/session-categories/menu': (request) {
        menu = arrangedMenu(
          (request.body! as Map)['categories'] as List,
          starterSessionCatalog(),
        );
        return json(200, menu);
      },
      'GET /api/v1/context/sections': (_) => json(200, {'sections': sections}),
      'GET /api/v1/context/coverage': (_) => json(200, _coverage()),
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
      // The public health check: up or down, nothing more.
      'GET /actuator/health': (_) => json(200, {'status': 'UP'}),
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
      'POST /api/v1/me/dataset/export': (_) => json(200, {
        'kind': 'relentless-profile-dataset',
        'formatVersion': 1,
        'exportedAt': '2026-11-29T01:00:00Z',
        'profile': {'preferredName': profile['preferredName']},
        'sections': <Object?>[],
      }),
      'POST /api/v1/me/dataset/import': (request) =>
          (request.body as Map?)?['kind'] == 'relentless-profile-dataset'
          ? json(200, {
              'formatVersion': 1,
              'migratedFrom': null,
              'sections': 2,
              'ownItems': 0,
              'coverageItems': 3,
              'targets': 1,
              'interviews': 4,
              'notes': <Object?>[],
            })
          : problem(400, "That file isn't a Relentless profile data set."),
      'DELETE /api/v1/me': (request) {
        final body = request.body! as Map;
        if (!googleLinked && microsoftLinked) {
          return body['browserTicket'] == goodBrowserTicket
              ? ResponseBody.fromString('', 204)
              : problem(
                  403,
                  'Sign in again with the Microsoft account linked to this '
                  'account.',
                );
        }
        return switch (googleLinked) {
          true when body['googleIdToken'] == goodGoogleToken =>
            ResponseBody.fromString('', 204),
          false when body['password'] == goodPassword =>
            ResponseBody.fromString('', 204),
          true => problem(
            403,
            'Sign in with the Google account linked to this account.',
          ),
          false => problem(403, 'The password is incorrect.'),
        };
      },
      'GET /api/v1/settings': (_) => json(200, _settingsBody()),
      // Nothing waiting on an answer until a test adds something (FR-TRD-16).
      'GET /api/v1/today/checks': (request) => json(200, {
        'date': request.options.queryParameters['date'],
        'items': <Object>[],
      }),
      // Today's layout as the server resolves it: every card in its default
      // place, the food cards following whether the user logs food
      // (FR-TRD-12).
      'GET /api/v1/today/layout': (_) => json(200, {
        'cards': [
          for (final key in [
            'recap',
            'budget',
            'coach',
            'energy',
            'macros',
            'metrics',
            'session',
            'timeline',
          ])
            {
              'key': key,
              'shown':
                  !{'budget', 'energy', 'macros'}.contains(key) || logsFood,
              if ({'budget', 'energy', 'macros'}.contains(key)) 'auto': true,
            },
        ],
        'metrics': [
          'measurement.weight',
          'measurement.waist',
          'activity.steps',
          'sleep.duration',
          'heart.resting',
        ],
        'foodInUse': logsFood,
      }),
      'GET /api/v1/goals': (request) => json(200, {
        'date': request.options.queryParameters['date'],
        'goals': goals,
      }),
      'GET /api/v1/entries': (request) {
        final from = request.options.queryParameters['from'] as String;
        final to = request.options.queryParameters['to'] as String?;
        final param = request.options.queryParameters['kinds'];
        final kinds = param is ListParam ? param.value : param;
        final foodOnly = kinds is List
            ? kinds.length == 1 && '${kinds.single}' == 'FOOD'
            : '$kinds' == 'FOOD';
        return json(200, {
          'entries': [
            for (final entry in entries)
              if ((entry['occurredOn']! as String).compareTo(from) >= 0 &&
                  (to == null ||
                      (entry['occurredOn']! as String).compareTo(to) <= 0))
                entry,
            if (logsFood && foodOnly && to != null)
              {
                'id': 'entry-food',
                'kind': 'FOOD',
                'occurredOn': to,
                'source': 'CHAT',
                'deleted': false,
              },
          ],
        });
      },
      'GET /api/v1/days': (request) {
        final from = request.options.queryParameters['from'] as String;
        final to = request.options.queryParameters['to'] as String;
        return json(200, {
          'days': [
            for (
              var day = DateTime.parse(from);
              !day.isAfter(DateTime.parse(to));
              day = day.add(const Duration(days: 1))
            )
              {
                'date': _date(day),
                'status': unloggedDates.contains(_date(day))
                    ? 'UNLOGGED'
                    : 'CLOSED',
                'kcal': 0,
                'entryCount': unloggedDates.contains(_date(day)) ? 0 : 1,
              },
          ],
        });
      },
      'GET /api/v1/days/gaps': (_) => json(200, {
        'days': [...unloggedDates]..sort((a, b) => b.compareTo(a)),
        'windowDays': 14,
      }),
      'PATCH /api/v1/settings': (request) {
        _settings.addAll(request.body! as Map<String, Object?>);
        return json(200, _settingsBody());
      },
      'POST /api/v1/auth/login': (request) =>
          (request.body! as Map)['password'] == goodPassword
          ? json(200, tokens())
          : problem(401, 'The email or password is incorrect.'),
      'POST /api/v1/auth/google': (request) {
        final body = request.body! as Map;
        if (body['idToken'] != goodGoogleToken) {
          return problem(401, "The Google sign-in didn't work. Try again.");
        }
        if (googleAccountKnown) return json(200, tokens());
        return switch (body['inviteCode']) {
          null => problem(
            403,
            'No account uses this Google account yet. Creating one needs an '
            'invite code.',
          ),
          goodInviteCode => json(200, tokens()),
          _ => problem(400, 'The invite code is invalid or has expired.'),
        };
      },
      // Made-up demo profiles (FR-ACC-12).
      'GET /api/v1/auth/demo': (_) => json(200, {
        'enabled': true,
        'profiles': [
          {
            'id': '00000000-0000-4000-8000-0000000000d1',
            'name': 'Made-up person',
            'summary': 'Wears a watch and never logs food',
          },
        ],
      }),
      'POST /api/v1/auth/demo': (_) => json(200, tokens()),
      'GET /api/v1/auth/google/link': (_) =>
          json(200, {'linked': googleLinked}),
      'GET /api/v1/auth/methods': (_) => json(200, {
        'google': googleLinked,
        'apple': appleLinked,
        'microsoft': microsoftLinked,
        'password': !googleLinked && !microsoftLinked && !appleLinked,
      }),
      'GET /api/v1/auth/providers': (_) => json(200, {
        'google': true,
        'apple': appleAvailable,
        'appleInBrowser': appleInBrowserAvailable,
        'microsoft': microsoftAvailable,
      }),
      'POST /api/v1/auth/browser/sign-in': (request) {
        final body = request.body! as Map;
        if (body['ticket'] != goodBrowserTicket) {
          return problem(401, "That sign-in didn't work. Try again.");
        }
        if (googleAccountKnown) return json(200, tokens());
        return switch (body['inviteCode']) {
          null => problem(403, 'Creating an account needs an invite code.'),
          goodInviteCode => json(200, tokens()),
          _ => problem(400, 'The invite code is invalid or has expired.'),
        };
      },
      'POST /api/v1/auth/apple': (request) {
        final body = request.body! as Map;
        if (body['identityToken'] != 'apple-identity-token' ||
            body['nonce'] != 'raw-nonce') {
          return problem(401, "That sign-in didn't work. Try again.");
        }
        if (googleAccountKnown) return json(200, tokens());
        return switch (body['inviteCode']) {
          null => problem(403, 'Creating an account needs an invite code.'),
          goodInviteCode => json(200, tokens()),
          _ => problem(400, 'The invite code is invalid or has expired.'),
        };
      },
      'POST /api/v1/auth/apple/link': (request) {
        if ((request.body! as Map)['identityToken'] != 'apple-identity-token') {
          return problem(401, "That sign-in didn't work. Try again.");
        }
        appleLinked = true;
        return ResponseBody.fromString('', 204);
      },
      'POST /api/v1/auth/browser/link': (request) {
        if ((request.body! as Map)['ticket'] != goodBrowserTicket) {
          return problem(401, "That sign-in didn't work. Try again.");
        }
        microsoftLinked = true;
        return ResponseBody.fromString('', 204);
      },
      'POST /api/v1/auth/google/link': (request) {
        if ((request.body! as Map)['idToken'] != goodGoogleToken) {
          return problem(401, "The Google sign-in didn't work. Try again.");
        }
        googleLinked = true;
        return ResponseBody.fromString('', 204);
      },
      'POST /api/v1/auth/refresh': (_) => json(200, tokens()),
      'POST /api/v1/auth/logout': (_) => ResponseBody.fromString('', 204),
      // Your coach: nothing in progress and no targets, until a test says so.
      'GET /api/v1/context/interviews': (_) =>
          json(200, {'interviews': <Object?>[]}),
      'GET /api/v1/context/uploads': (_) => json(200, {'uploads': <Object?>[]}),
      'GET /api/v1/context/refresh': (_) =>
          json(200, {'suggestions': <Object?>[]}),
      'GET /api/v1/context/targets': (request) => json(200, {
        'targets': [
          for (final target in targets)
            if (request.options.queryParameters['sectionId'] == null ||
                target['sectionId'] ==
                    request.options.queryParameters['sectionId'])
              target,
        ],
      }),
    });
    stats.install(this);
  }

  /// The engine's figures: made-up data in the design canvas's layout (FakeStats).
  final stats = FakeStats();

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
  static const goodGoogleToken = 'google-id-token';
  static const goodBrowserTicket = 'browser-ticket';

  /// Whether the Google account the user picks already has an account.
  bool googleAccountKnown;

  /// Whether the signed-in account is linked to Google. False is an account
  /// made before Google sign-in.
  bool googleLinked;

  /// Whether the server offers Microsoft, and Apple through the browser (D59).
  bool microsoftAvailable;
  bool appleInBrowserAvailable;

  /// Whether the signed-in account signs in with Microsoft.
  bool microsoftLinked;

  /// Whether the server has Sign in with Apple set up for the iPhone's own
  /// sheet, and whether the account is linked to Apple (FR-IOS-02).
  bool appleAvailable;
  bool appleLinked;

  final handlers = <String, ResponseBody Function(FakeRequest request)>{};

  /// The user's own reminders and quiet hours, as the API gives them
  /// (FR-NOT-03, FR-NOT-04).
  final ownReminders = <Map<String, Object?>>[];
  final quietHours = <Map<String, Object?>>[];

  /// The names of what reminders can be tied to, by id: habits, goals and
  /// sessions.
  final tieNames = <String, String>{};

  /// Ids tied to that are done today: a habit ticked or a session finished.
  final doneToday = <String>{};

  int _reminderIds = 0;

  /// What changed since a cursor (FR-SYNC-03): [syncChanges] once asked
  /// with a cursor, then nothing more, at [syncCursor]. [syncReset] says
  /// the phone was away too long. Each `since` asked with goes in
  /// [syncAskedSince], null for the first ask.
  void _serveSyncChanges() {
    handlers['GET /api/v1/sync/changes'] = (request) {
      final since = request.options.queryParameters['since'] as int?;
      syncAskedSince.add(since);
      final changes = since == null ? const [] : [...syncChanges];
      if (since != null) syncChanges.clear();
      return json(200, {
        'changes': changes,
        'cursor': syncCursor,
        'more': false,
        'reset': since != null && syncReset,
      });
    };
  }

  final syncChanges = <Map<String, Object?>>[];
  int syncCursor = 1;
  bool syncReset = false;
  final syncAskedSince = <int?>[];

  void _serveReminders() {
    Map<String, Object?> shown(Map<String, Object?> r) => {
      ...r,
      'tieName': tieNames[r['tieId']],
      'doneOnDate': doneToday.contains(r['tieId']),
    };
    Map<String, Object?> saved(Map<String, Object?> body, String id) => {
      'id': id,
      'name': body['name'],
      'days': body['days'],
      'minuteOfDay': body['minuteOfDay'],
      'tie': body['tie'],
      'tieId': body['tieId'],
    };
    handlers.addAll({
      'GET /api/v1/reminders': (_) => json(200, {
        'reminders': [for (final r in ownReminders) shown(r)],
        'quietHours': quietHours,
        'maxCustom': 8,
      }),
      'POST /api/v1/reminders': (request) {
        if (ownReminders.length >= 8) return problem(409, 'Eight at most.');
        final r = saved(
          (request.body! as Map).cast(),
          '7e1d0000-0000-4000-8000-${'${_reminderIds++}'.padLeft(12, '0')}',
        );
        ownReminders.add(r);
        return json(201, shown(r));
      },
      'PUT /api/v1/reminders/quiet-hours': (request) {
        quietHours
          ..clear()
          ..addAll([
            for (final (i, p)
                in ((request.body! as Map)['periods']! as List).indexed)
              {'id': 'q-$i', ...(p as Map).cast<String, Object?>()},
          ]);
        return json(200, {'periods': quietHours});
      },
    });
    prefixHandlers['PUT /api/v1/reminders/'] = (request) {
      final id = request.options.path.split('/').last;
      final i = ownReminders.indexWhere((r) => r['id'] == id);
      if (i < 0) return problem(404, 'No such reminder');
      ownReminders[i] = saved((request.body! as Map).cast(), id);
      return json(200, shown(ownReminders[i]));
    };
    prefixHandlers['DELETE /api/v1/reminders/'] = (request) {
      final id = request.options.path.split('/').last;
      ownReminders.removeWhere((r) => r['id'] == id);
      return ResponseBody.fromString('', 204);
    };
    // After a section's text is saved (D78): a section with targets is looked
    // at, and [goalChangesFound] of its suggestions wait.
    prefixHandlers['POST /api/v1/context/sections/'] = (request) {
      final parts = request.options.path.split('/');
      if (!request.options.path.endsWith('/targets/after-save')) {
        return problem(404, 'Not found.');
      }
      final sectionId = parts[parts.length - 3];
      final holdsGoals = targets.any((t) => t['sectionId'] == sectionId);
      return json(200, {
        'checked': holdsGoals,
        'waiting': holdsGoals ? goalChangesFound : 0,
      });
    };
  }

  /// How many goal changes looking at a saved section finds (D78).
  int goalChangesFound = 0;

  /// Handlers for paths with a part that varies, such as a date, keyed by
  /// method and the path up to it: `GET /api/v1/stats/days/`.
  final prefixHandlers = <String, ResponseBody Function(FakeRequest request)>{};

  /// Handlers that take their time, such as a long save, so a test can see
  /// what's shown while it waits. Checked before [handlers].
  final slowHandlers =
      <String, Future<ResponseBody> Function(FakeRequest request)>{};
  final requests = <FakeRequest>[];

  /// Each consent, as `GET /api/v1/me/consents` returns it.
  late List<Map<String, Object?>> consents;

  /// The context sections, as `GET /api/v1/context/sections` returns them:
  /// an empty draft of each default type until a test writes one.
  late List<Map<String, Object?>> sections;

  /// The signed-in user's profile, as `GET /api/v1/me` returns it.
  late Map<String, Object?> profile;

  /// Derived targets, as `GET /api/v1/context/targets` returns them.
  final targets = <Map<String, Object?>>[];

  /// Entries, as `GET /api/v1/entries` returns them. See [measurement].
  final entries = <Map<String, Object?>>[];

  /// Whether the user logs food: a lookup for food alone (the evening nudge's,
  /// FR-NOT-01) finds some on its last day, beside [entries]. False for
  /// someone who doesn't log.
  final bool logsFood;

  /// What `GET /api/v1/goals` answers, as goal progress JSON.
  final goals = <Map<String, Object?>>[];

  /// Adds a food entry.
  void food(DateTime on) => entries.add({
    'id': 'entry-${entries.length}',
    'kind': 'FOOD',
    'occurredOn': _date(on),
    'source': 'CHAT',
    'deleted': false,
  });

  /// Dates, such as `2026-11-27`, that `GET /api/v1/days` says are unlogged.
  /// Every other day is closed.
  final unloggedDates = <String>{};

  /// Adds a measurement entry, logged by hand unless [fromDevice].
  void measurement(
    String typeKey,
    String label,
    DateTime on, {
    bool fromDevice = false,
  }) => entries.add({
    'id': 'entry-${entries.length}',
    'kind': 'MEASUREMENT',
    'occurredOn': _date(on),
    'source': fromDevice ? 'HEALTH_CONNECT' : 'CHAT',
    'deleted': false,
    'measurement': {'typeKey': typeKey, 'label': label, 'value': 1},
  });

  static String _date(DateTime day) =>
      '${day.year}-${day.month.toString().padLeft(2, '0')}-'
      '${day.day.toString().padLeft(2, '0')}';
  late Map<String, Object?> _settings;

  /// The menu of session categories (FR-TRN-46): the starter category, as
  /// for someone who has had sessions in it lately.
  Map<String, Object?> menu = {
    'categories': [
      {
        'categoryId': 'cat-workout',
        'key': 'workout',
        'name': 'Workout',
        'icon': 'activity',
        'mainTypeId': 'type-strength',
        'mainTypeName': 'Strength',
      },
    ],
    'arranged': false,
    'mainTypeId': 'type-strength',
  };

  /// The menu set to [entries], in order, from the categories in [catalog],
  /// as the server answers it.
  static Map<String, Object?> arrangedMenu(
    List<Object?> entries,
    Map<String, Object?> catalog,
  ) {
    final categories = (catalog['categories']! as List)
        .cast<Map<String, Object?>>();
    final items = [
      for (final entry in entries.cast<Map<String, Object?>>())
        () {
          final category = categories.firstWhere(
            (c) => c['id'] == entry['categoryId'],
          );
          final types = (category['types']! as List)
              .cast<Map<String, Object?>>();
          final main =
              types.where((t) => t['id'] == entry['mainTypeId']).firstOrNull ??
              types.firstOrNull;
          return <String, Object?>{
            'categoryId': category['id'],
            'key': category['key'],
            'name': category['name'],
            'icon': category['icon'],
            'mainTypeId': main?['id'],
            'mainTypeName': main?['name'],
          };
        }(),
    ];
    return {
      'categories': items,
      'arranged': true,
      'mainTypeId': items.firstOrNull?['mainTypeId'],
    };
  }

  final _history = <String, List<Map<String, Object?>>>{};
  int _issued = 0;

  /// Session categories as a new person's start (FR-TRN-39): one category
  /// with one type, the attendance card on that type's days, and older
  /// names for its figures. Made up, like the server's starter file.
  static Map<String, Object?> starterSessionCatalog() {
    List<Map<String, Object?>> metrics(String owner, String name) => [
      for (final (figure, unit) in [
        ('count', 'sessions'),
        ('minutes', 'min'),
        ('days', 'days'),
      ])
        {
          'metric': '$owner.$figure',
          'label': '$name $figure',
          'unit': unit,
          'additive': true,
        },
    ];
    return {
      'categories': [
        {
          'id': 'cat-workout',
          'key': 'workout',
          'name': 'Workout',
          'icon': 'activity',
          'burnsEnergy': true,
          'exercise': true,
          'archived': false,
          'metrics': metrics('sessions.workout', 'Workout'),
          'types': [
            {
              'id': 'type-strength',
              'key': 'strength',
              'name': 'Strength',
              'icon': 'dumbbell',
              'setRecords': ['weight', 'reps'],
              'archived': false,
              'metrics': metrics('sessions.workout.strength', 'Strength'),
            },
          ],
        },
      ],
      'olderMetrics': [
        {
          'metric': 'gym.days',
          'means': 'sessions.workout.strength.days',
          'label': 'Gym days',
          'unit': 'days',
        },
        {
          'metric': 'workouts.count',
          'means': 'sessions.workout.count',
          'label': 'Workouts',
          'unit': 'sessions',
        },
      ],
      'attendanceMetric': 'sessions.workout.strength.days',
    };
  }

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
    // Like the real API, everything but signing in needs the access token. A
    // call made straight through Dio without securedOptions goes out without
    // it, and the server refuses it.
    if (options.path.startsWith('/api/v1/') &&
        !options.path.startsWith('/api/v1/auth/') &&
        request.authorization == null) {
      return ResponseBody.fromString('', 401);
    }
    if (slowHandlers[request.key] case final slow?) {
      return _complete(options, await slow(request));
    }
    final handler =
        handlers[request.key] ??
        prefixHandlers.entries
            .where((entry) => request.key.startsWith(entry.key))
            .map((entry) => entry.value)
            .firstOrNull;
    return handler == null
        ? problem(404, 'Not found.')
        : _complete(options, handler(request));
  }

  /// [response] with every field the API always sends, so a handler need only
  /// give the fields its tests read (see [ApiSpec]).
  static Future<ResponseBody> _complete(
    RequestOptions options,
    ResponseBody response,
  ) async {
    final type = response.headers[Headers.contentTypeHeader]?.firstOrNull;
    if (response.statusCode < 200 ||
        response.statusCode >= 300 ||
        type == null ||
        !type.startsWith('application/json')) {
      return response;
    }
    final bytes = await response.stream.expand((chunk) => chunk).toList();
    if (bytes.isEmpty) {
      return ResponseBody.fromBytes(
        bytes,
        response.statusCode,
        headers: response.headers,
      );
    }
    final body = ApiSpec.instance.completeResponse(
      options.method,
      Uri.parse(options.path).path,
      response.statusCode,
      jsonDecode(utf8.decode(bytes)),
    );
    return ResponseBody.fromString(
      jsonEncode(body),
      response.statusCode,
      headers: response.headers,
    );
  }

  @override
  void close({bool force = false}) {}

  /// The account the next sign-in opens, by id, when a test is about whose
  /// account it is. Without one, access tokens are plain `access-N`, which
  /// name no account.
  String? account;

  /// A fresh pair of tokens, different every time.
  Map<String, Object?> tokens({int expiresIn = 900}) {
    _issued++;
    String part(Map<String, Object?> json) =>
        base64Url.encode(utf8.encode(jsonEncode(json))).replaceAll('=', '');
    final account = this.account;
    return {
      'accessToken': account == null
          ? 'access-$_issued'
          : '${part({'alg': 'none'})}.${part({'sub': account, 'n': _issued})}.sig',
      'tokenType': 'Bearer',
      'expiresIn': expiresIn,
      'refreshToken': 'refresh-$_issued',
      'refreshTokenExpiresIn': 2592000,
    };
  }

  /// Starter checklists by section type (SPEC Appendix A): key, label,
  /// importance. Goals & phases has its whole list; the others their first
  /// items, which is plenty for tests.
  static const _checklists = {
    'profile': [
      ('age_sex_height', 'Age, sex, height', 'CORE'),
      ('current_weight', "Current weight, and how it's measured", 'CORE'),
      ('training_history', 'Training history', 'USEFUL'),
    ],
    'goals_phases': [
      ('primary_goal', 'Primary goal, and why it matters', 'CORE'),
      (
        'measurable_targets',
        'Measurable targets (body and performance)',
        'CORE',
      ),
      ('target_dates', 'Target dates', 'CORE'),
      ('success_definition', 'What success looks like', 'CORE'),
      ('phases', 'Phases, and what each prioritises', 'USEFUL'),
      ('secondary_goals', 'Secondary goals', 'USEFUL'),
      (
        'non_negotiables',
        "Non-negotiables: things you won't give up",
        'USEFUL',
      ),
    ],
    'health_medical': [
      ('conditions', 'Diagnosed conditions', 'CORE'),
      ('medications', 'Medications (name, dose, timing)', 'CORE'),
    ],
    'training': [
      ('program_structure', 'Program structure', 'CORE'),
      ('equipment', 'Equipment and gym access', 'USEFUL'),
    ],
    'nutrition': [
      ('energy_approach', 'Energy approach', 'CORE'),
      ('protein_target', 'Protein target', 'CORE'),
    ],
    'lifestyle_social': [
      ('alcohol', 'Approach to alcohol', 'CORE'),
      ('sleep_targets', 'Sleep targets', 'USEFUL'),
    ],
    'events': [
      (
        'events_dates',
        'Upcoming or recent travel, illness or holidays, with dates',
        'CORE',
      ),
      ('event_treatment', 'How each one should be treated', 'CORE'),
    ],
    'coach_persona': [
      ('voice_tone', 'Voice and tone', 'CORE'),
      ('directness', 'Directness', 'CORE'),
    ],
    'logging_style': [
      ('clarifying_questions', 'How many clarifying questions', 'CORE'),
      ('default_assumptions', 'Default assumptions', 'CORE'),
    ],
    'reports': [
      ('daily_briefing', 'Daily briefing: contents and order', 'CORE'),
      ('format_length', 'Format and length', 'USEFUL'),
    ],
  };

  /// Each section's checklist items by section id, as the coverage endpoint
  /// returns them: the defaults of its type, then any the user added. Tests
  /// can set a `status` or `note` directly.
  final checklists = <String, List<Map<String, Object?>>>{};

  /// Ids of the sections that are due for review (FR-CTX-07).
  final staleSections = <String>{};

  List<Map<String, Object?>> _checklistOf(Map<String, Object?> section) =>
      checklists.putIfAbsent(
        section['id']! as String,
        () => [
          for (final (key, label, importance)
              in _checklists[section['type']] ??
                  const <(String, String, String)>[])
            {
              'key': key,
              'label': label,
              'hint': 'What to find out about ${label.toLowerCase()}.',
              'importance': importance,
              'reviewIntervalDays': null,
              'status': 'NOT_COVERED',
              'note': '',
              'custom': false,
            },
        ],
      );

  /// A section's coverage, worked out as the backend does: core items weigh
  /// 2, useful 1, a partial item earns half, not relevant ones are left out.
  Map<String, Object?> _coverageOf(Map<String, Object?> section) {
    final items = _checklistOf(section);
    final (earned, possible) = _tally(items);
    final core = [
      for (final item in items)
        if (item['importance'] == 'CORE' && item['status'] != 'NOT_RELEVANT')
          item,
    ];
    return {
      'sectionId': section['id'],
      'type': section['type'],
      'title': section['title'],
      'sectionStatus': section['status'],
      'percent': _percent(earned, possible),
      'coreCovered': core.where((item) => item['status'] == 'COVERED').length,
      'coreTotal': core.length,
      'stale': staleSections.contains(section['id']),
      'reviewIntervalDays': 90,
      'sectionUpdatedAt': section['updatedAt'],
      'items': items,
    };
  }

  Map<String, Object?> _coverage() {
    var earned = 0.0;
    var possible = 0.0;
    for (final section in sections) {
      if (section['status'] == 'ARCHIVED') continue;
      final (e, p) = _tally(_checklistOf(section));
      earned += e;
      possible += p;
    }
    return {
      'overallPercent': _percent(earned, possible),
      'sections': [for (final section in sections) _coverageOf(section)],
    };
  }

  static (double, double) _tally(List<Map<String, Object?>> items) {
    var earned = 0.0;
    var possible = 0.0;
    for (final item in items) {
      final weight = item['importance'] == 'CORE' ? 2 : 1;
      switch (item['status']) {
        case 'NOT_RELEVANT':
          continue;
        case 'COVERED':
          earned += weight;
        case 'PARTIAL':
          earned += weight / 2;
      }
      possible += weight;
    }
    return (earned, possible);
  }

  static int? _percent(double earned, double possible) =>
      possible == 0 ? null : (100 * earned / possible + 1e-9).floor();

  /// Answers the requests about one item of a section's checklist.
  void _serveItem(Map<String, Object?> section, Map<String, Object?> item) {
    final path =
        '/api/v1/context/coverage/${section['id']}/items/${item['key']}';
    handlers['PUT $path'] = (request) {
      final body = request.body! as Map<String, Object?>;
      final cleared = body['status'] == 'NOT_COVERED';
      item.addAll({
        'status': body['status'],
        'note': cleared ? '' : ((body['note'] as String?) ?? '').trim(),
      });
      return json(200, _coverageOf(section));
    };
    handlers['DELETE $path'] = (_) {
      if (item['custom'] != true) {
        return problem(
          409,
          'A default item can be marked not relevant, not removed.',
        );
      }
      _checklistOf(section).remove(item);
      return json(200, _coverageOf(section));
    };
  }

  /// Answers the requests about one section: change, history, restore, delete,
  /// and its checklist.
  void _serveSection(Map<String, Object?> section) {
    for (final item in _checklistOf(section)) {
      _serveItem(section, item);
    }
    handlers['POST /api/v1/context/coverage/${section['id']}/items'] =
        (request) {
          final body = request.body! as Map<String, Object?>;
          final item = <String, Object?>{
            'key': 'own_${_checklistOf(section).length}',
            'label': (body['label']! as String).trim(),
            'hint': ((body['hint'] as String?) ?? '').trim(),
            'importance': body['importance'],
            'reviewIntervalDays': body['reviewIntervalDays'],
            'status': 'NOT_COVERED',
            'note': '',
            'custom': true,
          };
          _checklistOf(section).add(item);
          _serveItem(section, item);
          return json(201, _coverageOf(section));
        };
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

  /// Each setting's definition beyond its value (title, category, level,
  /// type and so on, FR-SET-08 to FR-SET-10), by key. A key here and not in
  /// the settings is served with a null value.
  final Map<String, Map<String, Object?>> settingMeta = {};

  Map<String, Object?> _settingsBody() => {
    'version': 1,
    'settings': [
      for (final key in {..._settings.keys, ...settingMeta.keys})
        {...?settingMeta[key], 'key': key, 'value': _settings[key]},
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
    String? reason,
  }) => ResponseBody.fromString(
    jsonEncode({
      'status': status,
      'detail': detail,
      'errors': ?errors,
      'reason': ?reason,
    }),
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
