import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/ui/slow_load_note.dart';

void main() {
  testWidgets('says nothing for a quick load, then what is happening', (
    tester,
  ) async {
    await tester.pumpWidget(
      const MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Scaffold(body: SlowLoadNote()),
      ),
    );
    expect(find.textContaining('Waking up'), findsNothing);

    await tester.pump(const Duration(seconds: 2));
    await tester.pump(const Duration(milliseconds: 300));
    expect(find.textContaining('Waking up the server'), findsOneWidget);

    await tester.pump(const Duration(seconds: 6));
    await tester.pump(const Duration(milliseconds: 300));
    expect(find.textContaining('Still loading your day'), findsOneWidget);
  });
}
