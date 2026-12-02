import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/coaching/briefing_digest.dart';

/// What Today shows of a briefing (SPEC §7.4 coach card), with made-up text.
void main() {
  test('never leads with the goals table, and keeps the parts as topics', () {
    final digest = BriefingDigest.of(
      '## 🎯 Goals\n\n'
      '| Goal | Now | Status |\n|---|---|---|\n'
      '| Target weight 80 kg | 84.2 kg {{stat:s1}} | 🔴 Behind |\n\n'
      'A session today keeps the **week on pace**.\n\n'
      "## 🍽️ Today's food\n\nProtein first.\n\n"
      '## 🏋️ Training\n\n{{chart:weight from=2026-06-01 to=2026-06-15}}\n',
    );
    expect(digest.headlineText, 'A session today keeps the week on pace.');
    expect(digest.topics, ['Goals', "Today's food", 'Training']);
  });

  test('the callout, the one thing to act on, wins over prose', () {
    final digest = BriefingDigest.of(
      'Yesterday went well.\n\n> 👉 **Walk 20 minutes** after lunch.\n',
    );
    expect(digest.headlineText, '👉 Walk 20 minutes after lunch.');
  });

  test('a bullet keeps its bold lead-in, and markers are left out', () {
    final digest = BriefingDigest.of(
      '## Today\n\n- **Protein:** 40 g {{stat:s2}} of 160 g so far\n- Sleep\n',
    );
    expect(digest.headlineText, 'Protein: 40 g of 160 g so far');
    expect(digest.topics, ['Today']);
  });

  test('a table alone, or nothing, has no lead line', () {
    expect(
      BriefingDigest.of('| Goal | Now |\n|---|---|\n| A | B |\n').headline,
      isNull,
    );
    expect(BriefingDigest.of(null).headline, isNull);
    expect(BriefingDigest.of('   ').topics, isEmpty);
  });

  test('topics stop at four', () {
    final digest = BriefingDigest.of(
      [for (var i = 1; i <= 6; i++) '## Part $i\n\nText.'].join('\n\n'),
    );
    expect(digest.topics, ['Part 1', 'Part 2', 'Part 3', 'Part 4']);
  });
}
