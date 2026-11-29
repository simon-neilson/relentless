import 'dart:async';
import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../reminders/reminders.dart';
import 'conversation.dart';
import 'log_date.dart';
import 'log_features.dart';

/// One thing in the chat, oldest first. [key] is stable, so a card keeps its
/// state as the list grows.
sealed class ChatItem {
  const ChatItem(this.key);

  final int key;
}

/// What the person typed, said or answered. [failed] is why it didn't reach
/// the coach, if it didn't.
final class PersonSaid extends ChatItem {
  const PersonSaid(super.key, this.text, {this.failed});

  final String text;
  final Object? failed;
}

final class CoachSaid extends ChatItem {
  const CoachSaid(super.key, this.text);

  final String text;
}

/// The coach's short reaction to something just logged (FR-COACH-02), with
/// its figures cited like any coaching output.
final class CoachReacted extends ChatItem {
  const CoachReacted(super.key, this.output);

  final CoachOutput output;
}

/// Something saved, shown as a confirmation card with Undo (FR-NLI-06).
final class AppliedCard extends ChatItem {
  const AppliedCard(super.key, this.applied, {this.undone = false});

  final CoachApplied applied;
  final bool undone;

  AppliedCard copyWith({CoachApplied? applied, bool? undone}) =>
      AppliedCard(key, applied ?? this.applied, undone: undone ?? this.undone);
}

/// A question or a confirmation. Only the [open] one can be answered.
final class QuestionAsked extends ChatItem {
  const QuestionAsked(super.key, this.question, {this.open = true});

  final CoachQuestion question;
  final bool open;
}

/// Photos sent to the coach, with what was said about them (FR-FOOD-04).
final class PhotosSent extends ChatItem {
  const PhotosSent(super.key, this.photos, {this.text, this.failed});

  final List<Uint8List> photos;
  final String? text;
  final Object? failed;
}

/// A draft the coach proposed, to review before saving (FR-FOOD-04,
/// FR-BACK-03).
final class DraftProposed extends ChatItem {
  const DraftProposed(super.key, this.draftId, this.summary);

  final String draftId;
  final String summary;
}

enum NoticeKind { handoff, error, backfill }

/// A line from the app rather than the coach, such as an error.
final class Notice extends ChatItem {
  const Notice(super.key, this.kind, {this.text});

  final NoticeKind kind;
  final String? text;
}

/// What a conversation besides today's assistant chat is for.
enum SideTask { photo, backfill }

/// A photo or back-fill conversation going on inside the Log chat, until its
/// draft is proposed. Messages and answers go to it meanwhile.
class SideConversation {
  const SideConversation(this.task, this.id);

  final SideTask task;
  final String id;
}

class LogChatState {
  const LogChatState({
    this.conversationId,
    this.items = const [],
    this.loading = true,
    this.loadError,
    this.sending = false,
    this.side,
  });

  final String? conversationId;

  /// The photo or back-fill conversation going on, if any.
  final SideConversation? side;
  final List<ChatItem> items;
  final bool loading;

  /// Why today's conversation couldn't be opened.
  final Object? loadError;

  /// A message or answer is with the coach.
  final bool sending;

  /// The question waiting for an answer, if any.
  QuestionAsked? get openQuestion => items.reversed
      .whereType<QuestionAsked>()
      .where((item) => item.open)
      .firstOrNull;

  LogChatState copyWith({
    String? conversationId,
    List<ChatItem>? items,
    bool? loading,
    Object? loadError,
    bool? sending,
    SideConversation? side,
    bool endSide = false,
  }) => LogChatState(
    conversationId: conversationId ?? this.conversationId,
    items: items ?? this.items,
    loading: loading ?? this.loading,
    loadError: loadError,
    sending: sending ?? this.sending,
    side: endSide ? null : side ?? this.side,
  );
}

/// Something the screen acts on once: a toast or a screen to open.
sealed class LogSignal {
  const LogSignal();
}

/// A save: show the toast with Undo (FR-HIST-02).
final class Saved extends LogSignal {
  const Saved(this.applied, {this.undoSeconds});

  final CoachApplied applied;

  /// From the save itself, when it says; otherwise the `undo.seconds` setting.
  final int? undoSeconds;
}

final class OpenScreen extends LogSignal {
  const OpenScreen(this.navigation);

  final CoachNavigation navigation;
}

/// A draft was proposed: open its review (FR-FOOD-04, FR-BACK-03).
final class OpenDraft extends LogSignal {
  const OpenDraft(this.draftId);

  final String draftId;
}

/// Today's chat with the coach (§7.4 Log). It lives as long as the app, so
/// the chat is still there after switching tabs.
/// Whether turns stream ([LogFeatures.streaming]); tests turn it on.
final logStreamingProvider = Provider<bool>((_) => LogFeatures.streaming);

final logChatProvider = NotifierProvider<LogChatController, LogChatState>(
  LogChatController.new,
);

class LogChatController extends Notifier<LogChatState> {
  final _signals = StreamController<LogSignal>.broadcast();
  int _nextKey = 0;

  /// Toasts and screens to open, for the screen to act on.
  Stream<LogSignal> get signals => _signals.stream;

  ConversationApi get _api => ref.read(conversationApiProvider);

  @override
  LogChatState build() {
    ref.onDispose(_signals.close);
    Future.microtask(open);
    return const LogChatState();
  }

  /// Opens today's conversation and shows what's been said in it.
  Future<void> open() async {
    state = state.copyWith(loading: true);
    try {
      final conversation = await _api.open();
      final items = <ChatItem>[];
      for (final message in conversation.messages) {
        final text = message.text;
        if (text != null && text.isNotEmpty) {
          items.add(
            message.fromPerson
                ? PersonSaid(_nextKey++, text)
                : CoachSaid(_nextKey++, text),
          );
        }
        items.addAll(_itemsFor(message.events, live: false));
      }
      final pending = conversation.pendingQuestion;
      if (pending != null) {
        items.add(QuestionAsked(_nextKey++, pending));
      }
      state = LogChatState(
        conversationId: conversation.id,
        items: items,
        loading: false,
      );
    } on Object catch (error) {
      state = LogChatState(loading: false, loadError: error);
    }
  }

  /// Sends a message, with what's on screen (FR-NLI-04): by default the Log
  /// tab and the day being logged.
  Future<void> send(String text, {Map<String, Object?>? screen}) async {
    final trimmed = text.trim();
    final id = state.side?.id ?? state.conversationId;
    // The API refuses a second message while a turn is running.
    if (trimmed.isEmpty || id == null || state.sending) return;
    final said = PersonSaid(_nextKey++, trimmed);
    _closeQuestions();
    state = state.copyWith(items: [...state.items, said], sending: true);
    final shown =
        screen ?? {'screen': 'log', 'date': isoDate(ref.read(logDateProvider))};
    try {
      await _run(
        () => _api.send(id, trimmed, screen: shown),
        () => _api.streamSend(id, trimmed, screen: shown),
      );
    } on Object catch (error) {
      _replace(said, PersonSaid(said.key, trimmed, failed: error));
    } finally {
      state = state.copyWith(sending: false);
    }
    await _handOn();
  }

  /// Starts filling in past days (FR-BACK-03): a back-fill conversation that
  /// carries on in this chat, marked as such, until its draft is proposed.
  /// [input] is sent as its first message, when there is one.
  Future<void> startBackfill({String? input}) async {
    if (state.sending) return;
    state = state.copyWith(sending: true);
    try {
      final conversation = await _api.start('backfill', fresh: true);
      state = state.copyWith(
        side: SideConversation(SideTask.backfill, conversation.id),
        items: [...state.items, Notice(_nextKey++, NoticeKind.backfill)],
      );
    } on Object catch (error) {
      _add([Notice(_nextKey++, NoticeKind.error, text: null)]);
      state = state.copyWith(sending: false);
      Error.throwWithStackTrace(error, StackTrace.current);
    }
    state = state.copyWith(sending: false);
    if (input != null && input.trim().isNotEmpty) await send(input);
  }

  /// Leaves the photo or back-fill conversation; later messages go to the
  /// assistant again.
  void endSide() => state = state.copyWith(endSide: true);

  /// Sends photos of a meal or a label, with an optional description
  /// (FR-FOOD-04), in a new photo conversation that carries on in this chat
  /// until its draft is proposed.
  Future<void> sendPhotos(List<Uint8List> photos, {String? text}) async {
    if (photos.isEmpty || state.sending) return;
    final sent = PhotosSent(_nextKey++, photos, text: text);
    _closeQuestions();
    state = state.copyWith(items: [...state.items, sent], sending: true);
    try {
      final conversation = await _api.start('photo', fresh: true);
      state = state.copyWith(
        side: SideConversation(SideTask.photo, conversation.id),
      );
      final turn = await _api.sendPhotos(conversation.id, photos, text: text);
      _follow(turn);
      _add(_itemsFor(turn.events, live: true));
    } on Object catch (error) {
      _replace(sent, PhotosSent(sent.key, photos, text: text, failed: error));
      state = state.copyWith(endSide: true);
    } finally {
      state = state.copyWith(sending: false);
    }
  }

  /// Sends photos that didn't get through again.
  Future<void> retryPhotos(PhotosSent failed) async {
    state = state.copyWith(
      items: [
        for (final item in state.items)
          if (item.key != failed.key) item,
      ],
    );
    await sendPhotos(failed.photos, text: failed.text);
  }

  /// A back-fill the assistant handed on in the last turn, to start now.
  String? _handoff;

  Future<void> _handOn() async {
    final input = _handoff;
    _handoff = null;
    if (input == null) return;
    try {
      await startBackfill(input: input);
    } on Object {
      // Said in the chat already.
    }
  }

  /// Sends a message that didn't get through again.
  Future<void> retry(PersonSaid failed) async {
    state = state.copyWith(
      items: [
        for (final item in state.items)
          if (item.key != failed.key) item,
      ],
    );
    await send(failed.text);
  }

  /// Answers the open question. [shown] is the answer in words, for the
  /// person's side of the chat.
  Future<void> answer(
    QuestionAsked asked, {
    required String shown,
    Object? value,
    bool? skipped,
    bool? confirmed,
  }) async {
    final id = state.side?.id ?? state.conversationId;
    if (id == null || !asked.open || state.sending) return;
    _replace(asked, QuestionAsked(asked.key, asked.question, open: false));
    final said = PersonSaid(_nextKey++, shown);
    state = state.copyWith(items: [...state.items, said], sending: true);
    try {
      await _run(
        () => _api.answer(
          id,
          asked.question.toolUseId,
          value: value,
          skipped: skipped,
          confirmed: confirmed,
        ),
        () => _api.streamAnswer(
          id,
          asked.question.toolUseId,
          value: value,
          skipped: skipped,
          confirmed: confirmed,
        ),
      );
    } on Object catch (error) {
      // Put the question back, so it can be answered again.
      _replace(said, PersonSaid(said.key, shown, failed: error));
      _replace(asked, QuestionAsked(asked.key, asked.question));
    } finally {
      state = state.copyWith(sending: false);
    }
    await _handOn();
  }

  /// Something logged without the coach, such as a favourite (FR-FOOD-09).
  void logged(String summary, EntryChangeResult result) {
    final applied = CoachApplied(
      kind: 'entries_logged',
      summary: summary,
      changesetId: result.changesetId,
      entries: result.entries ?? const [],
    );
    _add([AppliedCard(_nextKey++, applied)]);
    _signals.add(Saved(applied, undoSeconds: result.undoSeconds));
    unawaited(_react(applied));
  }

  /// The change was undone: its card says so and loses its Undo.
  void undone(String changesetId) => _updateCards(
    (card) => card.applied.changesetId == changesetId
        ? card.copyWith(undone: true)
        : card,
  );

  /// An entry on a card was edited.
  void entryChanged(Entry changed) => _updateCards(
    (card) => card.copyWith(
      applied: CoachApplied(
        kind: card.applied.kind,
        summary: card.applied.summary,
        changesetId: card.applied.changesetId,
        entries: [
          for (final entry in card.applied.entries)
            entry.id == changed.id ? changed : entry,
        ],
      ),
    ),
  );

  /// An entry on a card was deleted.
  void entryDeleted(String entryId) => _updateCards(
    (card) => card.copyWith(
      applied: CoachApplied(
        kind: card.applied.kind,
        summary: card.applied.summary,
        changesetId: card.applied.changesetId,
        entries: [
          for (final entry in card.applied.entries)
            if (entry.id != entryId) entry,
        ],
      ),
    ),
  );

  /// The chat items for some events. [live] events also show a toast or open
  /// a screen; ones from the history don't.
  List<ChatItem> _itemsFor(List<CoachEvent> events, {required bool live}) {
    final items = <ChatItem>[];
    for (final event in events) {
      switch (event.type) {
        case CoachEventType.text:
          final text = event.text;
          if (text != null && text.isNotEmpty) {
            items.add(CoachSaid(_nextKey++, text));
          }
        case CoachEventType.applied:
          final applied = event.applied;
          if (applied == null) continue;
          if (applied.draftId case final draftId?) {
            items.add(DraftProposed(_nextKey++, draftId, applied.summary));
            if (live) {
              // The photo or back-fill has done its job.
              state = state.copyWith(endSide: true);
              _signals.add(OpenDraft(draftId));
            }
            continue;
          }
          items.add(AppliedCard(_nextKey++, applied));
          if (live) {
            _signals.add(Saved(applied));
            _afterSave(applied);
          }
        case CoachEventType.question || CoachEventType.confirm:
          final question = event.question;
          // From the history, only the pending question is still open; it's
          // added separately.
          if (question == null || !live) continue;
          items.add(QuestionAsked(_nextKey++, question));
        case CoachEventType.navigate:
          final navigation = event.navigation;
          if (navigation != null && live) _signals.add(OpenScreen(navigation));
        case CoachEventType.handoff:
          if (event.handoffTask == 'backfill' && live) {
            // Carried on here once the turn is over.
            _handoff = event.handoffInput ?? '';
            continue;
          }
          items.add(Notice(_nextKey++, NoticeKind.handoff));
        case CoachEventType.error:
          items.add(Notice(_nextKey++, NoticeKind.error, text: event.text));
        case CoachEventType.status ||
            CoachEventType.delta ||
            CoachEventType.done ||
            CoachEventType.unknown:
          break;
      }
    }
    return items;
  }

  /// Keeps the conversation the turn ended in: after a turn with no reply,
  /// the next one carries on in a new conversation, which a STATUS of
  /// `continued` announces.
  void _follow(Turn turn) {
    final continued = turn.events
        .where(
          (event) =>
              event.type == CoachEventType.status &&
              event.text == 'continued' &&
              event.conversationId != null,
        )
        .lastOrNull
        ?.conversationId;
    final id = continued ?? turn.conversationId;
    final side = state.side;
    if (side != null) {
      if (id != null && id != side.id) {
        state = state.copyWith(side: SideConversation(side.task, id));
      }
      return;
    }
    if (id != null && id != state.conversationId) {
      state = state.copyWith(conversationId: id);
    }
  }

  /// Runs a turn: streamed when [logStreamingProvider] is on, otherwise as
  /// one JSON result. Streamed, each event shows as it arrives and the reply
  /// grows in a bubble of its own, which the whole TEXT then replaces. Text
  /// that turns out not to be the reply (a STATUS of `reset` or `escalated`)
  /// is taken away again.
  Future<void> _run(
    Future<Turn> Function() whole,
    Stream<CoachEvent> Function() streamed,
  ) async {
    if (!ref.read(logStreamingProvider)) {
      final turn = await whole();
      _follow(turn);
      _add(_itemsFor(turn.events, live: true));
      return;
    }
    final events = <CoachEvent>[];
    CoachSaid? writing;
    void drop() {
      if (writing case final bubble?) _remove(bubble);
      writing = null;
    }

    try {
      await for (final event in streamed()) {
        switch (event.type) {
          case CoachEventType.delta:
            final text = '${writing?.text ?? ''}${event.text ?? ''}';
            if (writing case final bubble?) {
              writing = CoachSaid(bubble.key, text);
              _replace(bubble, writing!);
            } else {
              writing = CoachSaid(_nextKey++, text);
              _add([writing!]);
            }
          case CoachEventType.status
              when event.text == 'reset' || event.text == 'escalated':
            drop();
            events.add(event);
          case CoachEventType.text when writing != null:
            // The reply, whole, in the bubble it was written in.
            _replace(writing!, CoachSaid(writing!.key, event.text ?? ''));
            writing = null;
            events.add(event);
          default:
            if (event.type == CoachEventType.done) drop();
            events.add(event);
            _add(_itemsFor([event], live: true));
        }
      }
    } finally {
      drop();
    }
    final done = events.lastWhere(
      (event) => event.type == CoachEventType.done,
      orElse: () => const CoachEvent(type: CoachEventType.done),
    );
    _follow(Turn(waiting: done.text == 'WAITING', events: events));
  }

  /// What a save sets off: the coach's reaction to a log, and the
  /// reminders rescheduled after a settings change, which can be to them.
  void _afterSave(CoachApplied applied) {
    if (applied.kind == 'settings_changed') {
      unawaited(ref.read(remindersProvider).refresh());
    }
    unawaited(_react(applied));
  }

  /// The coach's short reaction to a log (FR-COACH-02), added once it's
  /// written. The backend sends none (204) when `feedback.postLog` is off or
  /// the coach can't run; that, or any failure, adds nothing.
  Future<void> _react(CoachApplied applied) async {
    if (applied.kind != 'entries_logged' || applied.summary.isEmpty) return;
    final CoachOutput output;
    try {
      output = await ref
          .read(apiProvider)
          .coach
          .postCoachFeedback(body: FeedbackRequest(logged: applied.summary));
    } on Object {
      return;
    }
    if (!ref.mounted || (output.bodyMd ?? '').trim().isEmpty) return;
    _add([CoachReacted(_nextKey++, output)]);
  }

  void _remove(ChatItem gone) {
    state = state.copyWith(
      items: [
        for (final item in state.items)
          if (item.key != gone.key) item,
      ],
    );
  }

  void _add(List<ChatItem> items) {
    if (items.isEmpty) return;
    state = state.copyWith(items: [...state.items, ...items]);
  }

  void _replace(ChatItem old, ChatItem replacement) {
    state = state.copyWith(
      items: [
        for (final item in state.items)
          item.key == old.key ? replacement : item,
      ],
    );
  }

  void _updateCards(AppliedCard Function(AppliedCard card) update) {
    state = state.copyWith(
      items: [
        for (final item in state.items)
          item is AppliedCard ? update(item) : item,
      ],
    );
  }

  /// A new message moves on from any question still open.
  void _closeQuestions() {
    state = state.copyWith(
      items: [
        for (final item in state.items)
          item is QuestionAsked && item.open
              ? QuestionAsked(item.key, item.question, open: false)
              : item,
      ],
    );
  }
}
