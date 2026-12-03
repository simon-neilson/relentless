/// A made-up week for Your week's tests and goldens (FR-COACH-11): Monday 8
/// to Sunday 14 June 2026, with a goal on track, one behind and a streak.
library;

List<Map<String, Object?>> days(List<num?> values, List<bool?> met) => [
  for (var i = 0; i < 7; i++)
    {
      'date': '2026-06-${(8 + i).toString().padLeft(2, '0')}',
      'value': values[i],
      'met': met[i],
    },
];

Map<String, Object?> goal(
  String id,
  String name, {
  required String figure,
  required String status,
  String cadence = 'DAILY',
  String kind = 'MEASURED',
  String unit = 'steps',
  num target = 8000,
  int? daysMet,
  int daysJudged = 0,
  num? value,
  num? change,
  num? aheadOfLine,
  int streak = 0,
  List<Map<String, Object?>>? week,
}) => {
  'id': id,
  'name': name,
  'kind': kind,
  'metric': null,
  'comparator': 'AT_LEAST',
  'target': target,
  'targetHigh': null,
  'unit': unit,
  'cadence': cadence,
  'figure': figure,
  'status': status,
  'daysMet': daysMet,
  'daysJudged': daysJudged,
  'value': value,
  'change': change,
  'aheadOfLine': aheadOfLine,
  'due': cadence == 'BY_DATE' ? '2027-03-01' : null,
  'streak': streak,
  'days': week ?? days(List.filled(7, null), List.filled(7, null)),
};

final recapWeek = <String, Object?>{
  'weekStart': '2026-06-08',
  'weekEnd': '2026-06-14',
  'ended': true,
  'hasStory': true,
  'onToday': true,
  'goalsTotal': 2,
  'goalsOnTrack': 1,
  'goals': [
    goal(
      'g1',
      'Walk more',
      figure: 'DAYS_MET',
      status: 'ON_TRACK',
      daysMet: 6,
      daysJudged: 7,
      value: 9100,
      streak: 4,
      week: days(
        [9400, 8600, 7100, 10200, 8300, 12400, 8900],
        [true, true, false, true, true, true, true],
      ),
    ),
    goal(
      'g2',
      'Workouts',
      figure: 'WEEK_TOTAL',
      status: 'BEHIND',
      cadence: 'WEEKLY',
      unit: 'sessions',
      target: 3,
      value: 2,
    ),
  ],
  'moreGoals': 0,
  'daysWithData': 7,
  'moments': [
    {
      'kind': 'STREAK',
      'goalId': 'g1',
      'name': 'Walk more',
      'value': null,
      'unit': 'steps',
      'count': 3,
      'cadence': 'DAILY',
    },
  ],
  'sessions': null,
  'figures': [],
  'food': null,
  'next': {
    'kind': 'WEEK_TARGET',
    'goalId': 'g2',
    'name': 'Workouts',
    'amount': 3,
    'unit': 'sessions',
    'comparator': 'AT_LEAST',
    'due': null,
  },
  'previousStart': null,
  'nextStart': null,
  'cardSeconds': 7,
};
