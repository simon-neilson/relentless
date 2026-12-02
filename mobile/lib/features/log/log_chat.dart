import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../core/device_store.dart';
import '../../core/sync/connection.dart';
import '../train/training_ids.dart';
import 'conversation.dart';
import 'day_data.dart';
import 'favourites.dart';
import 'log_date.dart';
import 'log_features.dart';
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
  bool starts(ChatItem item) =>
      (item is PersonSaid && !item.answer) || item is PhotosSent;
  bool folds(ChatItem item) => switch (item) {
    AppliedCard(:final applied, byTap: false) => _foldedKinds.contains(
      applied.kind,
    ),
    DraftProposed() => true,
    _ => false,
  };
  final shown = <ChatItem>[];
  var index = 0;
  while (index < items.length) {
    final said = items[index++];
    if (!starts(said)) {
      if (said is AppliedCard && said.gone) continue;
      shown.add(said);
      continue;
    }
    // What came of it: everything up to the next message.
    final reply = <ChatItem>[];
    while (index < items.length && !starts(items[index])) {
      reply.add(items[index++]);
    }
    final outcomes = reply.where(folds).toList();
    if (outcomes.isEmpty) {
      shown
        ..add(said)
        ..addAll(reply.where((item) => !(item is AppliedCard && item.gone)));
      continue;
    }
    final asking = reply.any((item) => item is QuestionAsked && item.open);
    // Answered questions fold in, each with the answer that followed it.
    final answered = <({String question, String answer})>[];
    final inside = <ChatItem>{...outcomes};
    if (!asking) {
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
    // Deleted or undone, the message goes with what it saved.
    if (!processed.gone) shown.add(processed);
    shown.addAll(
      reply.where(
        (item) => !inside.contains(item) && !(item is AppliedCard && item.gone),
      ),
    );
  }
  return shown;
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

  /// How many messages didn't get through or got no reply.
  int get failedCount => items
      .where(
        (item) =>
            (item is PersonSaid && item.failed != null) ||
            (item is PhotosSent && item.failed != null),
      )
      .length;

  /// The ids of what's waiting on the phone to be sent (NFR-UX-06).
  Set<String> get queuedIds => {
    for (final item in items)
      ?switch (item) {
        PersonSaid(:final queuedId) => queuedId,
        PhotosSent(:final queuedId) => queuedId,
        FavouriteQueued(:final queuedId) => queuedId,
        _ => null,
      },
  };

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

/// Entries were changed or deleted from a card: show the toast with Undo.
/// The screen shows it, since the card may be gone by then.
final class Changed extends LogSignal {
  const Changed(this.message, this.changesetIds, {required this.undoSeconds});

  final String message;
  final List<String> changesetIds;
  final int? undoSeconds;
}

/// Logs kept on the phone were sent: say so once, quietly (NFR-UX-06).
final class Synced extends LogSignal {
  const Synced(this.count);

  final int count;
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
    // An edit, delete or undo anywhere shows on the chat's cards too.
    ref.listen(entriesChangedProvider, (_, _) => _refreshEntries());
    Future.microtask(open);
    return const LogChatState();
  }

  /// Opens today's conversation and shows what's been said in it, then
  /// anything still waiting on the phone. With no connection, it shows the
  /// chat as last opened today (NFR-UX-06). Unless [flush] is off, it then
  /// sends what's waiting.
  Future<void> open({bool flush = true}) async {
    state = state.copyWith(loading: true);
    try {
      final json = await _api.startJson('assistant');
      _keep(json);
      _show(ConversationSnapshot.fromJson(json));
    } on Object catch (error) {
      final kept = ApiProblem.from(error).kind == ApiProblemKind.offline
          ? _kept()
          : null;
      if (kept != null) {
        _show(kept);
      } else if (ApiProblem.from(error).kind == ApiProblemKind.offline) {
        // Nothing kept from today: an empty chat that still takes logs.
        state = LogChatState(items: _queuedItems(), loading: false);
      } else {
        state = LogChatState(loading: false, loadError: error);
      }
      return;
    }
    await _refreshEntries();
    if (flush && ref.read(logQueueProvider).items.isNotEmpty) {
      unawaited(flushQueue());
    }
  }

  void _show(ConversationSnapshot conversation) {
    {
      final items = <ChatItem>[];
      for (final message in conversation.messages) {
        final text = message.text;
        if (message.failed) {
          // What got no reply carries Retry and Remove; the note saying so
          // is said by its bubble. A prompt to seek care still shows.
          if (message.fromPerson && text != null && text.isNotEmpty) {
            items
              ..add(
                PersonSaid(
                  _nextKey++,
                  text,
                  failed: const NoReply(),
                  conversationId: message.conversationId,
                  canRetry: message.task != 'photo',
                ),
              )
              ..addAll(
                _itemsFor(message.events, live: false).whereType<CareAlert>(),
              );
          }
          continue;
        }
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
        items: [...items, ..._queuedItems()],
        loading: false,
      );
    }
  }

  /// Keeps today's chat on the phone, so it shows offline.
  void _keep(Map<String, Object?> json) => unawaited(
    ref
        .read(deviceStoreProvider)
        .setString(
          DeviceKeys.logChat,
          jsonEncode({'date': isoDate(_now()), 'chat': json}),
        ),
  );

  /// Today's chat as last kept, if it's from today.
  ConversationSnapshot? _kept() {
    final raw = ref.read(deviceStoreProvider).getString(DeviceKeys.logChat);
    if (raw == null) return null;
    try {
      final kept = (jsonDecode(raw) as Map).cast<String, Object?>();
      if (kept['date'] != isoDate(_now())) return null;
      return ConversationSnapshot.fromJson(
        (kept['chat']! as Map).cast<String, Object?>(),
      );
    } on Object {
      return null;
    }
  }

  DateTime _now() => ref.read(clockProvider)();

  /// What's waiting on the phone, as chat items.
  List<ChatItem> _queuedItems() => [
    for (final log in ref.read(logQueueProvider).items)
      switch (log.kind) {
        QueuedKind.message => PersonSaid(
          _nextKey++,
          log.text ?? '',
          queuedId: log.id,
        ),
        QueuedKind.photos => PhotosSent(
          _nextKey++,
          _queuedPhotos[log.id] ?? const [],
          text: log.text,
          queuedId: log.id,
        ),
        QueuedKind.favourite => FavouriteQueued(
          _nextKey++,
          log.id,
          log.text ?? log.favourite?.name ?? '',
        ),
      },
  ];

  /// Queued photos shown this session, by queued id. After a restart they're
  /// read back from the phone when sent.
  final _queuedPhotos = <String, List<Uint8List>>{};

  /// Sends a message, with what's on screen (FR-NLI-04): by default the Log
  /// tab and the day being logged.
  ///
  /// With no connection, or while earlier logs are still waiting, it's kept
  /// on the phone and sent later, in order (NFR-UX-06).
  Future<void> send(String text, {Map<String, Object?>? screen}) async {
    final trimmed = text.trim();
    final id = state.side?.id ?? state.conversationId;
    // The API refuses a second message while a turn is running.
    if (trimmed.isEmpty || state.sending) return;
    final logDate = isoDate(ref.read(logDateProvider));
    final shown = screen ?? {'screen': 'log', 'date': logDate};
    final clientId = TrainingIds.next();
    final saidAt = _now();
    QueuedLog queued() => QueuedLog(
      id: clientId,
      kind: QueuedKind.message,
      saidAt: saidAt,
      logDate: logDate,
      text: trimmed,
      screen: shown,
    );
    // A photo or back-fill conversation needs the server as it goes.
    if (state.side == null && (id == null || _shouldQueue)) {
      _closeQuestions();
      await _enqueue(
        queued(),
        PersonSaid(_nextKey++, trimmed, queuedId: clientId),
      );
      return;
    }
    if (id == null) return;
    final said = PersonSaid(_nextKey++, trimmed, conversationId: id);
    _closeQuestions();
    state = state.copyWith(items: [...state.items, said], sending: true);
    try {
      await _run(
        () => _api.send(
          id,
          trimmed,
          screen: shown,
          clientId: clientId,
          saidAt: saidAt,
        ),
        () => _api.streamSend(
          id,
          trimmed,
          screen: shown,
          clientId: clientId,
          saidAt: saidAt,
        ),
      );
      _markNoReply(said);
    } on Object catch (error) {
      if (state.side == null &&
          ApiProblem.from(error).kind == ApiProblemKind.offline) {
        // Not a failure: it waits on the phone, and goes once it can. If it
        // did reach the server, its id makes sure it runs only once.
        _remove(said);
        await _enqueue(
          queued(),
          PersonSaid(said.key, trimmed, queuedId: clientId),
        );
      } else {
        _replace(
          said,
          PersonSaid(said.key, trimmed, failed: error, conversationId: id),
        );
      }
    } finally {
      state = state.copyWith(sending: false);
    }
    await _handOn();
  }

  /// Whether a new log should wait on the phone: there's no connection, or
  /// earlier ones are still waiting and must go first.
  bool get _shouldQueue =>
      !ref.read(onlineProvider) || ref.read(logQueueProvider).items.isNotEmpty;

  /// Keeps [log] on the phone and shows it as waiting, then tries to send it.
  Future<void> _enqueue(
    QueuedLog log,
    ChatItem shown, {
    List<Uint8List> photos = const [],
  }) async {
    if (photos.isNotEmpty) _queuedPhotos[log.id] = photos;
    _add([shown]);
    await ref.read(logQueueProvider.notifier).add(log, photos: photos);
    if (ref.read(onlineProvider)) unawaited(flushQueue());
  }

  /// Logs a favourite straight away (FR-FOOD-09), or with no connection keeps
  /// it on the phone to log later (NFR-UX-06). [summary] is what its card
  /// says, like "Logged Flat white". Throws when the server refuses it.
  Future<void> logFavourite(
    Favourite favourite,
    DateTime day,
    String summary,
  ) async {
    final id = TrainingIds.next();
    final queued = QueuedLog(
      id: id,
      kind: QueuedKind.favourite,
      saidAt: _now(),
      logDate: isoDate(day),
      text: summary,
      favourite: favourite,
    );
    if (!_shouldQueue) {
      try {
        final result = await favourite.log(
          ref.read(apiProvider),
          day,
          idempotencyKey: id,
        );
        logged(summary, result);
        return;
      } on Object catch (error) {
        if (ApiProblem.from(error).kind != ApiProblemKind.offline) rethrow;
      }
    }
    await _enqueue(queued, FavouriteQueued(_nextKey++, id, summary));
  }

  /// Takes something waiting on the phone out, before it's sent.
  void removeQueued(ChatItem item) {
    final id = switch (item) {
      PersonSaid(:final queuedId) => queuedId,
      PhotosSent(:final queuedId) => queuedId,
      FavouriteQueued(:final queuedId) => queuedId,
      _ => null,
    };
    if (id == null || ref.read(logQueueProvider).sendingId == id) return;
    ref.read(logQueueProvider.notifier).remove(id);
    _queuedPhotos.remove(id);
    _remove(item);
  }

  Future<void>? _flushing;

  /// How often each queued log has failed for a reason other than the
  /// connection, so one the server keeps refusing doesn't hold up the rest.
  final _attempts = <String, int>{};

  /// Sends what's waiting on the phone, oldest first (NFR-UX-06). Safe to
  /// call any time: it stops at the first that can't go yet, and at a
  /// question from the coach, which the rest wait behind.
  Future<void> flushQueue() =>
      _flushing ??= _flushQueue().whenComplete(() => _flushing = null);

  Future<void> _flushQueue() async {
    final queue = ref.read(logQueueProvider.notifier);
    var synced = 0;
    var reload = false;
    try {
      while (ref.mounted) {
        final waiting = ref.read(logQueueProvider).items;
        if (waiting.isEmpty ||
            state.openQuestion != null ||
            state.sending ||
            state.side != null) {
          break;
        }
        final log = waiting.first;
        if (log.kind != QueuedKind.favourite && state.conversationId == null) {
          await open(flush: false);
          if (state.conversationId == null) break;
        }
        queue.sending(log.id);
        try {
          final outcome = await _sendQueued(log);
          queue.remove(log.id);
          _queuedPhotos.remove(log.id);
          _attempts.remove(log.id);
          synced++;
          reload = reload || outcome.reload;
          if (outcome.waiting) break;
        } on Object catch (error) {
          queue.sending(null);
          final problem = ApiProblem.from(error);
          final tries = (_attempts[log.id] ?? 0) + 1;
          _attempts[log.id] = tries;
          final refused =
              problem.kind == ApiProblemKind.refused &&
              problem.status != 409 &&
              problem.status != 429 &&
              (problem.status ?? 500) < 500;
          if (problem.kind == ApiProblemKind.offline ||
              (!refused && tries < 3)) {
            // It waits: the connection, or the server, is back later.
            break;
          }
          // Refused for good: it's shown as failed, with Try again and Remove.
          queue.remove(log.id);
          _attempts.remove(log.id);
          _failQueued(log, error);
        }
      }
    } finally {
      if (ref.mounted) queue.sending(null);
    }
    if (!ref.mounted) return;
    if (synced > 0) {
      ref.read(entriesChangedProvider.notifier).changed();
      _signals.add(Synced(synced));
    }
    if (reload) await open(flush: false);
  }

  /// Sends one queued log, and puts what came of it after it in the chat.
  Future<({bool waiting, bool reload})> _sendQueued(QueuedLog log) async {
    switch (log.kind) {
      case QueuedKind.favourite:
        final result = await log.favourite!.log(
          ref.read(apiProvider),
          DateTime.parse(log.logDate),
          idempotencyKey: log.id,
          time: _timeOf(log.saidAt),
        );
        final shown = _itemQueued(log.id);
        final applied = CoachApplied(
          kind: 'entries_logged',
          summary: log.text ?? log.favourite!.name,
          changesetId: result.changesetId,
          entries: result.entries ?? const [],
        );
        final card = AppliedCard(
          shown?.key ?? _nextKey++,
          applied,
          byTap: true,
        );
        shown == null ? _add([card]) : _replace(shown, card);
        return (waiting: false, reload: false);
      case QueuedKind.message:
        final id = state.conversationId!;
        final turn = await _api.send(
          id,
          log.text ?? '',
          screen: log.screen ?? {'screen': 'log', 'date': log.logDate},
          clientId: log.id,
          saidAt: log.saidAt,
        );
        final shown = _itemQueued(log.id);
        final said = PersonSaid(
          shown?.key ?? _nextKey++,
          log.text ?? '',
          conversationId: id,
        );
        shown == null ? _add([said]) : _replace(shown, said);
        if (turn.duplicate) return (waiting: false, reload: true);
        _follow(turn);
        _after(said, turn);
        return (waiting: turn.waiting, reload: false);
      case QueuedKind.photos:
        final photos =
            _queuedPhotos[log.id] ??
            await ref.read(logQueueProvider.notifier).photos(log);
        final shown = _itemQueued(log.id);
        if (photos.isEmpty) {
          // Gone from the phone: nothing to send.
          if (shown != null) _remove(shown);
          return (waiting: false, reload: false);
        }
        final conversation = await _api.start('photo', fresh: true);
        final turn = await _api.sendPhotos(
          conversation.id,
          photos,
          text: log.text,
          clientId: log.id,
          saidAt: log.saidAt,
        );
        final sent = PhotosSent(
          shown?.key ?? _nextKey++,
          photos,
          text: log.text,
        );
        shown == null ? _add([sent]) : _replace(shown, sent);
        if (turn.duplicate) return (waiting: false, reload: true);
        if (turn.waiting) {
          // The photo's question is answered in its own conversation.
          state = state.copyWith(
            side: SideConversation(
              SideTask.photo,
              turn.conversationId ?? conversation.id,
            ),
          );
        }
        _after(sent, turn);
        return (waiting: turn.waiting, reload: false);
    }
  }

  /// Puts what came of a queued log right after it. A turn that came to
  /// nothing but an error marks it as having got no reply, as a live one is;
  /// a prompt to seek care still shows after it.
  void _after(ChatItem said, Turn turn) {
    var items = _itemsFor(turn.events, live: false, replay: true);
    if (said is PersonSaid && _onlyErrors(items)) {
      _replace(
        said,
        PersonSaid(
          said.key,
          said.text,
          failed: NoReply(items.whereType<Notice>().last.text),
          conversationId: said.conversationId,
        ),
      );
      items = items.whereType<CareAlert>().toList();
      if (items.isEmpty) return;
    }
    final at = state.items.indexWhere((item) => item.key == said.key);
    if (at < 0) return _add(items);
    state = state.copyWith(
      items: [
        ...state.items.sublist(0, at + 1),
        ...items,
        ...state.items.sublist(at + 1),
      ],
    );
  }

  /// A queued log the server refused: shown as failed, with Try again and
  /// Remove, like a message sent live.
  void _failQueued(QueuedLog log, Object error) {
    final shown = _itemQueued(log.id);
    if (shown == null) return;
    _replace(shown, switch (log.kind) {
      QueuedKind.message => PersonSaid(
        shown.key,
        log.text ?? '',
        failed: error,
      ),
      QueuedKind.photos => PhotosSent(
        shown.key,
        _queuedPhotos.remove(log.id) ?? const [],
        text: log.text,
        failed: error,
      ),
      QueuedKind.favourite => Notice(
        shown.key,
        NoticeKind.error,
        text: ApiProblem.from(error).detail,
      ),
    });
  }

  ChatItem? _itemQueued(String id) => state.items
      .where(
        (item) => switch (item) {
          PersonSaid(:final queuedId) => queuedId == id,
          PhotosSent(:final queuedId) => queuedId == id,
          FavouriteQueued(:final queuedId) => queuedId == id,
          _ => false,
        },
      )
      .firstOrNull;

  static String _timeOf(DateTime at) {
    final local = at.toLocal();
    String two(int n) => n.toString().padLeft(2, '0');
    return '${two(local.hour)}:${two(local.minute)}:${two(local.second)}';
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
  /// until its items are saved.
  ///
  /// With no connection, the photos are kept on the phone and sent later
  /// (NFR-UX-06).
  Future<void> sendPhotos(List<Uint8List> photos, {String? text}) async {
    if (photos.isEmpty || state.sending) return;
    final clientId = TrainingIds.next();
    final saidAt = _now();
    Future<void> queue(int key) => _enqueue(
      QueuedLog(
        id: clientId,
        kind: QueuedKind.photos,
        saidAt: saidAt,
        logDate: isoDate(ref.read(logDateProvider)),
        text: text,
        photoCount: photos.length,
      ),
      PhotosSent(key, photos, text: text, queuedId: clientId),
      photos: photos,
    );
    if (_shouldQueue) {
      _closeQuestions();
      await queue(_nextKey++);
      return;
    }
    final sent = PhotosSent(_nextKey++, photos, text: text);
    _closeQuestions();
    state = state.copyWith(items: [...state.items, sent], sending: true);
    try {
      final conversation = await _api.start('photo', fresh: true);
      state = state.copyWith(
        side: SideConversation(SideTask.photo, conversation.id),
      );
      final turn = await _api.sendPhotos(
        conversation.id,
        photos,
        text: text,
        clientId: clientId,
        saidAt: saidAt,
      );
      _follow(turn);
      _add(_itemsFor(turn.events, live: true));
      if (turn.events.any((event) => event.type == CoachEventType.error)) {
        // The photo turn failed, and its conversation can't carry on, so the
        // banner goes and later messages go to the assistant again.
        state = state.copyWith(endSide: true);
      }
    } on Object catch (error) {
      state = state.copyWith(endSide: true);
      if (ApiProblem.from(error).kind == ApiProblemKind.offline) {
        _remove(sent);
        await queue(sent.key);
      } else {
        _replace(sent, PhotosSent(sent.key, photos, text: text, failed: error));
      }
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

  /// Sends a message that didn't get through, or got no reply, again. The
  /// failed one goes, here and on the server.
  Future<void> retry(PersonSaid failed) async {
    if (state.sending) return;
    removeFailed(failed);
    await send(failed.text);
  }

  /// Removes a message that didn't get through or got no reply, for good.
  void removeFailed(ChatItem failed) {
    state = state.copyWith(items: _without({failed.key}));
    if (failed case PersonSaid(:final conversationId?)) {
      unawaited(_dismiss(conversationId));
    }
  }

  /// The messages that didn't get through or got no reply.
  List<ChatItem> get failedItems => [
    for (final item in state.items)
      if ((item is PersonSaid && item.failed != null) ||
          (item is PhotosSent && item.failed != null))
        item,
  ];

  /// Removes every message that didn't get through or got no reply.
  void clearFailed() {
    final failed = failedItems;
    if (failed.isEmpty) return;
    state = state.copyWith(
      items: _without({for (final item in failed) item.key}),
    );
    final conversations = {
      for (final item in failed)
        if (item case PersonSaid(:final conversationId?)) conversationId,
    };
    for (final id in conversations) {
      unawaited(_dismiss(id));
    }
  }

  /// The chat without the messages with [keys], or the prompts to seek care
  /// that came of them: a prompt goes with the message it was for.
  List<ChatItem> _without(Set<int> keys) {
    final kept = <ChatItem>[];
    var removing = false;
    for (final item in state.items) {
      if (keys.contains(item.key)) {
        removing = true;
      } else if (!(removing && item is CareAlert)) {
        removing = false;
        kept.add(item);
      }
    }
    return kept;
  }

  /// Whether a turn came to nothing but an error, besides any prompt to seek
  /// care, which is the app's and not the coach's reply.
  static bool _onlyErrors(List<ChatItem> items) {
    final reply = items.where((item) => item is! CareAlert);
    return reply.isNotEmpty &&
        reply.every((item) => item is Notice && item.kind == NoticeKind.error);
  }

  /// Tells the server, so a failed message doesn't come back when the chat
  /// opens again. Best effort: one that never reached the server, or got a
  /// reply after all, has nothing to remove there.
  Future<void> _dismiss(String conversationId) async {
    try {
      await _api.dismissFailure(conversationId);
    } on Object {
      // Nothing to remove there, or it'll show again next time.
    }
  }

  /// A turn that ended with nothing but an error: the message is marked as
  /// having got no reply, with Retry and Remove, instead of a separate note.
  /// A prompt to seek care stays after it.
  void _markNoReply(PersonSaid said) {
    final at = state.items.indexWhere((item) => item.key == said.key);
    if (at < 0) return;
    final after = state.items.sublist(at + 1);
    if (!_onlyErrors(after)) return;
    state = state.copyWith(
      items: [
        ...state.items.sublist(0, at),
        PersonSaid(
          said.key,
          said.text,
          failed: NoReply(after.whereType<Notice>().last.text),
          conversationId: said.conversationId,
        ),
        ...after.whereType<CareAlert>(),
      ],
    );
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
    final said = PersonSaid(_nextKey++, shown, answer: true);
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
      _replace(said, PersonSaid(said.key, shown, failed: error, answer: true));
      _replace(asked, QuestionAsked(asked.key, asked.question));
    } finally {
      state = state.copyWith(sending: false);
    }
    await _handOn();
    // What waited behind the question can go now.
    if (ref.read(logQueueProvider).items.isNotEmpty) unawaited(flushQueue());
  }

  /// Something logged without the coach, such as a favourite (FR-FOOD-09).
  void logged(String summary, EntryChangeResult result) {
    final applied = CoachApplied(
      kind: 'entries_logged',
      summary: summary,
      changesetId: result.changesetId,
      entries: result.entries ?? const [],
    );
    _add([AppliedCard(_nextKey++, applied, byTap: true)]);
    _signals.add(Saved(applied, undoSeconds: result.undoSeconds));
  }

  /// Entries were changed or deleted from a card: the screen shows the toast,
  /// with Undo for [changesetIds].
  void changed(
    String message,
    List<String> changesetIds, {
    required int? undoSeconds,
  }) => _signals.add(Changed(message, changesetIds, undoSeconds: undoSeconds));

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

  /// An entry on a card was deleted: the card keeps it, marked deleted, so
  /// an undo can bring it back. A card with nothing left isn't shown.
  void entryDeleted(String entryId) => _withEntries({
    for (final card in state.items.whereType<AppliedCard>())
      for (final entry in card.applied.entries)
        if (entry.id == entryId)
          entryId: Entry.fromJson({...entry.toJson(), 'deleted': true}),
  });

  /// The cards' entries as they are now, from [fresh] by id.
  void _withEntries(Map<String, Entry> fresh) {
    if (fresh.isEmpty) return;
    _updateCards(
      (card) => card.applied.entries.any((entry) => fresh.containsKey(entry.id))
          ? card.copyWith(
              applied: CoachApplied(
                kind: card.applied.kind,
                summary: card.applied.summary,
                changesetId: card.applied.changesetId,
                draftId: card.applied.draftId,
                entries: [
                  for (final entry in card.applied.entries)
                    fresh[entry.id] ?? entry,
                ],
              ),
            )
          : card,
    );
  }

  /// Fetches the cards' entries again, so a card shows what's saved now:
  /// edited elsewhere, deleted or undone since the coach saved it, even in
  /// the history from an earlier session. Best effort; a card keeps what it
  /// has if this fails.
  Future<void> _refreshEntries() async {
    final dates = {
      for (final card in state.items.whereType<AppliedCard>())
        for (final entry in card.applied.entries) ?entry.occurredOn,
    }.toList()..sort();
    if (dates.isEmpty) return;
    final from = DateTime.tryParse(dates.first);
    final to = DateTime.tryParse(dates.last);
    // The API reads a year at most.
    if (from == null || to == null || to.difference(from).inDays > 366) return;
    try {
      final response = await ref
          .read(apiProvider)
          .entries
          .getEntries(from: dates.first, to: dates.last, includeDeleted: true);
      if (!ref.mounted) return;
      _withEntries({
        for (final entry in response.entries ?? const <Entry>[])
          ?entry.id: entry,
      });
    } on Object {
      // The cards keep what they have.
    }
  }

  /// The chat items for some events. [live] events also show a toast or open
  /// a screen; ones from the history don't.
  ///
  /// [replay] is for a log that waited on the phone: its questions show, as
  /// they need answering, but nothing pops up, since it was written earlier.
  List<ChatItem> _itemsFor(
    List<CoachEvent> events, {
    required bool live,
    bool replay = false,
  }) {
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
            // A photo's items save straight away, and that's its job done.
            if (state.side?.task == SideTask.photo) {
              state = state.copyWith(endSide: true);
            }
          }
        case CoachEventType.question || CoachEventType.confirm:
          final question = event.question;
          // From the history, only the pending question is still open; it's
          // added separately.
          if (question == null || !(live || replay)) continue;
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
          if (event.handoffTask == 'ask') {
            items.add(
              Notice(
                _nextKey++,
                NoticeKind.askCoach,
                text: event.handoffInput ?? '',
              ),
            );
            continue;
          }
          items.add(Notice(_nextKey++, NoticeKind.handoff));
        case CoachEventType.alert:
          // Part of the chat, not a toast: it shows live, from the history
          // and for a log that waited on the phone alike.
          if (event.alert case final alert?) {
            items.add(CareAlert(_nextKey++, alert));
          }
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
