import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show Scrollable;
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/money/money_data.dart';
import 'package:relentless/features/money/money_screen.dart';
import 'package:relentless/features/settings/settings_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Money on the phone (SPEC §4.25, FR-MON-01, FR-MON-12), with made-up
/// figures.
void main() {
  final today = clockProvider.overrideWithValue(() => DateTime(2026, 12, 15));
  const wallet = '6c1f0a52-0000-4000-8000-000000000001';
  const groceries = '6c1f0a52-0000-4000-8000-000000000002';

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
    handlers['POST /api/v1/money/transactions'] = (request) {
      final body = request.body! as Map<String, Object?>;
      records.insert(0, {...body, 'id': 'new', 'source': 'TYPED'});
      return FakeBackend.json(201, records.first);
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
    await tester.tapText('Settings');
    expect(find.byType(SettingsScreen), findsOneWidget);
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

  test('amounts are read as typed, in cents', () {
    expect(moneyCents('18.40'), 1840);
    expect(moneyCents(r'$1,200'), 120000);
    expect(moneyCents('0.1'), 10);
    expect(moneyCents('0'), isNull);
    expect(moneyCents('12.345'), isNull);
    expect(moneyCents('abc'), isNull);
    expect(moneyExact(-1840), '\u2212\$18.40');
  });
}
