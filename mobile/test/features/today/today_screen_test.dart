import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/log/day_data.dart';
import 'package:relentless/features/today/today_screen.dart';
import 'package:relentless/features/stats/show_working.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Today (FR-TRD-01), laid out like the design canvas, with made-up figures.
void main() {
  final monday = DateTime(2026, 6, 15, 10);

  Future<FakeBackend> pumpToday(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    return backend;
  }

  testWidgets('reloads when an entry is logged anywhere in the app', (
    tester,
  ) async {
    final backend = await pumpToday(tester);
    const stats = 'GET /api/v1/stats/days/2026-06-15';
    const day = 'GET /api/v1/days/2026-06-15';
    final statsBefore = backend.sentTo(stats).length;
    final dayBefore = backend.sentTo(day).length;
    expect(statsBefore, greaterThan(0));

    ProviderScope.containerOf(tester.element(find.byType(TodayScreen)))
        .read(entriesChangedProvider.notifier)
        .changed();
    await tester.settle();

    expect(backend.sentTo(stats).length, greaterThan(statsBefore));
    expect(backend.sentTo(day).length, greaterThan(dayBefore));
  });

  testWidgets('shows energy in, active burn, Estimated BMR and the balance', (
    tester,
  ) async {
    await pumpToday(tester);

    expect(find.text('TODAY'), findsOneWidget);
    expect(find.text('15 June'), findsOneWidget);
    expect(find.text('−1,052'), findsOneWidget);
    expect(find.text('kcal so far'), findsOneWidget);
    expect(find.text('1,954 kcal', findRichText: true), findsOneWidget);
    expect(find.text('1,155 kcal', findRichText: true), findsOneWidget);
    expect(find.text('1,851 kcal', findRichText: true), findsOneWidget);
    expect(find.text('14-day average: −780 kcal a day'), findsOneWidget);
  });

  testWidgets('shows macros against targets, measurements and the timeline', (
    tester,
  ) async {
    await pumpToday(tester);

    expect(find.text('190 g of 160 g', findRichText: true), findsOneWidget);
    expect(find.text('114 g'), findsOneWidget);
    expect(find.text('84.4 kg', findRichText: true), findsOneWidget);
    expect(find.text('trend 84.6'), findsOneWidget);
    expect(find.text('11,000'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Kangaroo fillet, sweet potato mash'),
      120,
    );
    expect(find.text('Estimated'), findsOneWidget);
    expect(find.text('−455 kcal'), findsOneWidget);
  });

  testWidgets('Estimated BMR shows its working', (tester) async {
    await pumpToday(tester);

    await tester.tap(find.text('Est. BMR'));
    await tester.settle();

    expect(find.byType(WorkingPanel), findsOneWidget);
    expect(find.text('SHOW THE WORKING'), findsOneWidget);
    expect(
      find.textContaining('Leaning on your starting estimate'),
      findsOneWidget,
    );
    expect(find.textContaining('B_raw = 0.34 × 1,030'), findsOneWidget);
  });

  testWidgets('the arrows change day, but not past today', (tester) async {
    await pumpToday(tester);
    await tester.pumpApp(
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();

    await tester.tap(find.bySemanticsLabel('Next day'));
    await tester.settle();
    expect(find.text('15 June'), findsOneWidget);

    await tester.tap(find.bySemanticsLabel('Previous day'));
    await tester.settle();
    expect(find.text('14 June'), findsOneWidget);
    expect(find.text('SUNDAY'), findsOneWidget);
  });

  testWidgets('before the cut-off hour it is still yesterday', (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(
      overrides: [
        clockProvider.overrideWithValue(() => DateTime(2026, 6, 16, 1, 30)),
      ],
    );
    await tester.skipSplash();

    expect(find.text('15 June'), findsOneWidget);
  });
}
