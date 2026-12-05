import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/log/conversation.dart';
import 'package:relentless/features/log/log_chat.dart';

/// How the Log chat folds a message and what came of it into one processed
/// message (§7.4 Log).
void main() {
  Entry food(String id, num kcal) => Entry.fromJson(
    apiJson(
      'Entry',
      apiJson('Entry', {
        'id': id,
        'kind': 'FOOD',
        'description': id,
        'food': {'kcal': kcal},
      }),
    ),
  );

  AppliedCard card(
    int key,
    List<Entry> entries, {
    String kind = 'entries_logged',
    bool byTap = false,
  }) => AppliedCard(
    key,
    CoachApplied(
      kind: kind,
      summary: 'Saved',
      changesetId: 'c$key',
      entries: entries,
    ),
    byTap: byTap,
  );

  QuestionAsked question(int key, {bool open = true}) => QuestionAsked(
    key,
    CoachQuestion(
      toolUseId: 't$key',
      type: QuestionType.singleChoice,
      prompt: 'What size?',
    ),
    open: open,
  );

  test('a message, its card and the reply become one processed message', () {
    final shown = foldProcessed([
      const PersonSaid(0, '1 latte'),
      card(1, [food('latte', 150)]),
      const CoachSaid(2, 'I logged a latte.'),
    ]);

    final processed = shown.single as ProcessedEntry;
    expect(processed.key, 0);
    expect(processed.text, '1 latte');
    expect(processed.notes, ['I logged a latte.']);
    expect(processed.entries.single.id, 'latte');
    expect(processed.changesets, ['c1']);
  });

  test('a message that saved nothing stays as it is', () {
    final items = [
      const PersonSaid(0, 'how am I going?'),
      const CoachSaid(1, 'Well.'),
    ];

    expect(foldProcessed(items), items);
  });

  test('while a question is open, the coach\'s words stay with it', () {
    final shown = foldProcessed([
      const PersonSaid(0, 'a muffin and a latte'),
      card(1, [food('muffin', 380)]),
      const CoachSaid(2, 'Logged the muffin. What size was the latte?'),
      question(3),
    ]);

    expect(shown, hasLength(3));
    expect((shown[0] as ProcessedEntry).notes, isEmpty);
    expect(shown[1], isA<CoachSaid>());
    expect(shown[2], isA<QuestionAsked>());
  });

  test('an answered question and its answer fold into the message', () {
    final shown = foldProcessed([
      const PersonSaid(0, 'a latte'),
      question(1, open: false),
      const PersonSaid(2, 'Large', answer: true),
      card(3, [food('latte', 180)]),
      const CoachSaid(4, 'Large latte logged.'),
    ]);

    final processed = shown.single as ProcessedEntry;
    expect(processed.answered.single, (
      question: 'What size?',
      answer: 'Large',
    ));
    expect(processed.notes, ['Large latte logged.']);
  });

  test('something logged with a tap stands on its own', () {
    final tapped = card(2, [food('banana', 105)], byTap: true);
    final shown = foldProcessed([
      const PersonSaid(0, 'hello'),
      const CoachSaid(1, 'Hi.'),
      tapped,
    ]);

    expect(shown.last, tapped);
    expect(shown.whereType<ProcessedEntry>(), isEmpty);
  });

  test('an entry logged then changed in one turn counts once', () {
    final shown = foldProcessed([
      const PersonSaid(0, 'a latte, no, a large one'),
      card(1, [food('latte', 150)]),
      card(2, [food('latte', 180)], kind: 'entries_changed'),
    ]);

    final processed = shown.single as ProcessedEntry;
    expect(processed.entries.single.food?.kcal, 180);
  });

  test('every change undone means the message is undone, and goes', () {
    final undone = ProcessedEntry(
      const PersonSaid(0, '1 latte'),
      outcomes: [
        card(1, [food('latte', 150)]).copyWith(undone: true),
      ],
      notes: const [],
    );
    expect(undone.undone, isTrue);
    expect(undone.gone, isTrue);
    expect(undone.entries, isEmpty);
    expect(undone.changesets, isEmpty);

    final shown = foldProcessed([
      const PersonSaid(0, '1 latte'),
      card(1, [food('latte', 150)]).copyWith(undone: true),
      const CoachSaid(2, 'I logged a latte.'),
    ]);
    expect(shown, isEmpty);
  });

  Entry deleted(Entry entry) =>
      Entry.fromJson(apiJson('Entry', {...entry.toJson(), 'deleted': true}));

  test('a message whose entries were all deleted goes from the chat', () {
    final shown = foldProcessed([
      const PersonSaid(0, '1 latte'),
      card(1, [deleted(food('latte', 150))]),
      const CoachSaid(2, 'I logged a latte.'),
      const PersonSaid(3, 'weight 100'),
      card(4, [food('weight', 0)]),
    ]);

    expect(shown.single.key, 3);
  });

  test('a message with some entries left stays, with only those', () {
    final shown = foldProcessed([
      const PersonSaid(0, 'a latte and a banana'),
      card(1, [deleted(food('latte', 150)), food('banana', 105)]),
    ]);

    final processed = shown.single as ProcessedEntry;
    expect(processed.gone, isFalse);
    expect(
      processed.entries.where((entry) => entry.deleted != true).single.id,
      'banana',
    );
  });

  test('something logged with a tap and deleted since goes too', () {
    final shown = foldProcessed([
      const PersonSaid(0, 'hello'),
      const CoachSaid(1, 'Hi.'),
      card(2, [deleted(food('banana', 105))], byTap: true),
    ]);

    expect(shown.whereType<AppliedCard>(), isEmpty);
  });

  test('a message that proposed a draft stays, whatever was deleted', () {
    final shown = foldProcessed([
      const PersonSaid(0, 'lunch'),
      card(1, [deleted(food('latte', 150))]),
      const DraftProposed(2, 'd1', 'Lunch'),
    ]);

    expect(shown.single, isA<ProcessedEntry>());
  });

  group('an update to an entry logged earlier (FR-FOOD-10)', () {
    AppliedCard changed(int key, List<Entry> entries, String summary) =>
        AppliedCard(
          key,
          CoachApplied(
            kind: 'entries_changed',
            summary: summary,
            changesetId: 'c$key',
            entries: entries,
          ),
        );

    test('says what changed', () {
      final updated = updateSummaries([
        changed(1, [
          food('chips', 538),
        ], 'Updated potato chips 80 g → 100 g (+108 kcal)'),
      ]);

      expect(updated.lines, ['Updated potato chips 80 g → 100 g (+108 kcal)']);
      expect(updated.ids, {'chips'});
    });

    test('an entry logged and changed by the same message is just logged', () {
      final updated = updateSummaries([
        card(1, [food('latte', 150)]),
        changed(2, [food('latte', 180)], 'Updated latte 150 → 180 kcal'),
      ]);

      expect(updated.lines, isEmpty);
    });

    test('an undone update says nothing', () {
      final updated = updateSummaries([
        AppliedCard(
          1,
          CoachApplied(
            kind: 'entries_changed',
            summary: 'Updated chips',
            entries: [food('chips', 538)],
          ),
          undone: true,
        ),
      ]);

      expect(updated.lines, isEmpty);
    });
  });
}
