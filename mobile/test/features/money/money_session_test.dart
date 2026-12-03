import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/money/money_screen.dart';
import 'package:relentless/features/setup/setup_kinds_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Money as a session category (FR-MON-01, FR-MON-13), with made-up figures.
void main() {
  final today = clockProvider.overrideWithValue(() => DateTime(2026, 12, 15));

  /// The Money category the server adds when Money is turned on. Found by
  /// its panel, never its name.
  const moneyCategory = <String, Object?>{
    'id': 'cat-finance',
    'key': 'finance',
    'name': 'Money',
    'icon': 'wallet',
    'burnsEnergy': false,
    'exercise': false,
    'panel': 'money',
    'archived': false,
    'metrics': <Object?>[],
    'types': [
      {
        'id': 'type-money-checkin',
        'key': 'money_checkin',
        'name': 'Money check-in',
        'icon': 'wallet',
        'setRecords': <Object?>[],
        'archived': false,
        'metrics': <Object?>[],
      },
    ],
  };

  /// Serves Money, off until it's turned on, when its category arrives.
  FakeBackend moneyBackend({bool on = false, bool profileComplete = true}) {
    final backend = FakeBackend(profileComplete: profileComplete);
    var enabled = on;
    Map<String, Object?> catalog() {
      final starter = FakeBackend.starterSessionCatalog();
      return {
        ...starter,
        'categories': [
          ...(starter['categories']! as List),
          if (enabled) moneyCategory,
        ],
      };
    }

    final handlers = backend.handlers;
    handlers['GET /api/v1/session-categories'] = (_) =>
        FakeBackend.json(200, catalog());
    handlers['PUT /api/v1/session-categories/menu'] = (request) {
      backend.menu = FakeBackend.arrangedMenu(
        (request.body! as Map)['categories'] as List,
        catalog(),
      );
      return FakeBackend.json(200, backend.menu);
    };
    handlers['GET /api/v1/money/settings'] = (_) =>
        FakeBackend.json(200, {'enabled': enabled, 'accountKinds': const []});
    handlers['PUT /api/v1/money/settings'] = (request) {
      enabled = (request.body! as Map)['enabled'] as bool;
      return FakeBackend.json(200, {'enabled': enabled});
    };
    handlers['GET /api/v1/money/summary'] = (_) => FakeBackend.json(200, {
      'from': '2026-12-01',
      'to': '2026-12-31',
      'spentCents': 64000,
      'inCents': 0,
      'toReview': 4,
      'judgedTo': '2026-12-15',
      'missing': const [],
      'byCategory': const [],
      'accounts': const [],
    });
    return backend;
  }

  testWidgets("What do you do? offers Money, and ticking it turns Money on "
      'and puts its category in the menu', (tester) async {
    tester.usePhoneScreen();
    final backend = moneyBackend(profileComplete: false)
      ..menu = {'categories': <Object?>[], 'arranged': false};
    await tester.pumpApp(
      backend: backend,
      profileComplete: false,
      overrides: [today],
    );
    await tester.skipSplash();
    await tester.tapText('Skip for now');
    expect(find.byType(SetupKindsScreen), findsOneWidget);

    await tester.tapText('Track money');
    await tester.tapText('Continue');

    expect(backend.sentTo('PUT /api/v1/money/settings').single.body, {
      'enabled': true,
    });
    expect(
      (backend.sentTo('PUT /api/v1/session-categories/menu').single.body!
          as Map)['categories'],
      [
        {'categoryId': 'cat-finance', 'mainTypeId': 'type-money-checkin'},
      ],
    );
  });

  testWidgets("the Money category's page shows the month above its sessions", (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = moneyBackend(on: true);
    backend.menu = FakeBackend.arrangedMenu(
      [
        {'categoryId': 'cat-finance'},
      ],
      {
        'categories': [moneyCategory],
      },
    );
    await tester.pumpApp(backend: backend, overrides: [today]);
    await tester.skipSplash();

    await tester.tap(find.bySemanticsLabel(RegExp('^Money, tab')));
    await tester.settle();

    expect(find.byType(MoneyPanel), findsOneWidget);
    expect(find.text(r'$640'), findsOneWidget);
    expect(find.text('4 records to review this month'), findsOneWidget);
    await tester.tapText('Open Money');
    expect(find.byType(MoneyScreen), findsOneWidget);
  });
}
