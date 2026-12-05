import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show Scrollable;
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/money/money_data.dart';
import 'package:relentless/features/money/money_screen.dart';
import 'package:relentless/features/settings/structure/category_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Money on the phone (SPEC §4.25, FR-MON-01, FR-MON-12), with made-up
/// figures.
void main() {
  final today = clockProvider.overrideWithValue(() => DateTime(2026, 12, 15));
  const wallet = '6c1f0a52-0000-4000-8000-000000000001';
  const groceries = '6c1f0a52-0000-4000-8000-000000000002';
  const budgetId = '6c1f0a52-0000-4000-8000-000000000040';
  const budgetMetric = 'money.budget.6c1f0a5200004000800000000000040';

  /// Serves Money, off until it's turned on.
  void serveMoney(FakeBackend backend) {
    var enabled = false;
    final records = <Map<String, Object?>>[
      {
        'id': '6c1f0a52-0000-4000-8000-000000000010',
        'accountId': wallet,
        'occurredOn': '2026-12-14',
        'amountCents': -1840,
        'description': 'Market stall',
        'categoryId': groceries,
        'categoryConfirmed': true,
        'pending': false,
        'transfer': false,
        'source': 'TYPED',
      },
    ];
    final handlers = backend.handlers;
    handlers['GET /api/v1/money/settings'] = (_) => FakeBackend.json(200, {
      'enabled': enabled,
      'homeCurrency': 'AUD',
      'monthStartDay': 1,
      'coachCanSee': true,
      'accountKinds': const [],
    });
    handlers['PUT /api/v1/money/settings'] = (request) {
      enabled = (request.body! as Map)['enabled'] as bool;
      return FakeBackend.json(200, {'enabled': enabled});
    };
    handlers['GET /api/v1/money/summary'] = (_) => FakeBackend.json(200, {
      'from': '2026-12-01',
      'to': '2026-12-31',
      'spentCents': 1840,
      'inCents': 0,
      'savedCents': 0,
      'uncategorisedCents': 0,
      'toReview': 0,
      'judgedTo': '2026-12-15',
      'missing': const [],
      'byCategory': [
        {
          'categoryId': groceries,
          'name': 'Groceries',
          'spentCents': 1840,
          'usualCents': 52000,
        },
      ],
      'accounts': [
        {
          'id': wallet,
          'name': 'Wallet',
          'kind': 'cash',
          'keptByHand': true,
          'countsAsSavings': false,
          'archived': false,
          'balanceCents': null,
          'coveredTo': '2026-12-15',
        },
      ],
    });
    handlers['GET /api/v1/money/categories'] = (_) => FakeBackend.json(200, {
      'categories': [
        {'id': groceries, 'name': 'Groceries', 'kind': 'SPENDING'},
      ],
    });
    handlers['GET /api/v1/money/transactions'] = (_) =>
        FakeBackend.json(200, {'transactions': records});
    final budgets = <Map<String, Object?>>[];
    handlers['GET /api/v1/money/budgets'] = (_) =>
        FakeBackend.json(200, {'budgets': budgets});
    handlers['POST /api/v1/money/budgets'] = (request) {
      final body = request.body! as Map<String, Object?>;
      final budget = {
        'id': budgetId,
        'targetId': '6c1f0a52-0000-4000-8000-000000000041',
        'metric': budgetMetric,
        'limits': body['limits'],
        'totalCents': 40000,
      };
      budgets.add(budget);
      backend.goals.add({
        'id': '6c1f0a52-0000-4000-8000-000000000041',
        'name': body['name'],
        'kind': 'MEASURED',
        'cadence': 'MONTHLY',
        'metric': budgetMetric,
        'status': 'ON_TRACK',
        'progress': 0.05,
        'target': 400.0,
        'value': 18.4,
        'showOnToday': true,
      });
      return FakeBackend.json(200, budget);
    };
    handlers['PUT /api/v1/money/budgets/$budgetId/limits'] = (request) =>
        FakeBackend.json(200, {...budgets.single, ...request.body! as Map});
    handlers['POST /api/v1/money/transactions'] = (request) {
      final body = request.body! as Map<String, Object?>;
      records.insert(0, {...body, 'id': 'new', 'source': 'TYPED'});
      return FakeBackend.json(200, records.first);
    };
  }

  Future<FakeBackend> openSettings(
    WidgetTester tester, {
    bool money = true,
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    if (money) serveMoney(backend);
    await tester.pumpApp(backend: backend, overrides: [today]);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    // Money is a category of its own, while the server offers it.
    if (!money) return backend;
    await tester.tapText('Money');
    expect(find.byType(SettingsCategoryScreen), findsOneWidget);
    return backend;
  }

  Future<void> scrollTo(WidgetTester tester, String text) =>
      tester.scrollUntilVisible(
        find.text(text),
        300,
        scrollable: find.byType(Scrollable).first,
      );

  testWidgets('Settings has no Money while the server doesn\'t offer it', (
    tester,
  ) async {
    await openSettings(tester, money: false);
    expect(find.text('Money'), findsNothing);
    expect(find.text('Track money'), findsNothing);
  });

  testWidgets('Money is off until turned on, then opens on the month', (
    tester,
  ) async {
    final backend = await openSettings(tester);
    await scrollTo(tester, 'Track money');
    expect(find.text('Open Money'), findsNothing);

    await tester.tapText('Track money');
    expect(backend.sentTo('PUT /api/v1/money/settings').single.body, {
      'enabled': true,
    });
    await scrollTo(tester, 'Open Money');
    await tester.tapText('Open Money');

    expect(find.byType(MoneyScreen), findsOneWidget);
    expect(find.text(r'$18'), findsWidgets);
    await scrollTo(tester, 'Groceries');
    expect(find.text('Groceries'), findsWidgets);
  });

  testWidgets('a typed record is sent as money out, on today', (tester) async {
    final backend = await openSettings(tester);
    await scrollTo(tester, 'Track money');
    await tester.tapText('Track money');
    await scrollTo(tester, 'Open Money');
    await tester.tapText('Open Money');

    await tester.tapText('Add a record');
    await tester.enterText(find.bySemanticsLabel('Amount'), '12.50');
    await tester.enterText(find.bySemanticsLabel('What it was'), 'Bakery');
    await tester.tapText('Save');

    expect(backend.sentTo('POST /api/v1/money/transactions').single.body, {
      'accountId': wallet,
      'amountCents': -1250,
      'occurredOn': '2026-12-15',
      'description': 'Bakery',
    });
  });

  testWidgets('a budget is made from the Money screen, then changed', (
    tester,
  ) async {
    final backend = await openSettings(tester);
    await scrollTo(tester, 'Track money');
    await tester.tapText('Track money');
    await scrollTo(tester, 'Open Money');
    await tester.tapText('Open Money');

    await tester.tapText('Set a budget');
    await tester.tap(find.text('Category'));
    await tester.settle();
    await tester.tap(find.text('Groceries').last);
    await tester.settle();
    await tester.enterText(find.bySemanticsLabel('Limit'), '400');
    await tester.tapText('Save budget');

    expect(backend.sentTo('POST /api/v1/money/budgets').single.body, {
      'sectionId': backend.sections.firstWhere(
        (s) => s['type'] == 'goals_phases',
      )['id'],
      'name': 'Monthly budget',
      'cadence': 'MONTHLY',
      'limits': [
        {'categoryId': groceries, 'limitCents': 40000},
      ],
    });
    expect(find.text('Budget saved'), findsOneWidget);
    expect(find.text('Change budget'), findsOneWidget);

    await tester.tapText('Change budget');
    await tester.tapText('Add a limit');
    await tester.tap(find.text('Category').last);
    await tester.settle();
    await tester.tap(find.text('Everything else').last);
    await tester.settle();
    await tester.enterText(find.bySemanticsLabel('Limit').last, '150.25');
    await tester.pump();
    expect(find.text(r'Total $550 a month'), findsOneWidget);
    await tester.tapText('Save budget');

    expect(
      backend.sentTo('PUT /api/v1/money/budgets/$budgetId/limits').single.body,
      {
        'limits': [
          {'categoryId': groceries, 'limitCents': 40000},
          {'limitCents': 15025},
        ],
      },
    );
  });

  test('amounts are read as typed, in cents', () {
    expect(moneyCents('18.40'), 1840);
    expect(moneyCents(r'$1,200'), 120000);
    expect(moneyCents('0.1'), 10);
    expect(moneyCents('0'), isNull);
    expect(moneyCents('12.345'), isNull);
    expect(moneyCents('abc'), isNull);
    expect(moneyExact(-1840), '\u2212\$18.40');
  });

  testWidgets('connecting a bank finishes the consent and brings records '
      '(FR-MON-17)', (tester) async {
    final backend = await openSettings(tester);
    var connected = false;
    const feedId = '6c1f0a52-0000-4000-8000-000000000050';
    Map<String, Object?> feeds() => {
      'available': true,
      'feeds': [
        if (connected)
          {
            'id': feedId,
            'status': 'ACTIVE',
            'consentEndsOn': null,
            'lastSyncedAt': '2026-12-14T22:30:00Z',
            'accounts': [
              {'accountId': wallet, 'name': 'Sandbox everyday'},
            ],
          },
      ],
    };
    final handlers = backend.handlers;
    handlers['POST /api/v1/money/feeds/sync'] = (_) =>
        FakeBackend.json(200, feeds());
    handlers['POST /api/v1/money/feeds/connect'] = (_) =>
        FakeBackend.json(200, {
          'id': feedId,
          'url': 'relentless://money/feeds/done?state=made-up-state&code=ok',
        });
    handlers['POST /api/v1/money/feeds/complete'] = (_) {
      connected = true;
      return FakeBackend.json(200, feeds());
    };
    handlers['DELETE /api/v1/money/feeds/$feedId'] = (_) {
      connected = false;
      return FakeBackend.json(200, feeds());
    };
    await tester.tapText('Track money');
    await scrollTo(tester, 'Open Money');
    await tester.tapText('Open Money');
    expect(
      backend
          .sentTo('POST /api/v1/money/feeds/sync')
          .first
          .options
          .queryParameters,
      containsPair('ifDue', true),
    );

    await scrollTo(tester, 'Connect your bank');
    await tester.tapText('Connect your bank');
    expect(backend.sentTo('POST /api/v1/money/feeds/complete').single.body, {
      'state': 'made-up-state',
      'code': 'ok',
    });
    expect(find.text('Bank connected. Records are on their way.'), findsOne);
    await scrollTo(tester, 'Sandbox everyday');
    expect(find.text('Sandbox everyday'), findsOneWidget);

    await tester.tap(find.byTooltip('Disconnect'));
    await tester.settle();
    await tester.tapText('Keep records');
    expect(
      backend
          .sentTo('DELETE /api/v1/money/feeds/$feedId')
          .single
          .options
          .queryParameters,
      containsPair('keepRecords', true),
    );
    expect(find.text('Sandbox everyday'), findsNothing);
  });
}
