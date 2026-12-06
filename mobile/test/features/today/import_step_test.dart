import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/setup/lifts_in_menu.dart';
import 'package:relentless/features/today/getting_started_card.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

/// Getting started's Bring in your past workouts (FR-ACC-11, D81).
void main() {
  final l10n = AppLocalizationsEn();

  List<String> titles({required bool lifts, bool opened = false}) => [
    for (final step in gettingStartedSteps(
      l10n,
      connected: false,
      sections: const [],
      logged: false,
      lifts: lifts,
      importOpened: opened,
    ))
      if (!step.done) step.title,
  ];

  test('only while something in the menu records weight and reps', () {
    expect(
      titles(lifts: false),
      isNot(contains('Bring in your past workouts')),
    );
    expect(titles(lifts: true), contains('Bring in your past workouts'));
  });

  test('done once it has been opened, with or without an import', () {
    expect(
      titles(lifts: true, opened: true),
      isNot(contains('Bring in your past workouts')),
    );
  });

  test('a type lifts when its sets record both weight and reps', () {
    expect(recordsWeightAndReps(['WEIGHT', 'reps']), isTrue);
    expect(recordsWeightAndReps(['reps']), isFalse);
    expect(recordsWeightAndReps(['distance', 'time']), isFalse);
    expect(recordsWeightAndReps([]), isFalse);
  });
}
