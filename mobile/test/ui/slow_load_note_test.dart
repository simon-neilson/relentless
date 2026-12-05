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

  Widget app(Widget body) => MaterialApp(
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    home: Scaffold(body: body),
  );

  testWidgets('a screen\'s spinner says it is waking the server when slow', (
    tester,
  ) async {
    await tester.pumpWidget(app(const LoadingCentre()));
    expect(find.byType(CircularProgressIndicator), findsOneWidget);
    expect(find.textContaining('Waking up'), findsNothing);

    await tester.pump(const Duration(seconds: 2));
    await tester.pump(const Duration(milliseconds: 300));
    expect(find.textContaining('Waking up the server'), findsOneWidget);
    // The note under the screen's spinner has no spinner of its own.
    expect(find.byType(CircularProgressIndicator), findsOneWidget);
  });

  testWidgets('a small box keeps just the spinner', (tester) async {
    await tester.pumpWidget(
      app(const Center(child: SizedBox(height: 80, child: LoadingCentre()))),
    );
    await tester.pump(const Duration(seconds: 9));
    expect(find.byType(CircularProgressIndicator), findsOneWidget);
    expect(find.textContaining('Waking up'), findsNothing);
    expect(find.textContaining('Still loading'), findsNothing);
  });
}
