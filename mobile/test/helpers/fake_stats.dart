import 'dart:math' as math;

import 'package:dio/dio.dart' show ListParam, ResponseBody;

import 'fake_backend.dart';
import 'recorded.dart';
import 'resting_burn_people.dart';

/// The engine's answers for the fake backend, laid out like the design
/// canvas (row A, Today and Trends) but with made-up figures: fortnightly
/// weight, waist, deficit and Estimated BMR from 13 Dec 2025 to 8 Aug 2026,
/// spread over days. Logging thins out from June, and 8–15 Feb is a
/// reconstructed trip, so coverage and markers have something to show.
class FakeStats {
  static const _weight = [
    92.0, 91.2, 90.1, 89.4, 88.2, 87.9, 87.1, 86.8, 86.0, //
    86.4, 85.5, 85.2, 84.9, 84.3, 84.1, 84.5, 84.2, 84.6,
  ];
  static const _waist = [
    98.0, 97.1, 95.8, 95.0, 93.9, 93.4, 92.6, 92.0, 91.1, //
    90.7, 90.2, 89.6, 89.3, 89.0, 89.1, 89.5, 89.2, 89.7,
  ];
  static const _deficit = [
    -650, -720, -810, -560, -900, -610, -700, -480, -520, //
    -300, -90, -540, -200, -260, 40, -310, -120, 110,
  ];
  static const _bmr = [
    2050, 2110, 1990, 2080, 2150, 2240, 1930, 1420, 1960, //
    1380, 1720, 1510, 1540, 1820, 1870, 1590, 1450, 1050,
  ];

  /// Metric states other than Coming in, by metric (FR-MET-02).
  final metricStates = <String, Map<String, Object?>>{};

  /// The key metrics (FR-MET-05).
  List<String> keyMetrics = const [
    'activity.steps',
    'sleep.duration',
    'heart.resting',
  ];

  /// [metric]'s state: [metricStates]' entry, or coming in and logged.
  Map<String, Object?> metricState(String metric) => {
    'metric': metric,
    'label': metric,
    'state': 'COMING_IN',
    'types': <Object?>[],
    'logged': true,
    'lastOn': '2026-06-15',
    'from': <Object?>[],
    'inputs': <Object?>[],
    'cause': null,
    'lateOn': null,
    'hiddenOn': null,
    'lastDevice': null,
    'lastApp': null,
    'key': null,
    'notTracked': false,
    'plausibleMin': null,
    'plausibleMax': null,
    'about': null,
    ...?metricStates[metric],
  };

  /// The coach's suggestions on resting burn's sheet (FR-TRD-10), made up.
  final suggestions = <Map<String, Object?>>[
    {
      'key': 'bmr.windowDays',
      'name': 'Days it looks back',
      'value': 28,
      'current': 7,
      'reason':
          'Looking back 7 days, your weigh-ins and logged days put it at '
          '2,193 on their own, give or take 760. Looking back 28 days, that '
          'narrows to give or take 170.',
      'figureNow': 1902,
      'figureWith': 1998,
    },
  ];

  /// Whose resting burn the sheet shows: one of [RestingBurnPeople]. By
  /// default someone a month in who has set resting burn to look back over
  /// 7 days, so the sheet has a setting to suggest.
  String restingBurnPerson = 'a month in, looking back a week';

  /// The same person looking back over 28 days, for the settings preview.
  static const _restingBurnLookingBackFurther = 'a month in';

  /// Changes the person's explanation before it's sent, for a case none of
  /// the made-up people show.
  void Function(Map<String, Object?> explanation)? changeRestingBurn;

  /// Suggestions put off with Not now, by setting.
  final dismissedSuggestions = <String>{};

  /// A figure worked out with and without a change (FR-ENG-02), made up. For
  /// resting burn, the change is looking back over 28 days.
  Map<String, Object?> figurePreview(String figure) {
    final now = explanation(figure);
    final proposed = figure == 'bmr.estimate'
        ? RestingBurnPeople.explanation(_restingBurnLookingBackFurther)
        : explanation(figure);
    final start = DateTime(2026, 7, 12);
    return {
      'figure': figure,
      'date': '2026-08-08',
      'label': now['label'],
      'unit': 'kcal',
      'now': now['value'],
      'proposed': figure == 'bmr.estimate' ? proposed['value'] : 1880,
      'workingNow': now,
      'workingProposed': proposed,
      'days': [
        for (var i = 0; i < 28; i++)
          {
            'date': ApiDateForTests.day(start.add(Duration(days: i))),
            'now': 1900 - i * 9 + (i % 4) * 40,
            'proposed': 1930 - i * 2 + (i % 4) * 12,
            'flaggedNow': i > 22,
            'flaggedProposed': false,
          },
      ],
      'moves': [
        {'key': 'average', 'unit': 'kcal', 'now': 1790, 'proposed': 1905},
        {'key': 'swing', 'unit': 'kcal', 'now': 46, 'proposed': 15},
        {'key': 'flagged', 'unit': 'days', 'now': 5, 'proposed': 0},
        {'key': 'balance', 'unit': 'kcal', 'now': -420, 'proposed': -540},
        {'key': 'onBudget', 'unit': 'days', 'now': 9, 'proposed': 14},
      ],
    };
  }

  static final first = DateTime(2025, 12, 13);
  static final last = DateTime(2026, 8, 8);

  /// Every day of the chart, all time.
  final List<Map<String, Object?>> days = _build();

  /// The budget the server sends for [day] with a target deficit of zero:
  /// holding steady (NFR-UX-12, FR-TRD-07).
  static const Map<String, Object?> holdingBudget = {
    'basis': 'DEFICIT',
    'burn': 3006,
    'targetDeficit': 0,
    'budget': 3006,
    'eaten': 1954,
    'left': 1052,
    'deficit': 1052,
    'severity': 0,
    'status': 'ON_TRACK',
  };

  /// What `GET /stats/days/{date}` answers: Today on the canvas.
  Map<String, Object?> day(String date) => {
    'date': date,
    'status': 'OPEN',
    'partial': true,
    'intake': {
      'kcal': 1954,
      'proteinG': 190,
      'carbsG': 114,
      'fatG': 82,
      'sugarG': 40,
      'fibreG': 20,
      'alcoholStd': 0,
    },
    'activeKcal': 1155,
    'activeSource': 'added',
    'activeParts': {'stepsKcal': 420, 'workoutsKcal': 610, 'otherKcal': 125},
    'estimatedBmr': {
      'value': 1851,
      'lowConfidence': false,
      'leaningOnPrior': false,
      'coverage': 0.86,
      'startingEstimate': 2200,
      'confidence': 'FIRM',
      'plusMinus': 160,
      'note': null,
    },
    'out': 3006,
    'balance': -1052,
    'balanceSmoothed': -780,
    'weight': {'value': 84.4, 'readOn': date, 'trend': 84.6, 'unit': 'kg'},
    'waist': {'value': 89.4, 'readOn': date, 'trend': 89.6, 'unit': 'cm'},
    'steps': 11000,
    'targets': [
      {
        'name': 'Protein',
        'metric': 'intake.protein',
        'comparator': 'atLeast',
        'value': 160,
        'unit': 'g',
      },
      // A default from the day's budget, with no carbs target of its own
      // (FR-TRD-17).
      {
        'name': 'Carbs',
        'metric': 'intake.carbs',
        'comparator': 'about',
        'value': 240,
        'unit': 'g',
        'byDefault': true,
      },
      {
        'name': 'Daily deficit',
        'metric': 'energy.balance',
        'comparator': 'atMost',
        'value': -500,
        'unit': 'kcal',
      },
    ],
    'paramsHash': '5f1c0e9a7d2b4c61',
    // As the server works it out (FR-TRD-07, D74).
    'budget': {
      'basis': 'DEFICIT',
      'burn': 3006,
      'targetDeficit': 500,
      'budget': 2506,
      'eaten': 1954,
      'left': 552,
      'deficit': 1052,
      'severity': 0,
      'status': 'ON_TRACK',
    },
  };

  /// What `GET /stats/days/{date}/tiles` answers (FR-TRD-09): the same day
  /// as [day], with made-up sleep, heart and averages.
  Map<String, Object?> tiles(String date, List<Object?> metrics) => {
    'date': date,
    'tiles': [
      for (final metric in metrics)
        if (_tiles[metric] case final t?)
          {
            'metric': metric,
            'label': t.$1,
            'unit': t.$2,
            'value': t.$3,
            'partial': !'$metric'.startsWith('measurement.'),
            'readOn': '$metric'.startsWith('measurement.') ? date : null,
            'trend': t.$4,
            'average7': t.$5,
          },
    ],
  };

  static const _tiles = <String, (String, String, num?, num?, num?)>{
    'measurement.weight': ('Weight', 'kg', 84.4, 84.6, null),
    'measurement.waist': ('Waist', 'cm', 89.4, 89.6, null),
    'measurement.hip': ('Hip', 'cm', 101.2, 101.0, null),
    'activity.steps': ('Steps', 'steps', 11000, null, 9412),
    'activity.activeKcal': ('Active burn', 'kcal', 1155, null, 1043),
    'intake.kcal': ('Energy in', 'kcal', 1954, null, 2210),
    'intake.protein': ('Protein', 'g', 190, null, 172),
    'sleep.duration': ('Sleep', 'h', 7.25, null, 7.0),
    'sleep.deep': ('Deep sleep', 'min', 72, null, 64),
    'heart.resting': ('Resting heart rate', 'bpm', 52, null, 54),
    'workouts.count': ('Workouts', 'sessions', 1, null, 0.57),
    'activity.activeMinutes': ('Active minutes', 'min', 45, null, 18),
    'runs.distanceKm': ('Run distance', 'km', 5.4, null, 1.2),
    'runs.paceMinPerKm': ('Running pace', 'min/km', 5.7, null, 5.9),
    'meals.count': ('Meals', 'meals', 2, null, 2.6),
  };

  /// What `GET /days/{date}` answers: the day's entries.
  Map<String, Object?> entries(String date) => {
    'date': date,
    'status': 'OPEN',
    'closedAt': null,
    'autoClosed': false,
    'totals': {
      'kcal': 1954,
      'proteinG': 190,
      'carbsG': 160,
      'fatG': 70,
      'sugarG': 0,
      'fibreG': 0,
      'alcoholStd': 0,
      'activeKcal': 0,
      'steps': 0,
      'foodCount': 2,
      'activityCount': 1,
      'measurementCount': 0,
    },
    'entries': [
      _food(date, '07:10:00', 'Porridge with berries', 420, 'PRECISE'),
      _food(date, '12:40:00', 'Chicken and avocado salad', 610, 'ESTIMATED'),
      {
        'id': 'e0000000-0000-4000-8000-000000000003',
        'kind': 'ACTIVITY',
        'occurredOn': date,
        'time': '17:30:00',
        'description': 'Leg day',
        'provenance': 'PRECISE',
        'source': 'HEALTH_CONNECT',
        'confidence': 1,
        'assumptions': <String>[],
        'deleted': false,
        'activity': {'type': 'gym', 'activeKcal': 455, 'durationMin': 62},
      },
      _food(
        date,
        '19:30:00',
        'Kangaroo fillet, sweet potato mash',
        924,
        'PRECISE',
      ),
    ],
  };

  ChartResponseJson chart(String window) {
    var shown = days;
    final last = RegExp(r'^last:(\d+)').firstMatch(window);
    if (last != null) {
      final n = int.parse(last.group(1)!);
      shown = days.sublist(math.max(0, days.length - n));
    }
    final weights = [for (final d in shown) ?d['weightTrend'] as num?];
    final waists = [for (final d in shown) ?d['waistTrend'] as num?];
    return {
      'window': {
        'spec': window,
        'from': shown.first['date'],
        'to': shown.last['date'],
        'days': shown.length,
      },
      'days': shown,
      'startBmr': 2200,
      'targets': [
        {
          'name': 'Target',
          'metric': 'energy.balanceSmoothed',
          'comparator': 'about',
          'value': -500,
          'unit': 'kcal',
        },
      ],
      'summary': {
        'weightTrend': weights.last,
        'weightChange': _round(weights.last - weights.first),
        'waistTrend': waists.last,
        'waistChange': _round(waists.last - waists.first),
        'bmr': shown.last['bmr'],
        'balanceSmoothed': shown.last['balanceSmoothed'],
        'bmrNote': 'Rough estimate',
      },
      'coverage': {'intake': 0.71, 'weight': 0.8, 'waist': 0.14},
      'paramsHash': '5f1c0e9a7d2b4c61',
      'params': {'bmr.windowDays': 21, 'bmr.startKcal': 2200},
    };
  }

  /// Show the working for a figure on the chart's last day. Resting burn's
  /// is one of the server's made-up people, exactly as it sends them.
  Map<String, Object?> explanation(String figure) {
    if (figure != 'bmr.estimate') return _explanation(figure);
    final explanation = RestingBurnPeople.explanation(restingBurnPerson);
    changeRestingBurn?.call(explanation);
    return explanation;
  }

  Map<String, Object?> _explanation(String figure) => {
    'figure': figure,
    'label': figure == 'energy.active' ? 'Active burn' : 'Estimated BMR',
    'date': '2026-08-08',
    'value': figure == 'energy.active' ? 720 : 1802,
    'unit': 'kcal',
    'formula': 'B_raw = λ × B_obs + (1 − λ) × prior\nB = B(yesterday) + β × (B_raw − B(yesterday))',
    'worked': 'B_raw = 0.34 × 1,030 + 0.66 × 2,200 = 1,802\nB = 1,770 + 0.15 × (1,802 − 1,770) = 1,775',
    'steps': [
      {'symbol': 'coverage', 'label': 'Coverage', 'value': 0.24, 'unit': null},
      {
        'symbol': 'λ',
        'label': 'Share given to the observed value',
        'value': 0.34,
        'unit': null,
      },
      {'symbol': 'B', 'label': 'Estimated BMR', 'value': 1775, 'unit': 'kcal'},
    ],
    'window': {
      'spec': 'last:21@2026-08-08',
      'from': '2026-07-19',
      'to': '2026-08-08',
      'days': 21,
    },
    'coverage': 0.24,
    'provenanceMix': {'precise': 0.6, 'estimated': 0.4, 'reconstructed': 0},
    'daysUsed': 5,
    'inputs': [
      {
        'date': '2026-08-07',
        'status': 'CLOSED',
        'value': null,
        'intake': 2625,
        'active': 835,
        'weighIn': null,
        'trend': 84.7,
        'weight': 1,
        'counted': true,
        'source': '100% estimated',
      },
      {
        'date': '2026-08-06',
        'status': 'UNLOGGED',
        'value': null,
        'intake': null,
        'active': 1083,
        'weighIn': 85.0,
        'trend': 84.7,
        'weight': 0,
        'counted': false,
        'source': 'nothing logged',
      },
    ],
    'settings': [
      {
        'key': 'bmr.minCoverage',
        'value': 0.7,
        'description': 'Coverage needed to fully trust the observed value',
      },
      {
        'key': 'bmr.startKcal',
        'value': 2200,
        'description':
            'Your starting BMR estimate, also drawn as the Start BMR line',
      },
    ],
    'summary': "Estimated BMR is the energy you use in a day apart from logged activity. There wasn't enough logged to trust that fully, so it's blended with your starting estimate of 2,200 kcal.",
    'notes': [
      if (figure != 'energy.active')
        'Open days are shown but not counted, because they may still change.',
    ],
    'paramsHash': '5f1c0e9a7d2b4c61',
    // Active burn as pictures (FR-TRD-06): its sum and last four weeks.
    if (figure == 'energy.active')
      'picture': {
        'terms': [
          {
            'label': 'steps',
            'value': 320,
            'unit': 'kcal',
            'role': 'steps',
            'op': null,
          },
          {
            'label': 'workouts',
            'value': 300,
            'unit': 'kcal',
            'role': 'workouts',
            'op': '+',
          },
          {
            'label': 'other activities',
            'value': 100,
            'unit': 'kcal',
            'role': 'other',
            'op': '+',
          },
        ],
        'result': {
          'label': 'active burn',
          'value': 720,
          'unit': 'kcal',
          'role': 'active',
          'op': null,
        },
        'untrusted': null,
        'history': [
          for (var i = 0; i < 28; i++)
            {
              'date': DateTime(
                2026,
                7,
                12 + i,
              ).toIso8601String().substring(0, 10),
              'value': i % 9 == 4 ? null : 400 + (i * 53 % 420),
              'logged': i % 9 != 4,
              'flagged': false,
            },
        ],
        'daysLogged': 25,
      },
    // Active burn's sources and which counted (FR-TRD-08).
    if (figure == 'energy.active')
      'parts': [
        {
          'label': 'Steps',
          'detail': '8,000 steps × 0.0005 kcal per step per kg × 80.0 kg',
          'value': 320,
          'unit': 'kcal',
          'level': 0,
          'counted': false,
        },
        {
          'label': 'Workouts and logged activity',
          'detail': null,
          'value': 400,
          'unit': 'kcal',
          'level': 0,
          'counted': true,
        },
        {
          'label': 'Push',
          'detail': "Coach's estimate 300, watch 250: the larger counts",
          'value': 300,
          'unit': 'kcal',
          'level': 1,
          'counted': true,
        },
      ],
  };

  /// Made-up gym days (FR-TRN-29) for a window: Monday, Tuesday, Thursday
  /// and Friday most weeks, Saturday every other week, and a lighter week
  /// now and then. All time runs from 2 March to 15 June 2026.
  Map<String, Object?> gymDays(String window) {
    var from = DateTime(2026, 3, 2);
    var to = DateTime(2026, 6, 15);
    if (window.startsWith('range:')) {
      final [a, b] = window.substring(6).split('..');
      from = DateTime.parse(a);
      to = DateTime.parse(b);
    }
    final series = <Map<String, Object?>>[];
    for (
      var d = from;
      !d.isAfter(to);
      d = DateTime(d.year, d.month, d.day + 1)
    ) {
      final week = d.difference(DateTime(2026, 1, 5)).inDays ~/ 7;
      final light = week % 5 == 3;
      final went = switch (d.weekday) {
        DateTime.monday || DateTime.thursday => true,
        DateTime.tuesday || DateTime.friday => !light,
        DateTime.saturday => week.isOdd && !light,
        _ => false,
      };
      series.add({
        'date':
            '${d.year}-${'${d.month}'.padLeft(2, '0')}-${'${d.day}'.padLeft(2, '0')}',
        'value': went ? 1 : 0,
        'trend': null,
        'newLow': false,
        'newHigh': false,
      });
    }
    return {
      ...trend('gym.days'),
      'label': 'Gym days',
      'unit': 'days',
      'series': series,
    };
  }

  Map<String, Object?> trend(String metric) {
    final available =
        !metric.startsWith('sleep.') &&
        !metric.startsWith('heart.') &&
        !metric.startsWith('training.');
    final series = available
        ? [
            for (final d in days.sublist(days.length - 30))
              {
                'date': d['date'],
                'value': d['waist'] ?? d['weight'],
                'trend': d['waistTrend'],
                'newLow': false,
                'newHigh': false,
              },
          ]
        : <Map<String, Object?>>[];
    return {
      'metric': metric,
      'label': metric == 'measurement.waist' ? 'Waist' : metric,
      'unit': available ? 'cm' : null,
      'window': {
        'spec': 'all',
        'from': '2026-07-10',
        'to': '2026-08-08',
        'days': 30,
      },
      'latest': available ? 89.7 : null,
      'change': available ? 0.6 : null,
      'slopePerWeek': available ? 0.14 : null,
      'lowest': available ? 89.0 : null,
      'highest': available ? 89.7 : null,
      'coverage': available ? 0.14 : 0,
      'provenanceMix': {
        'precise': available ? 1 : 0,
        'estimated': 0,
        'reconstructed': 0,
      },
      'daysUsed': available ? 4 : 0,
      'available': available,
      'series': series,
      'paramsHash': '5f1c0e9a7d2b4c61',
      'restartedOn': null,
      'confidence': available
          ? _confidence(series.length, 'readings')
          : {
              'tier': 'NONE',
              'readings': 0,
              'noun': 'readings',
              'note': 'No readings yet',
            },
    };
  }

  /// The engine settings for Advanced → Calculations, a few of them, as the
  /// API describes them, with made-up values.
  final calcSettings = <Map<String, Object?>>[
    _setting('bmr.minCoverage', {'value': 0.7, 'overridden': false}),
    _setting('bmr.startKcal', {
      'value': 2200,
      'defaultValue': null,
      'overridden': true,
    }),
    _setting('trend.method', {'value': 'ewma', 'overridden': false}),
  ];

  /// The setting [key] as the API sent it (recorded.dart), with [values].
  static Map<String, Object?> _setting(
    String key,
    Map<String, Object?> values,
  ) => {
    ...(Recorded('stats').response('GET /api/v1/calc-profiles')['settings']!
            as List)
        .cast<Map<String, Object?>>()
        .firstWhere((setting) => setting['key'] == key),
    ...values,
  };

  final calcHistory = <Map<String, Object?>>[
    {
      'id': 'c0000000-0000-4000-8000-000000000001',
      'hash': '5f1c0e9a7d2b4c61',
      'label': 'Start BMR 2,200',
      'params': {'bmr.startKcal': 2200},
      'createdAt': '2026-11-20T01:00:00Z',
      'lastUsedAt': '2026-11-20T01:00:00Z',
      'active': true,
    },
    {
      'id': 'c0000000-0000-4000-8000-000000000002',
      'hash': '9a2b4c615f1c0e7d',
      'label': '',
      'params': {'bmr.startKcal': null},
      'createdAt': '2026-11-10T01:00:00Z',
      'lastUsedAt': '2026-11-10T01:00:00Z',
      'active': false,
    },
  ];

  Map<String, Object?> _profiles() => {
    'settings': calcSettings,
    'current': calcHistory.firstWhere((p) => p['active'] == true),
    'defaults': {
      'id': null,
      'hash': '0000aaaa1111bbbb',
      'label': 'Defaults',
      'params': <String, Object?>{},
      'createdAt': null,
      'lastUsedAt': null,
      'active': false,
    },
    'history': calcHistory,
  };

  void install(FakeBackend backend) {
    backend.prefixHandlers.addAll({
      'GET /api/v1/stats/days/': (request) {
        final parts = request.options.path.split('/');
        if (parts.last == 'tiles') {
          final asked = request.options.queryParameters['metrics'];
          final metrics = asked is ListParam ? asked.value : asked as List;
          return FakeBackend.json(200, tiles(parts[parts.length - 2], metrics));
        }
        return FakeBackend.json(200, day(parts.last));
      },
      'GET /api/v1/days/': (request) =>
          FakeBackend.json(200, entries(request.options.path.split('/').last)),
    });
    backend.prefixHandlers['POST /api/v1/calc-profiles/c'] = (request) {
      final id = request.options.path.split('/')[4];
      for (final profile in calcHistory) {
        profile['active'] = profile['id'] == id;
      }
      return FakeBackend.json(
        200,
        calcHistory.firstWhere((p) => p['id'] == id),
      );
    };
    backend.handlers.addAll({
      'GET /api/v1/calc-profiles': (_) => FakeBackend.json(200, _profiles()),
      'POST /api/v1/calc-profiles/preview': (request) {
        final proposed = chart('all');
        proposed['summary'] = {
          ...(proposed['summary']! as Map<String, Object?>),
          'bmr': 1137,
        };
        proposed['paramsHash'] = '1234abcd1234abcd';
        final body = request.body! as Map;
        return FakeBackend.json(200, {
          'current': chart('all'),
          'proposed': proposed,
          'figure': body['figure'] == null
              ? null
              : figurePreview('${body['figure']}'),
        });
      },
      'GET /api/v1/stats/working/suggestions': (request) {
        final figure = '${request.options.queryParameters['figure']}';
        return FakeBackend.json(200, {
          'figure': figure,
          'date': '2026-08-08',
          'status': 'READY',
          'suggestions': [
            for (final s in suggestions)
              if (!dismissedSuggestions.contains(s['key'])) s,
          ],
          'notes': [
            'Two of the days it looks back over were logged only in part.',
          ],
          'settingsLookRight': null,
          'writtenAt': '2026-08-08T08:00:00Z',
        });
      },
      'POST /api/v1/stats/working/suggestions/dismiss': (request) {
        dismissedSuggestions.add('${(request.body! as Map)['key']}');
        return ResponseBody.fromString('', 204);
      },
      'POST /api/v1/calc-profiles': (request) {
        final body = request.body! as Map;
        for (final profile in calcHistory) {
          profile['active'] = false;
        }
        final saved = <String, Object?>{
          'id': 'c0000000-0000-4000-8000-000000000003',
          'hash': '1234abcd1234abcd',
          'label': body['label'] ?? '',
          'params': body['changes'],
          'createdAt': '2026-11-29T01:00:00Z',
          'lastUsedAt': '2026-11-29T01:00:00Z',
          'active': true,
        };
        calcHistory.insert(0, saved);
        return FakeBackend.json(200, saved);
      },
      'GET /api/v1/trends/estimates': (_) => FakeBackend.json(200, {
        'estimates': [_visceral(), _waistToHeight()],
      }),
      'GET /api/v1/trends/estimates/visceralFat': (_) =>
          FakeBackend.json(200, estimate()),
      'GET /api/v1/trends/estimates/waistToHeight': (_) =>
          FakeBackend.json(200, emptyEstimate()),
      'GET /api/v1/trends/body-energy': (request) => FakeBackend.json(
        200,
        chart('${request.options.queryParameters['window'] ?? 'all'}'),
      ),
      // Every metric is coming in, logged by you, but those in
      // [metricStates] (FR-MET-02).
      'GET /api/v1/metrics/states': (request) {
        final asked = request.options.queryParameters['metrics'];
        final metrics = asked is ListParam ? asked.value : asked as List;
        return FakeBackend.json(200, {
          'today': '2026-06-15',
          'hub': 'HEALTH_CONNECT',
          'lastSyncedAt': null,
          'states': [for (final m in metrics) metricState('$m')],
        });
      },
      'GET /api/v1/metrics/key': (_) => FakeBackend.json(200, {
        'today': '2026-06-15',
        'hub': 'HEALTH_CONNECT',
        'lastSyncedAt': null,
        'states': [
          for (final (i, m) in keyMetrics.indexed)
            {...metricState(m), 'key': i + 1},
        ],
      }),
      // Every chart has data but drinking and heart rate.
      'GET /api/v1/trends/with-data': (request) {
        final asked = request.options.queryParameters['metrics'];
        final metrics = asked is ListParam ? asked.value : asked as List;
        return FakeBackend.json(200, {
          'window': {
            'spec': '${request.options.queryParameters['window'] ?? 'all'}',
            'from': '2025-12-13',
            'to': '2026-08-08',
            'days': 239,
          },
          'metrics': [
            for (final m in metrics)
              if (m != 'alcohol.days' && m != 'heart.avg')
                {'metric': m, 'days': 30},
          ],
        });
      },
      'GET /api/v1/stats/explain': (request) => FakeBackend.json(
        200,
        explanation('${request.options.queryParameters['figure']}'),
      ),
      'GET /api/v1/trends': (request) => FakeBackend.json(
        200,
        const {
              'gym.days',
              'sessions.workout.strength.days',
            }.contains(request.options.queryParameters['metric'])
            ? gymDays('${request.options.queryParameters['window'] ?? 'all'}')
            : trend('${request.options.queryParameters['metric']}'),
      ),
      'GET /api/v1/stats': (request) => FakeBackend.json(200, {
        'metric': request.options.queryParameters['metric'],
        'label': 'Workouts',
        'unit': 'workouts',
        'aggregation': 'perWeek',
        'value': 3.2,
        'window': {
          'spec': 'all',
          'from': '2025-12-13',
          'to': '2026-08-08',
          'days': 239,
        },
        'coverage': 0.71,
        'provenanceMix': {'precise': 1, 'estimated': 0, 'reconstructed': 0},
        'daysUsed': 170,
        'available': true,
        'series': null,
        'paramsHash': '5f1c0e9a7d2b4c61',
        'restartedOn': null,
        'confidence': _confidence(170, 'days'),
      }),
      'GET /api/v1/measurement-types': (_) => FakeBackend.json(200, {
        'types': [
          for (final (key, label, unit) in [
            ('weight', 'Weight', 'kg'),
            ('waist', 'Waist', 'cm'),
            ('hip', 'Hip', 'cm'),
          ])
            {
              'id': 'a0000000-0000-4000-8000-00000000000${key.length}',
              'key': key,
              'label': label,
              'unit': unit,
              'valueKind': 'NUMBER',
              'aliases': <String>[],
              'accepts': <String>[],
              'sensitive': false,
              'seeded': true,
              'definitionVersion': 1,
              'definitionConfirmed': true,
              'archivedAt': null,
              'definition': {
                'what': '',
                'how': '',
                'timing': '',
                'equipment': '',
              },
            },
        ],
      }),
    });
  }

  // Estimates from measurements (FR-MEAS-06 to FR-MEAS-08), made-up figures.
  static const _waistMidpoint = {
    'key': 'waist_midpoint',
    'label': 'Waist at midpoint',
    'unit': 'cm',
    'site': 'Around the waist, midway between the lowest rib and the top of the hip bone',
    'purpose': 'The site health guidelines use',
  };
  static const _upperThigh = {
    'key': 'upper_thigh',
    'label': 'Upper thigh',
    'unit': 'cm',
    'site': 'Around the top of the thigh, just below the buttock crease',
    'purpose': 'Goes into the visceral fat estimate',
  };

  static Map<String, Object?> _visceral() => {
    'equation': {
      'key': 'visceralFat',
      'metric': 'estimate.visceralFat',
      'label': 'Visceral fat',
      'unit': 'cm²',
      'decimals': 0,
      'about': 'The area of visceral fat a CT scan would show. It\'s an estimate, not a scan.',
      'source': 'Samouda et al., Obesity 2013',
      'sourceNote': 'The equation behind a published calculator.',
      'population': 'Checked against CT scans of 253 hospital patients.',
      'errorNote':
          'In the study, 95 in 100 estimates were within this of the CT scan.',
      'lines': [
        {'value': 130, 'label': 'Visceral obesity'},
        {'value': 100, 'label': 'Stricter level'},
      ],
      'inputs': [_waistMidpoint, _upperThigh],
    },
    'latest': _point('2026-11-28', 149.5, 99, 63.2),
    'needs': {
      'profile': <String>[],
      'measurements': <Object>[],
      'noDayWithAll': false,
      'underAge': false,
    },
  };

  static Map<String, Object?> _waistToHeight() => {
    'equation': {
      'key': 'waistToHeight',
      'metric': 'estimate.waistToHeight',
      'label': 'Waist to height',
      'unit': 'ratio',
      'decimals': 2,
      'about': 'Your waist at midpoint divided by your height.',
      'source': 'A published guideline',
      'sourceNote': null,
      'population': 'A simple screening sign for adults, not a diagnosis.',
      'errorNote': null,
      'lines': [
        {'value': 0.5, 'label': 'Sign of fat around the middle'},
      ],
      'inputs': [_waistMidpoint],
    },
    'latest': null,
    'needs': {
      'profile': ['height'],
      'measurements': [_waistMidpoint],
      'noDayWithAll': false,
      'underAge': false,
    },
  };

  static Map<String, Object?> _point(
    String date,
    double value,
    double waist,
    double thigh,
  ) => {
    'date': date,
    'value': value,
    'low': value - 113,
    'high': value + 113,
    'terms': [
      {
        'input': 'waist_midpoint',
        'label': 'Waist at midpoint',
        'coefficient': 6,
        'value': waist,
        'unit': 'cm',
        'measuredOn': date,
        'contribution': 6 * waist,
      },
      {
        'input': 'upper_thigh',
        'label': 'Upper thigh',
        'coefficient': -4.41,
        'value': thigh,
        'unit': 'cm',
        'measuredOn': date,
        'contribution': -4.41 * thigh,
      },
    ],
    'cautions': <String>[],
  };

  Map<String, Object?> estimate() => {
    ..._visceral(),
    'window': {
      'spec': 'all',
      'from': '2026-09-01',
      'to': '2026-11-28',
      'days': 89,
    },
    'points': [
      _point('2026-09-01', 184.5, 104, 62),
      _point('2026-10-15', 165.0, 101.5, 62.6),
      _point('2026-11-28', 149.5, 99, 63.2),
    ],
    'change': {
      'from': '2026-09-01',
      'to': '2026-11-28',
      'change': -35.0,
      'drivers': [
        {
          'input': 'waist_midpoint',
          'label': 'Waist at midpoint',
          'inputChange': -5.0,
          'unit': 'cm',
          'contribution': -30.0,
        },
        {
          'input': 'upper_thigh',
          'label': 'Upper thigh',
          'inputChange': 1.2,
          'unit': 'cm',
          'contribution': -5.3,
        },
      ],
    },
    'mayBeMuscle': true,
    'companion': {
      'key': 'waistToHeight',
      'label': 'Waist to height',
      'unit': 'ratio',
      'decimals': 2,
      'latest': {
        'date': '2026-11-28',
        'value': 0.535,
        'terms': <Object>[],
        'cautions': <String>[],
      },
      'lines': [
        {'value': 0.5, 'label': 'Sign of fat around the middle'},
      ],
    },
    'scans': [
      {'date': '2026-10-20', 'value': 140},
    ],
  };

  Map<String, Object?> emptyEstimate() => {
    ..._waistToHeight(),
    'window': {
      'spec': 'all',
      'from': '2026-09-01',
      'to': '2026-11-28',
      'days': 89,
    },
    'points': <Object>[],
    'change': null,
    'mayBeMuscle': false,
    'companion': null,
    'scans': <Object>[],
  };

  static Map<String, Object?> _food(
    String date,
    String time,
    String description,
    int kcal,
    String provenance,
  ) => {
    'id': 'e0000000-0000-4000-8000-${time.substring(0, 2)}0000000000',
    'kind': 'FOOD',
    'occurredOn': date,
    'time': time,
    'description': description,
    'provenance': provenance,
    'source': 'CHAT',
    'confidence': provenance == 'PRECISE' ? 1 : 0.7,
    'assumptions': <String>[],
    'deleted': false,
    'food': {'kcal': kcal, 'mealSlot': 'LUNCH'},
  };

  static List<Map<String, Object?>> _build() {
    final count = last.difference(first).inDays + 1;
    final step = (count - 1) / (_weight.length - 1);
    num interp(List<num> points, int i) {
      final x = i / step;
      final k = math.min(x.floor(), points.length - 2);
      final f = x - k;
      return points[k] + f * (points[k + 1] - points[k]);
    }

    final thinFrom = DateTime(2026, 6, 1);
    final tripFrom = DateTime(2026, 2, 8);
    final tripTo = DateTime(2026, 2, 15);
    var lowWeight = double.infinity;
    var lowWaist = double.infinity;
    return [
      for (var i = 0; i < count; i++)
        () {
          final date = first.add(Duration(days: i));
          final thin = !date.isBefore(thinFrom);
          final reconstructed =
              !date.isBefore(tripFrom) && !date.isAfter(tripTo);
          final logged = reconstructed || (thin ? i % 4 == 0 : i % 13 != 5);
          final weighIn = (thin ? i % 2 == 0 : i % 5 != 2)
              ? _round(interp(_weight, i) + 0.45 * math.sin(i * 1.7))
              : null;
          final waist = date.weekday == DateTime.monday
              ? _round(interp(_waist, i) + 0.4 * math.cos(i))
              : null;
          final weightNewLow =
              weighIn != null && weighIn < lowWeight && lowWeight.isFinite;
          final waistNewLow =
              waist != null && waist < lowWaist && lowWaist.isFinite;
          if (weighIn != null) {
            lowWeight = math.min(lowWeight, weighIn.toDouble());
          }
          if (waist != null) lowWaist = math.min(lowWaist, waist.toDouble());
          // After June the engine leans on the starting estimate instead of
          // following the sheet's slide (SPEC §5.3).
          final oldBmr = interp(_bmr, i);
          final bmr = thin ? 0.45 * oldBmr + 0.55 * 2200 : oldBmr;
          final smoothed = interp(_deficit, i);
          return <String, Object?>{
            'date': _iso(date),
            'status': reconstructed
                ? 'RECONSTRUCTED'
                : logged
                ? 'CLOSED'
                : 'UNLOGGED',
            'logged': logged,
            'reconstructed': reconstructed,
            'weight': weighIn,
            'weightTrend': _round(interp(_weight, i)),
            'waist': waist,
            'waistTrend': _round(interp(_waist, i)),
            'balance': logged
                ? _round(smoothed + 380 * math.sin(i * 2.3))
                : null,
            'balanceSmoothed': _round(smoothed),
            'bmr': _round(bmr),
            'bmrLowConfidence': false,
            'bmrConfidence': 'FIRM',
            'bmrLeaningOnPrior': thin,
            'weightNewLow': weightNewLow,
            'waistNewLow': waistNewLow,
          };
        }(),
    ];
  }

  static num _round(num v) => (v * 100).round() / 100;

  /// A figure that rests on [readings], enough to be firm (FR-COACH-13).
  static Map<String, Object?> _confidence(int readings, String noun) => {
    'tier': 'FIRM',
    'readings': readings,
    'noun': noun,
    'note': 'Based on $readings $noun',
  };

  static String _iso(DateTime d) =>
      '${d.year}-${'${d.month}'.padLeft(2, '0')}-${'${d.day}'.padLeft(2, '0')}';
}

typedef ChartResponseJson = Map<String, Object?>;

/// Dates as the API writes them, for fixtures.
abstract final class ApiDateForTests {
  static String day(DateTime d) =>
      '${d.year}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';
}
