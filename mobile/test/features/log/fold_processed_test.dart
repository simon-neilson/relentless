import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/log/conversation.dart';
import 'package:relentless/features/log/log_chat.dart';

/// How the Log chat folds a message and what came of it into one processed
/// message (§7.4 Log).
void main() {
  Entry food(String id, num kcal) => Entry.fromJson({
    'id': id,
    'kind': 'FOOD',
    'description': id,
    'food': {'kcal': kcal},
  });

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

  test('every change undone means the message is undone', () {
    final shown = foldProcessed([
      const PersonSaid(0, '1 latte'),
      card(1, [food('latte', 150)]).copyWith(undone: true),
    ]);

    final processed = shown.single as ProcessedEntry;
    expect(processed.undone, isTrue);
    expect(processed.entries, isEmpty);
    expect(processed.changesets, isEmpty);
  });
}
