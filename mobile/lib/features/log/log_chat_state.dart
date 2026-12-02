/// The Log chat's state, and the one-off signals the screen acts on.
library;

import 'conversation.dart';
import 'log_chat_items.dart';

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
