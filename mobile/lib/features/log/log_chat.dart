import 'dart:async';
import 'dart:convert';
import 'dart:math';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../core/device_store.dart';
import '../../core/problems/problem_reporter.dart';
import '../../core/sync/connection.dart';
import '../train/training_ids.dart';
import 'conversation.dart';
import 'day_data.dart';
import 'favourites.dart';
import 'log_date.dart';
import 'log_chat_items.dart';
import 'log_chat_state.dart';
import 'log_features.dart';
import 'log_queue.dart';

export 'log_chat_items.dart';
export 'log_chat_state.dart';

/// A message as it's sent: what was said, with what was on screen, and its
/// id and time, so one sent twice runs once and is logged when it was said.
class _Message {
  const _Message({
    required this.text,
    required this.screen,
    required this.clientId,
    required this.saidAt,
    required this.logDate,
  });

  final String text;
  final Map<String, Object?> screen;
  final String clientId;
  final DateTime saidAt;

  /// The day being logged, as yyyy-MM-dd.
  final String logDate;

  /// It, kept on the phone to send later.
  QueuedLog get queued => QueuedLog(
    id: clientId,
    kind: QueuedKind.message,
    saidAt: saidAt,
    logDate: logDate,
    text: text,
    screen: screen,
  );
}

/// What a run through the queue did: how many it sent, how many of those
/// had waited on the phone, whether the chat needs loading again, and the
/// one the coach is still working on, if any.
class _FlushRun {
  var sent = 0;
  var synced = 0;
  var reload = false;
  String? busy;
}

/// What came of sending a queued log: whether a question now waits for an
/// answer, and whether it was already logged, so the chat is loaded again.
typedef _Sent = ({bool waiting, bool reload});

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
    ref.onDispose(() {
      _busyRetry?.cancel();
      unawaited(_signals.close());
    });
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
    final first = state.conversationId == null && state.items.isEmpty;
    state = state.copyWith(loading: true);
    if (first) _preview();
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

  /// Shows today's chat as last kept on the phone while the server's copy
  /// loads, so the tab opens at once even when the server is waking up
  /// (NFR-PERF-03). It has no conversation yet, so a message sent meanwhile
  /// waits on the phone and goes once the chat is open, as offline. The
  /// coach's open question shows with the server's copy, when it can be
  /// answered.
  void _preview() {
    final kept = _kept();
    if (kept == null) return;
    state = LogChatState(
      items: [..._itemsOf(kept, question: false), ..._queuedItems()],
    );
  }

  void _show(ConversationSnapshot conversation) {
    state = LogChatState(
      conversationId: conversation.id,
      items: [..._itemsOf(conversation), ..._queuedItems()],
      loading: false,
    );
  }

  /// The chat items for what's been said in [conversation].
  List<ChatItem> _itemsOf(
    ConversationSnapshot conversation, {
    bool question = true,
  }) {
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
      if (question && pending != null) {
        items.add(QuestionAsked(_nextKey++, pending));
      }
      return items;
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

  /// The conversation a message goes to now: the side one, if any, else the
  /// chat's. A turn moves it on when it continues in a new conversation.
  String? get _current => state.side?.id ?? state.conversationId;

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
  /// With no connection, while earlier logs are still waiting, or while the
  /// coach is still working on the last one, it's kept on the phone and sent
  /// next, in order (NFR-UX-06). So logging never waits on the coach.
  Future<void> send(String text, {Map<String, Object?>? screen}) async {
    final trimmed = text.trim();
    final id = state.side?.id ?? state.conversationId;
    if (trimmed.isEmpty || !canSend) return;
    _dropFailedCopies(trimmed);
    final logDate = isoDate(ref.read(logDateProvider));
    final message = _Message(
      text: trimmed,
      screen: screen ?? {'screen': 'log', 'date': logDate},
      clientId: TrainingIds.next(),
      saidAt: _now(),
      logDate: logDate,
    );
    // A photo or back-fill conversation needs the server as it goes.
    if (state.side == null && (id == null || _shouldQueue)) {
      return _queueMessage(message);
    }
    if (id == null) return;
    await _sendNow(message, id);
    await _handOn();
    _sendWaiting();
  }

  /// The same words sent again are Try again: the copy that got nowhere
  /// goes, so it doesn't sit above what this one saves.
  void _dropFailedCopies(String text) {
    for (final failed in failedItems) {
      if (failed is PersonSaid &&
          failed.canRetry &&
          failed.text.trim() == text) {
        removeFailed(failed);
      }
    }
  }

  /// Keeps [message] on the phone, last in line, and shows it as waiting.
  Future<void> _queueMessage(_Message message) async {
    if (ref.read(onlineProvider)) _behindCoach.add(message.clientId);
    _closeQuestions();
    await _enqueue(
      message.queued,
      PersonSaid(_nextKey++, message.text, queuedId: message.clientId),
    );
  }

  /// Sends [message] to conversation [id] now, and shows the reply.
  Future<void> _sendNow(_Message message, String id) async {
    final said = PersonSaid(_nextKey++, message.text, conversationId: id);
    _closeQuestions();
    _add([said]);
    state = state.copyWith(sending: true);
    try {
      await _run(
        () => _api.send(
          id,
          message.text,
          screen: message.screen,
          clientId: message.clientId,
          saidAt: message.saidAt,
        ),
        () => _api.streamSend(
          id,
          message.text,
          screen: message.screen,
          clientId: message.clientId,
          saidAt: message.saidAt,
        ),
      );
      // A turn after one with no reply runs in a new conversation, so Remove
      // and Try again take the failure off the one it was in.
      _markNoReply(said, _current ?? id);
    } on Object catch (error) {
      await _notSent(message, said, id, error);
    } finally {
      state = state.copyWith(sending: false);
    }
  }

  /// [said] got no reply because of [error]: it waits on the phone to go
  /// again, or shows as failed.
  Future<void> _notSent(
    _Message message,
    PersonSaid said,
    String id,
    Object error,
  ) async {
    if (state.side == null && _goesAgain(error)) {
      // Not a failure: there's no connection, or it reached the server and
      // the coach is still on it. It waits on the phone, where it was in
      // the chat and first in line, and goes again once it can; its id
      // makes sure it runs only once.
      if (ref.read(onlineProvider)) _behindCoach.add(message.clientId);
      _problem(ProblemKind.logRetry, error);
      await _enqueue(
        message.queued,
        PersonSaid(said.key, message.text, queuedId: message.clientId),
        replacing: said,
      );
      return;
    }
    _problem(ProblemKind.logFailed, error);
    _replace(
      said,
      PersonSaid(
        said.key,
        message.text,
        failed: error,
        conversationId: _current ?? id,
      ),
    );
  }

  /// Whether a new message can be taken now. Only a photo or back-fill
  /// conversation, which needs each reply before the next, makes it wait;
  /// otherwise a message said while the coach works waits its turn on the
  /// phone (NFR-UX-06).
  bool get canSend => !(state.sending && state.side != null);

  /// Whether a new log should wait on the phone: there's no connection,
  /// earlier ones are still waiting and must go first, or the coach is still
  /// working on the last one (the API takes one turn at a time).
  bool get _shouldQueue =>
      !ref.read(onlineProvider) ||
      ref.read(logQueueProvider).items.isNotEmpty ||
      state.sending;

  /// Sends what waited while the coach worked.
  void _sendWaiting() {
    if (ref.mounted &&
        ref.read(onlineProvider) &&
        ref.read(logQueueProvider).items.isNotEmpty) {
      unawaited(flushQueue());
    }
  }

  /// Keeps [log] on the phone and shows it as waiting, last in line, then
  /// tries to send it.
  ///
  /// With [replacing], it's one that was already on its way when it didn't
  /// get through: it takes that one's place in the chat and goes first, ahead
  /// of anything said after it, so the log keeps the order things were said.
  Future<void> _enqueue(
    QueuedLog log,
    ChatItem shown, {
    List<Uint8List> photos = const [],
    ChatItem? replacing,
  }) async {
    if (photos.isNotEmpty) _queuedPhotos[log.id] = photos;
    if (_flushing != null) _flushAgain = true;
    if (replacing != null && _has(replacing)) {
      // Nothing came of it yet, so it's already the last thing said before
      // what waits: it heads the queue where it is.
      _replace(replacing, shown);
    } else {
      state = state.copyWith(items: [...state.items, shown]);
    }
    await ref
        .read(logQueueProvider.notifier)
        .add(log, photos: photos, first: replacing != null);
    if (ref.read(onlineProvider)) unawaited(flushQueue());
  }

  bool _has(ChatItem item) => state.items.any((i) => i.key == item.key);

  /// Logs a favourite straight away (FR-FOOD-09), or with no connection keeps
  /// it on the phone to log later (NFR-UX-06). [summary] is what its card
  /// says, like "Logged Flat white". Throws when the server refuses it.
  Future<void> logFavourite(
    Favourite favourite,
    DateTime day,
    String summary, {
    String Function(String entry)? summaryOf,
  }) async {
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
        // A tap on a food reads as the day's entry of it: "2 × Latte" (D76).
        final entry = favourite.kind == FavouriteKind.food
            ? result.entries?.firstOrNull?.description
            : null;
        logged(
          entry != null && summaryOf != null ? summaryOf(entry) : summary,
          result,
        );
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

  /// Logs queued online only because the coach was busy: no "synced" toast
  /// for them, since they never waited on the phone.
  final _behindCoach = <String>{};

  /// Whether more was queued while a flush ran, so a flush that was just
  /// finishing runs once more for it.
  var _flushAgain = false;

  /// How often each queued log has failed for a reason other than the
  /// connection, so one the server keeps refusing doesn't hold up the rest.
  final _attempts = <String, int>{};

  /// How often each queued log has found the coach still working on it, so
  /// the wait before the next try grows.
  final _busy = <String, int>{};

  /// The next try at one the coach is still working on.
  Timer? _busyRetry;

  /// Tries for a log the coach is still working on before it counts as a
  /// failed try: about a quarter of an hour, far longer than any turn runs.
  static const _maxBusyTries = 30;

  /// Sends what's waiting on the phone, oldest first (NFR-UX-06). Safe to
  /// call any time: it stops at the first that can't go yet, and at a
  /// question from the coach, which the rest wait behind.
  Future<void> flushQueue() {
    if (_flushing case final running?) return running;
    _flushAgain = false;
    return _flushing = _flushQueue().whenComplete(() {
      _flushing = null;
      // Something added as the last one went would otherwise wait for the
      // next reconnect.
      if (_flushAgain && ref.mounted && _readyToSend) unawaited(flushQueue());
    });
  }

  Future<void> _flushQueue() async {
    final queue = ref.read(logQueueProvider.notifier);
    final run = _FlushRun();
    try {
      while (ref.mounted && _readyToSend) {
        final log = ref.read(logQueueProvider).items.first;
        if (log.kind != QueuedKind.favourite && state.conversationId == null) {
          await open(flush: false);
          if (state.conversationId == null) break;
        }
        if (!await _flushOne(log, queue, run)) break;
      }
    } finally {
      if (ref.mounted) queue.sending(run.busy);
    }
    if (!ref.mounted) return;
    if (run.sent > 0) ref.read(entriesChangedProvider.notifier).changed();
    if (run.synced > 0) _signals.add(Synced(run.synced));
    if (run.reload) await open(flush: false);
  }

  /// Sends [log], the first waiting, and counts it in [run]. False when the
  /// rest must wait: a question came back, the coach is still on it, or it
  /// couldn't go yet.
  Future<bool> _flushOne(QueuedLog log, LogQueue queue, _FlushRun run) async {
    queue.sending(log.id);
    try {
      final outcome = await _sendQueued(log);
      _forget(log, queue);
      run.sent++;
      if (!_behindCoach.remove(log.id)) run.synced++;
      run.reload = run.reload || outcome.reload;
      return !outcome.waiting;
    } on Object catch (error) {
      if (_stillWorking(error) && _waitForCoach(log)) {
        // It reached the server, and the coach is still on it: it shows
        // as on its way, and the next try finds it done.
        run.busy = log.id;
        return false;
      }
      queue.sending(null);
      if (_waits(log, error)) return false;
      // Refused for good: it's shown as failed, with Try again and Remove.
      queue.remove(log.id);
      _attempts.remove(log.id);
      _failQueued(log, error);
      return true;
    }
  }

  /// Nothing holds the queue up: no question waiting for an answer, nothing
  /// with the coach, and no photo or back-fill conversation going on.
  bool get _readyToSend =>
      ref.read(logQueueProvider).items.isNotEmpty &&
      state.openQuestion == null &&
      !state.sending &&
      state.side == null;

  /// Takes a log that went off the queue.
  void _forget(QueuedLog log, LogQueue queue) {
    queue.remove(log.id);
    _queuedPhotos.remove(log.id);
    _attempts.remove(log.id);
    _busy.remove(log.id);
  }

  /// Whether [error] means the message reached the server and the coach is
  /// still working on it: the answer was slow to come, or the server says
  /// it's still on the last message. Neither is a failure.
  static bool _stillWorking(Object error) {
    if (error is DioException &&
        error.type == DioExceptionType.receiveTimeout) {
      return true;
    }
    final problem = ApiProblem.from(error);
    return problem.status == 409 && problem.reason == turnRunning;
  }

  /// The server's reason for a message sent while the last turn still runs.
  static const turnRunning = 'TURN_RUNNING';

  /// Whether a message that didn't get a reply goes again: there's no
  /// connection, or the coach is still working on it.
  static bool _goesAgain(Object error) =>
      _stillWorking(error) ||
      ApiProblem.from(error).kind == ApiProblemKind.offline;

  /// Waits for the coach to finish [log] and tries it again, sooner at
  /// first, then every half minute. Its id means the try after the coach is
  /// done logs nothing twice: it reloads the chat with the reply instead.
  /// False once it has waited far longer than a turn runs.
  bool _waitForCoach(QueuedLog log) {
    final tries = (_busy[log.id] ?? 0) + 1;
    _busy[log.id] = tries;
    if (tries > _maxBusyTries) return false;
    _busyRetry?.cancel();
    _busyRetry = Timer(Duration(seconds: min(30, 3 * tries)), () {
      if (ref.mounted) unawaited(flushQueue());
    });
    return true;
  }

  /// Whether a queued log that didn't go waits to be tried again, by the
  /// rule every queue shares ([ApiProblem.queued], D80): always while
  /// there's no connection, and for [_maxServerTries] tries when the server
  /// has trouble or is busy, which covers a cold start or a short outage as
  /// the retries back off. Past that, or when the server turned it down, it
  /// shows as failed, with Try again.
  bool _waits(QueuedLog log, Object error) {
    final problem = ApiProblem.from(error);
    if (problem.kind == ApiProblemKind.offline) return true;
    final tries = (_attempts[log.id] ?? 0) + 1;
    _attempts[log.id] = tries;
    return problem.queued == QueuedAnswer.retry && tries < _maxServerTries;
  }

  /// Tries when the server has trouble before a log shows as failed. With
  /// the sync runner backing off from 10 seconds to 2 minutes, about ten
  /// minutes in all.
  static const _maxServerTries = 8;

  /// Sends one queued log, and puts what came of it after it in the chat.
  Future<_Sent> _sendQueued(QueuedLog log) => switch (log.kind) {
    QueuedKind.favourite => _sendFavourite(log),
    QueuedKind.message => _sendMessage(log),
    QueuedKind.photos => _sendPhotos(log),
  };

  /// A favourite tapped while offline: logged as it is, with no AI call.
  Future<_Sent> _sendFavourite(QueuedLog log) async {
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
    final card = AppliedCard(shown?.key ?? _nextKey++, applied, byTap: true);
    shown == null ? _add([card]) : _replace(shown, card);
    return (waiting: false, reload: false);
  }

  /// A message: the coach's reply follows it, as for one sent live.
  Future<_Sent> _sendMessage(QueuedLog log) async {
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
    if (turn.duplicate) {
      // Already logged, by a try that took too long to answer: the chat is
      // loaded again to show the coach's reply, and a question in it holds
      // the rest of the queue.
      ref.read(logQueueProvider.notifier).remove(log.id);
      await open(flush: false);
      return (waiting: state.openQuestion != null, reload: false);
    }
    _follow(turn);
    _after(said, turn);
    return (waiting: turn.waiting, reload: false);
  }

  /// Photos, in a conversation of their own: one that asks a question goes
  /// on as the side conversation until it's answered.
  Future<_Sent> _sendPhotos(QueuedLog log) async {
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
    final sent = PhotosSent(shown?.key ?? _nextKey++, photos, text: log.text);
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
          conversationId: _current ?? said.conversationId,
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
    _problem(ProblemKind.logFailed, error);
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
    if (photos.isEmpty || !canSend) return;
    final clientId = TrainingIds.next();
    final saidAt = _now();
    Future<void> queue(int key, {ChatItem? replacing}) => _enqueue(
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
      replacing: replacing,
    );
    if (_shouldQueue) {
      _closeQuestions();
      await queue(_nextKey++);
      return;
    }
    final sent = PhotosSent(_nextKey++, photos, text: text);
    _closeQuestions();
    _add([sent]);
    state = state.copyWith(sending: true);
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
      if (_goesAgain(error)) {
        // Waits on the phone, first in line; its id means photos that did
        // reach the server log once.
        if (ref.read(onlineProvider)) _behindCoach.add(clientId);
        _problem(ProblemKind.logRetry, error);
        await queue(sent.key, replacing: sent);
      } else {
        _problem(ProblemKind.logFailed, error);
        _replace(sent, PhotosSent(sent.key, photos, text: text, failed: error));
      }
    } finally {
      state = state.copyWith(sending: false);
    }
    _sendWaiting();
  }

  /// A log that failed or had to go again, reported so the owner sees it
  /// without being told (FR-ADM-15). Never what was typed.
  void _problem(ProblemKind kind, Object? error, {String? message}) {
    final problem = error is DioException ? error : null;
    ProblemReporter.report(
      kind,
      error: problem == null ? error : null,
      method: problem?.requestOptions.method,
      route: problem?.requestOptions.path,
      status: problem?.response?.statusCode,
      message:
          message ??
          (problem == null ? null : 'DioException ${problem.type.name}'),
    );
  }

  /// Sends photos that didn't get through again.
  Future<void> retryPhotos(PhotosSent failed) async {
    _problem(ProblemKind.logRetry, failed.failed, message: 'Try again pressed');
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
    if (!canSend) return;
    _problem(ProblemKind.logRetry, failed.failed, message: 'Try again pressed');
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
  void _markNoReply(PersonSaid said, String conversationId) {
    final at = state.items.indexWhere((item) => item.key == said.key);
    if (at < 0) return;
    // Its reply, up to what's waiting to go after it.
    final end = _queuedFrom(at + 1);
    final after = state.items.sublist(at + 1, end);
    if (!_onlyErrors(after)) return;
    state = state.copyWith(
      items: [
        ...state.items.sublist(0, at),
        PersonSaid(
          said.key,
          said.text,
          failed: NoReply(after.whereType<Notice>().last.text),
          conversationId: conversationId,
        ),
        ...after.whereType<CareAlert>(),
        ...state.items.sublist(end),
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
    _add([said]);
    state = state.copyWith(sending: true);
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
      _problem(ProblemKind.logFailed, error);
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
  /// Another tap on a food changes the day's one entry of it (D76), so its
  /// card takes the place of the earlier tap's card for that entry rather
  /// than reading as a second thing logged.
  void logged(String summary, EntryChangeResult result) {
    final applied = CoachApplied(
      kind: 'entries_logged',
      summary: summary,
      changesetId: result.changesetId,
      entries: result.entries ?? const [],
    );
    final ids = {for (final entry in applied.entries) ?entry.id};
    if (ids.isNotEmpty) {
      state = state.copyWith(
        items: [
          for (final item in state.items)
            if (!(item is AppliedCard &&
                item.byTap &&
                !item.undone &&
                item.applied.entries.any((e) => ids.contains(e.id))))
              item,
        ],
      );
    }
    _add([AppliedCard(_nextKey++, applied, byTap: true)]);
    _signals.add(Saved(applied, undoSeconds: result.undoSeconds));
  }

  /// Deletes an entry from a food's chip (D76); the screen shows the toast,
  /// with Undo. Shows nothing when it couldn't.
  Future<void> deleteEntry(String entryId, String message) async {
    try {
      final result = await ref
          .read(apiProvider)
          .entries
          .deleteEntriesById(id: entryId);
      ref.read(entriesChangedProvider.notifier).changed();
      changed(message, [?result.changesetId], undoSeconds: result.undoSeconds);
    } on Object {
      return;
    }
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
  }) => [
    for (final event in events) ?_itemFor(event, live: live, replay: replay),
  ];

  /// The chat item for one event, if it shows as one; see [_itemsFor].
  ChatItem? _itemFor(
    CoachEvent event, {
    required bool live,
    required bool replay,
  }) => switch (event.type) {
    CoachEventType.text => _said(event.text),
    CoachEventType.applied => _applied(event.applied, live: live),
    CoachEventType.question ||
    CoachEventType.confirm => _asked(event.question, live || replay),
    CoachEventType.navigate => _navigate(event.navigation, live: live),
    CoachEventType.handoff => _handoffItem(event, live: live),
    CoachEventType.alert => _alert(event.alert),
    CoachEventType.error => Notice(
      _nextKey++,
      NoticeKind.error,
      text: event.text,
    ),
    CoachEventType.status ||
    CoachEventType.delta ||
    CoachEventType.done ||
    CoachEventType.unknown => null,
  };

  ChatItem? _applied(CoachApplied? applied, {required bool live}) =>
      applied == null ? null : _appliedItem(applied, live: live);

  /// A prompt to seek care. Part of the chat, not a toast: it shows live,
  /// from the history and for a log that waited on the phone alike.
  ChatItem? _alert(MedicalAlert? alert) =>
      alert == null ? null : CareAlert(_nextKey++, alert);

  /// The coach's words, unless there are none.
  ChatItem? _said(String? text) =>
      text == null || text.isEmpty ? null : CoachSaid(_nextKey++, text);

  /// A question, while [open]. From the history, only the pending question
  /// is still open; it's added separately.
  ChatItem? _asked(CoachQuestion? question, bool open) =>
      question == null || !open ? null : QuestionAsked(_nextKey++, question);

  /// A screen the coach opens, [live] only. It shows nothing in the chat.
  ChatItem? _navigate(CoachNavigation? navigation, {required bool live}) {
    if (navigation != null && live) _signals.add(OpenScreen(navigation));
    return null;
  }

  /// A save's card, or a proposed draft. [live], it also shows the toast or
  /// opens the draft, and ends a photo or back-fill conversation that's done.
  ChatItem _appliedItem(CoachApplied applied, {required bool live}) {
    if (applied.draftId case final draftId?) {
      final item = DraftProposed(_nextKey++, draftId, applied.summary);
      if (live) {
        // The photo or back-fill has done its job.
        state = state.copyWith(endSide: true);
        _signals.add(OpenDraft(draftId));
      }
      return item;
    }
    final item = AppliedCard(_nextKey++, applied);
    if (live) {
      _signals.add(Saved(applied));
      // A photo's items save straight away, and that's its job done.
      if (state.side?.task == SideTask.photo) {
        state = state.copyWith(endSide: true);
      }
    }
    return item;
  }

  /// A hand-off: a back-fill carries on here once the turn is over, a
  /// question for the coach opens Coach, and anything else is said in words.
  ChatItem? _handoffItem(CoachEvent event, {required bool live}) {
    if (event.handoffTask == 'backfill' && live) {
      _handoff = event.handoffInput ?? '';
      return null;
    }
    if (event.handoffTask == 'ask') {
      return Notice(
        _nextKey++,
        NoticeKind.askCoach,
        text: event.handoffInput ?? '',
      );
    }
    return Notice(_nextKey++, NoticeKind.handoff);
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

  /// Adds what was said or came of it, in the order it happened: before
  /// anything still waiting to go, which stays at the end, in its own order.
  void _add(List<ChatItem> items) {
    if (items.isEmpty) return;
    final at = _queuedFrom(0);
    state = state.copyWith(
      items: [
        ...state.items.sublist(0, at),
        ...items,
        ...state.items.sublist(at),
      ],
    );
  }

  /// Where the logs waiting to go begin, from [start]: the first one at or
  /// after it, or the end of the chat.
  int _queuedFrom(int start) {
    for (var i = start; i < state.items.length; i++) {
      if (_isQueued(state.items[i])) return i;
    }
    return state.items.length;
  }

  static bool _isQueued(ChatItem item) => switch (item) {
    PersonSaid(:final queuedId) => queuedId != null,
    PhotosSent(:final queuedId) => queuedId != null,
    FavouriteQueued() => true,
    _ => false,
  };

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
