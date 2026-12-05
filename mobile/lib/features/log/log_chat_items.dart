/// What the Log chat shows (§7.4 Log): its items, and the fold that turns a
/// message and what came of it into one [ProcessedEntry].
library;

import 'dart:typed_data';

import '../../api/generated/relentless_api.dart';
import 'conversation.dart';
import 'log_queue.dart';

/// One thing in the chat, oldest first. [key] is stable, so a card keeps its
/// state as the list grows.
sealed class ChatItem {
  const ChatItem(this.key);

  final int key;
}

/// What the person typed, said or answered. [failed] is why it didn't reach
/// the coach or got no reply, if so: an error, or a [NoReply].
final class PersonSaid extends ChatItem {
  const PersonSaid(
    super.key,
    this.text, {
    this.failed,
    this.answer = false,
    this.conversationId,
    this.canRetry = true,
    this.queuedId,
  });

  final String text;
  final Object? failed;

  /// Kept on the phone, waiting to be sent (NFR-UX-06): its id in the
  /// [LogQueue]. Waiting isn't failing, so it's never [failed] too.
  final String? queuedId;

  /// An answer to the coach's question, in words, rather than a new message.
  final bool answer;

  /// The conversation it went to, so a failed one can be removed for good.
  final String? conversationId;

  /// Whether it can be sent again: not a photo's words, once the photo's gone.
  final bool canRetry;
}

/// Why a message failed: its turn ended with no reply, and nothing from it
/// was saved. [text] is what the coach said instead, if anything.
final class NoReply {
  const NoReply([this.text]);

  final String? text;
}

final class CoachSaid extends ChatItem {
  const CoachSaid(super.key, this.text);

  final String text;
}

/// Something saved, shown as a confirmation card with Undo (FR-NLI-06).
/// One the coach saved for a message is folded into that message's
/// [ProcessedEntry]; one logged with a tap ([byTap]) stands on its own.
final class AppliedCard extends ChatItem {
  const AppliedCard(
    super.key,
    this.applied, {
    this.undone = false,
    this.byTap = false,
  });

  final CoachApplied applied;
  final bool undone;

  /// Logged without the coach, such as a favourite (FR-FOOD-09).
  final bool byTap;

  /// Nothing it saved is left: it was undone, or every entry on it has been
  /// deleted since. The chat stops showing it (§7.4 Log); Undo on the
  /// delete's toast brings it back.
  bool get gone =>
      _foldedKinds.contains(applied.kind) &&
      (undone ||
          (applied.entries.isNotEmpty &&
              applied.entries.every((entry) => entry.deleted == true)));

  AppliedCard copyWith({CoachApplied? applied, bool? undone}) => AppliedCard(
    key,
    applied ?? this.applied,
    undone: undone ?? this.undone,
    byTap: byTap,
  );
}

/// A question or a confirmation. Only the [open] one can be answered.
final class QuestionAsked extends ChatItem {
  const QuestionAsked(super.key, this.question, {this.open = true});

  final CoachQuestion question;
  final bool open;
}

/// Photos sent to the coach, with what was said about them (FR-FOOD-04).
final class PhotosSent extends ChatItem {
  const PhotosSent(
    super.key,
    this.photos, {
    this.text,
    this.failed,
    this.queuedId,
  });

  final List<Uint8List> photos;
  final String? text;
  final Object? failed;

  /// Kept on the phone, waiting to be sent: its id in the [LogQueue].
  final String? queuedId;
}

/// A favourite tapped with no connection, waiting to be logged (NFR-UX-06).
final class FavouriteQueued extends ChatItem {
  const FavouriteQueued(super.key, this.queuedId, this.summary);

  final String queuedId;

  /// What it'll say once logged, like "Logged Flat white".
  final String summary;
}

/// A draft the coach proposed, to review before saving (FR-FOOD-04,
/// FR-BACK-03).
final class DraftProposed extends ChatItem {
  const DraftProposed(super.key, this.draftId, this.summary);

  final String draftId;
  final String summary;
}

/// A prompt to seek medical care, for a warning sign in what the person wrote
/// (FR-COACH-09). It follows their words, and stays in the chat whatever
/// becomes of the entries saved from them.
final class CareAlert extends ChatItem {
  const CareAlert(super.key, this.alert);

  final MedicalAlert alert;
}

/// What the person said, processed: their words, marked up with what was
/// saved from them, and the coach's explanation folded inside (§7.4 Log).
/// Built for showing by [foldProcessed]; the chat's own items stay as they
/// are, so a streamed reply or an undo still finds its item.
final class ProcessedEntry extends ChatItem {
  ProcessedEntry(
    this.said, {
    required this.outcomes,
    required this.notes,
    this.answered = const [],
  }) : super(said.key);

  /// A [PersonSaid] or a [PhotosSent].
  final ChatItem said;

  /// What was saved or drafted from it: [AppliedCard]s and [DraftProposed]s.
  final List<ChatItem> outcomes;

  /// The coach's explanation, in its own words.
  final List<String> notes;

  /// The coach's questions on the way, with the person's answers.
  final List<({String question, String answer})> answered;

  /// The words the person sent, if any.
  String? get text => switch (said) {
    PersonSaid(:final text) => text,
    PhotosSent(:final text) => text,
    _ => null,
  };

  /// The entries saved from it, as they are now: each once, as last saved,
  /// so an entry logged then changed in the same turn counts once.
  List<Entry> get entries => {
    for (final outcome in outcomes)
      if (outcome case AppliedCard(:final applied, undone: false))
        for (final (index, entry) in applied.entries.indexed)
          entry.id ?? '${outcome.key}-$index': entry,
  }.values.toList();

  /// Every change saved from it was undone.
  bool get undone =>
      outcomes.every((outcome) => outcome is AppliedCard && outcome.undone);

  /// Nothing from it is left: everything it saved was undone or deleted, and
  /// it proposed no draft. The chat stops showing it, so totals and the chat
  /// agree (§7.4 Log); Undo on the delete's toast brings it back.
  bool get gone {
    if (outcomes.any((outcome) => outcome is DraftProposed)) return false;
    if (undone) return true;
    final saved = entries;
    return saved.isNotEmpty && saved.every((entry) => entry.deleted == true);
  }

  /// The changes saved from it that can still be undone.
  List<String> get changesets => [
    for (final outcome in outcomes)
      if (outcome case AppliedCard(:final applied, undone: false)
          when applied.changesetId != null)
        applied.changesetId!,
  ];
}

/// What a message changed in entries logged before it (FR-FOOD-10), such as
/// "Updated potato chips 80 g → 100 g (+108 kcal)", and those entries' ids.
/// An entry logged by the same message and then changed counts as logged,
/// so its card shows its macros instead.
({List<String> lines, Set<String> ids}) updateSummaries(
  List<ChatItem> outcomes,
) {
  final logged = <String>{
    for (final outcome in outcomes)
      if (outcome case AppliedCard(:final applied, undone: false)
          when applied.kind == 'entries_logged')
        for (final entry in applied.entries) ?entry.id,
  };
  final lines = <String>[];
  final ids = <String>{};
  for (final outcome in outcomes) {
    if (outcome case AppliedCard(:final applied, undone: false)
        when applied.kind == 'entries_changed') {
      final earlier = [
        for (final entry in applied.entries)
          if (entry.id != null && !logged.contains(entry.id)) entry.id!,
      ];
      if (earlier.isEmpty) continue;
      lines.add(applied.summary);
      ids.addAll(earlier);
    }
  }
  return (lines: lines, ids: ids);
}

/// The coach's applied kinds that save entries from what the person said.
const _foldedKinds = {'entries_logged', 'entries_changed'};

/// The chat as it's shown (§7.4 Log): each message that saved or drafted
/// something becomes one [ProcessedEntry], holding that message, what was
/// saved, the coach's reply, and any question answered on the way, so the
/// chat isn't the same thing three times. Errors, notices and anything
/// logged with a tap stay as they are. While a question is still open, the
/// coach's words stay in the chat with it, since they're part of the
/// question.
List<ChatItem> foldProcessed(List<ChatItem> items) {
  final shown = <ChatItem>[];
  var index = 0;
  while (index < items.length) {
    final said = items[index++];
    if (!_starts(said)) {
      if (!_gone(said)) shown.add(said);
      continue;
    }
    // What came of it: everything up to the next message.
    final reply = <ChatItem>[];
    while (index < items.length && !_starts(items[index])) {
      reply.add(items[index++]);
    }
    shown.addAll(_processed(said, reply));
  }
  return shown;
}

/// A message from the person, which what follows it came of.
bool _starts(ChatItem item) =>
    (item is PersonSaid && !item.answer) || item is PhotosSent;

/// Saved or drafted from what the person said, so it folds into the message.
bool _folds(ChatItem item) => switch (item) {
  AppliedCard(:final applied, byTap: false) => _foldedKinds.contains(
    applied.kind,
  ),
  DraftProposed() => true,
  _ => false,
};

/// A card whose entries were all undone or deleted.
bool _gone(ChatItem item) => item is AppliedCard && item.gone;

/// A message and what came of it ([reply]), as shown: one [ProcessedEntry]
/// if it saved or drafted something, followed by what doesn't fold in.
List<ChatItem> _processed(ChatItem said, List<ChatItem> reply) {
  final outcomes = reply.where(_folds).toList();
  if (outcomes.isEmpty) {
    return [said, ...reply.where((item) => !_gone(item))];
  }
  final asking = reply.any((item) => item is QuestionAsked && item.open);
  final inside = <ChatItem>{...outcomes};
  final answered = <({String question, String answer})>[];
  if (!asking) {
    answered.addAll(_answered(reply, inside));
    inside.addAll(reply.whereType<CoachSaid>());
  }
  final processed = ProcessedEntry(
    said,
    outcomes: outcomes,
    answered: answered,
    notes: [
      for (final item in reply)
        if (item case CoachSaid(:final text)
            when text.isNotEmpty && inside.contains(item))
          text,
    ],
  );
  return [
    // Deleted or undone, the message goes with what it saved.
    if (!processed.gone) processed,
    ...reply.where((item) => !inside.contains(item) && !_gone(item)),
  ];
}

/// The questions in [reply] that were answered, each with the answer that
/// followed it. Both fold in, so they're added to [inside].
List<({String question, String answer})> _answered(
  List<ChatItem> reply,
  Set<ChatItem> inside,
) {
  final answered = <({String question, String answer})>[];
  for (final (at, item) in reply.indexed) {
    if (item is! QuestionAsked) continue;
    final answer = reply
        .skip(at + 1)
        .whereType<PersonSaid>()
        .where((said) => said.answer && said.failed == null)
        .firstOrNull;
    if (answer == null) continue;
    answered.add((question: item.question.prompt, answer: answer.text));
    inside.addAll([item, answer]);
  }
  return answered;
}

enum NoticeKind {
  handoff,
  error,
  backfill,

  /// A question for the coach, said in Log; [Notice.text] is the question
  /// (FR-NLI-10).
  askCoach,
}

/// A line from the app rather than the coach, such as an error.
final class Notice extends ChatItem {
  const Notice(super.key, this.kind, {this.text});

  final NoticeKind kind;
  final String? text;
}
