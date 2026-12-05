import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:material_ui/material_ui.dart' show ValueKey;
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/today/goals_line.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Today's line (FR-GOAL-13), as the phone words it, with made-up goals.
void main() {
  final l10n = AppLocalizationsEn();

  TodayLineItem item(
    String fix, {
    String name = 'Steps',
    num? amount,
    String unit = 'steps',
    String status = 'BEHIND',
    String? due,
  }) => TodayLineItem.fromJson(
    apiJson(
      'TodayLineItem',
      apiJson('TodayLineItem', {
        'goalId': 'g1',
        'name': name,
        'status': status,
        'fix': fix,
        'amount': amount,
        'unit': unit,
        'due': due,
      }),
    ),
  );

  test('says what would put each goal right today', () {
    expect(
      goalsLineItemText(l10n, item('SHORT_TODAY', amount: 2400)),
      'Steps: 2,400 steps to go today.',
    );
    expect(
      goalsLineItemText(
        l10n,
        item('UNDER_A_DAY_THIS_WEEK', name: 'Sleep', amount: 50, unit: 'min'),
      ),
      'Sleep: 50 min a day under this week.',
    );
    expect(
      goalsLineItemText(
        l10n,
        item(
          'ABOVE_LINE',
          name: 'Weight',
          amount: 0.3,
          unit: 'kg',
          due: '2026-06-01',
        ),
      ),
      'Weight: 0.3 kg above the line to 1 June.',
    );
    expect(
      goalsLineItemText(
        l10n,
        item('SHORT_THIS_WEEK', name: 'Train', amount: 1, unit: 'sessions'),
      ),
      'Train: 1 session to go this week.',
    );
    expect(
      goalsLineItemText(
        l10n,
        item('SHORT_THIS_WEEK', name: 'Train', amount: 2, unit: 'sessions'),
      ),
      'Train: 2 sessions to go this week.',
    );
    expect(
      goalsLineItemText(l10n, item('TICK_TODAY', name: 'Stretch')),
      'Stretch: not ticked yet today.',
    );
    expect(
      goalsLineItemText(l10n, item('STATUS', name: 'Protein')),
      'Protein: Behind.',
    );
  });

  test('all on track says so with the count, and what is missing once', () {
    final line = TodayLine.fromJson(
      apiJson(
        'TodayLine',
        apiJson('TodayLine', {
          'kind': 'ON_TRACK',
          'total': 3,
          'onTrack': 2,
          'items': <Object?>[],
          'missing': {
            'goalId': 'g3',
            'name': 'Waist',
            'status': 'NO_DATA',
            'fix': 'NO_DATA',
            'unit': 'cm',
          },
        }),
      ),
    );
    expect(
      goalsLineText(l10n, line),
      '2 of 3 goals on track. Waist: no data yet.',
    );
    expect(
      goalsLineText(
        l10n,
        TodayLine.fromJson(
          apiJson(
            'TodayLine',
            apiJson('TodayLine', {
              'kind': 'ON_TRACK',
              'total': 4,
              'onTrack': 4,
              'items': <Object?>[],
            }),
          ),
        ),
      ),
      'All 4 goals on track.',
    );
  });

  test('with no goals it adds nothing, as the card offers to set them', () {
    expect(
      goalsLineText(
        l10n,
        TodayLine.fromJson(
          apiJson(
            'TodayLine',
            apiJson('TodayLine', {
              'kind': 'NO_GOALS',
              'total': 0,
              'onTrack': 0,
            }),
          ),
        ),
      ),
      isNull,
    );
  });

  testWidgets('shows under your goals on Today', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/goals'] = (_) => FakeBackend.json(200, {
      'date': '2026-06-15',
      'goals': [
        {
          'id': 'g1',
          'sectionId': 'sec-goals',
          'name': 'Walk more',
          'kind': 'MEASURED',
          'metric': 'activity.steps',
          'comparator': 'AT_LEAST',
          'target': 8000,
          'unit': 'steps',
          'cadence': 'DAILY',
          'showOnToday': true,
          'value': 5600,
          'status': 'TO_GO',
          'severity': 0.0,
          'progress': 0.7,
          'periodFrom': '2026-06-15',
          'periodTo': '2026-06-15',
          'streak': 0,
          'history': <Object?>[],
          'summary': 'Walk more',
        },
      ],
      'line': {
        'kind': 'ATTENTION',
        'total': 1,
        'onTrack': 0,
        'items': [
          {
            'goalId': 'g1',
            'name': 'Walk more',
            'status': 'TO_GO',
            'fix': 'SHORT_TODAY',
            'amount': 2400,
            'unit': 'steps',
          },
        ],
      },
    });
    await tester.pumpApp(
      backend: backend,
      overrides: [
        clockProvider.overrideWithValue(() => DateTime(2026, 6, 15, 10)),
      ],
    );
    await tester.skipSplash();

    expect(find.byKey(const ValueKey('goalsLine')), findsOneWidget);
    expect(find.text('Walk more: 2,400 steps to go today.'), findsOneWidget);
  });
}
