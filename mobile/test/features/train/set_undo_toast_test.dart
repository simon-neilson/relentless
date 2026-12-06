import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/features/train/set_edit_sheet.dart';

/// The Undo toast after a set is changed goes on its own (FR-HIST-02): a
/// toast with an action otherwise stays until dismissed, over the screen's
/// buttons and onto every screen after it.
void main() {
  testWidgets('the set undo toast goes away by itself', (tester) async {
    late BuildContext context;
    await tester.pumpWidget(
      MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Scaffold(
          body: Builder(
            builder: (c) {
              context = c;
              return const SizedBox.expand();
            },
          ),
        ),
      ),
    );
    final l10n = AppLocalizations.of(context);
    showSetUndo(
      ScaffoldMessenger.of(context),
      l10n,
      SetChanged(
        const WorkoutView(
          beatPrevious: false,
          exercises: [],
          prompts: [],
          setsDone: 0,
          setsPlanned: 0,
        ),
        'changed',
        () async {},
      ),
      onUndone: () {},
    );
    await tester.pumpAndSettle();
    expect(find.text('changed'), findsOneWidget);

    await tester.pump(const Duration(seconds: 5));
    await tester.pumpAndSettle();
    expect(find.text('changed'), findsNothing);
  });
}
