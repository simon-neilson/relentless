import 'package:flutter_localizations/flutter_localizations.dart'
    show GlobalWidgetsLocalizations;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/ai/simulated_ai_banner.dart';
import 'package:relentless/l10n/app_localizations.dart';

// Every environment but production simulates Claude, and says so on every
// screen (TEST-STRATEGY §4.2).
void main() {
  Widget app({required bool simulated}) => ProviderScope(
    child: MaterialApp(
      localizationsDelegates: const [
        AppLocalizations.delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ],
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(context)
            .copyWith(padding: const EdgeInsets.only(top: 24)),
        child: SimulatedAiBanner(simulated: simulated, child: child!),
      ),
      home: Builder(
        builder: (context) => Text(
          'top inset ${MediaQuery.paddingOf(context).top}',
          textDirection: TextDirection.ltr,
        ),
      ),
    ),
  );

  testWidgets('shows a strip above the screen when Claude is simulated', (
    tester,
  ) async {
    await tester.pumpWidget(app(simulated: true));

    expect(find.textContaining('Simulated AI'), findsOneWidget);
    // The strip takes the status bar's space, so the screen doesn't pad twice.
    expect(find.text('top inset 0.0'), findsOneWidget);
    expect(
      tester.getRect(find.textContaining('Simulated AI')).top,
      greaterThanOrEqualTo(24),
    );
  });

  testWidgets('shows nothing when Claude is real', (tester) async {
    await tester.pumpWidget(app(simulated: false));

    expect(find.textContaining('Simulated AI'), findsNothing);
    expect(find.text('top inset 24.0'), findsOneWidget);
  });
}
