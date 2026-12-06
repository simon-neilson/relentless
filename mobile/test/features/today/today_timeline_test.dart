import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/log/entry_view.dart';
import 'package:relentless/features/today/today_timeline.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

// Made-up figures.
Entry _day({num? kcal, int? steps}) => Entry(
  assumptions: const [],
  deleted: false,
  excluded: false,
  id: 'day',
  kind: EntryKind.activity,
  description: 'Daily activity',
  provenance: EntryProvenance.precise,
  source: EntrySource.chat,
  activity: EntryActivity(activeKcal: kcal, steps: steps),
);

Widget _app(Entry entry) => ProviderScope(
  child: MaterialApp(
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    home: Scaffold(
      body: SingleChildScrollView(
        child: TodayTimeline(
          entries: AsyncData(DayView(autoClosed: false, entries: [entry])),
          date: '2026-01-02',
        ),
      ),
    ),
  ),
);

void main() {
  group('an activity with no burn', () {
    testWidgets('shows its steps on Today, not a zero burn', (tester) async {
      await tester.pumpWidget(_app(_day(kcal: 0.3, steps: 4321)));
      expect(find.textContaining('0 kcal'), findsNothing);
      expect(find.textContaining('4,321'), findsOneWidget);
    });

    testWidgets('a real burn still shows on Today', (tester) async {
      await tester.pumpWidget(_app(_day(kcal: 210, steps: 4321)));
      expect(find.textContaining('210'), findsOneWidget);
    });

    test('shows its steps in the log', () {
      final l10n = AppLocalizationsEn();
      expect(entryAmount(l10n, _day(kcal: 0, steps: 4321)), contains('4,321'));
      expect(entryAmount(l10n, _day(kcal: 0)), isEmpty);
      expect(entryAmount(l10n, _day(kcal: 210)), contains('210'));
    });
  });
}
