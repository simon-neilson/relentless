import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../shell/app_tab.dart';
import '../shell/goals_layout.dart';
import 'chat_item.dart';
import 'chat_widgets.dart';
import 'composer.dart';
import 'day_data.dart';
import 'draft_review_sheet.dart';
import 'favourites.dart';
import 'log_chat.dart';
import 'log_date.dart';
import 'log_features.dart';
import 'log_navigation.dart';
import 'log_settings.dart';
import 'speech.dart';
import 'toast_area.dart';
import 'undo.dart';
import 'voice_session.dart';
import 'voice_widgets.dart';

/// Whether the floating type-or-talk button shows. Tests turn it on.
final universalInputEnabledProvider = Provider<bool>(
  (ref) => LogFeatures.universalInput,
);

/// Counts the dialogs and sheets open in any navigator, so the floating
/// button hides under them. The router gives each navigator one of these.
class QuickLogObserver extends NavigatorObserver {
  /// Dialogs, sheets and menus open now, across every navigator.
  static final popups = ValueNotifier(0);

  @override
  void didPush(Route<dynamic> route, Route<dynamic>? previousRoute) {
    if (route is PopupRoute) popups.value++;
  }

  @override
  void didPop(Route<dynamic> route, Route<dynamic>? previousRoute) {
    if (route is PopupRoute) popups.value = (popups.value - 1).clamp(0, 999);
  }

  @override
  void didRemove(Route<dynamic> route, Route<dynamic>? previousRoute) =>
      didPop(route, previousRoute);
}

/// The type-or-talk bar everywhere (FR-NLI-01): a floating mic-and-compose
/// button over every tab but Log, and over the screens above them. It opens
/// a compact composer that sends to today's chat with what's on screen
/// (FR-NLI-04). Wrap the signed-in shell in it.
class UniversalInput extends ConsumerStatefulWidget {
  const UniversalInput({super.key, required this.child});

  final Widget child;

  @override
  ConsumerState<UniversalInput> createState() => _UniversalInputState();
}

class _UniversalInputState extends ConsumerState<UniversalInput> {
  OverlayEntry? _entry;
  GoRouter? _router;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_entry != null || !ref.read(universalInputEnabledProvider)) return;
    // The shell starts with nothing over it; a count left from before (a
    // signed-out session, or a test) is stale.
    QuickLogObserver.popups.value = 0;
    final router = _router = GoRouter.of(context);
    _overlay = Overlay.of(context, rootOverlay: true);
    final entry = _entry = OverlayEntry(builder: _button);
    router.routerDelegate.addListener(_routeChanged);
    QuickLogObserver.popups.addListener(entry.markNeedsBuild);
    _raise();
  }

  OverlayState? _overlay;

  /// A screen pushed over the shell goes on top of the overlay, so the
  /// button moves back above it.
  void _routeChanged() {
    _entry?.markNeedsBuild();
    _raise();
  }

  /// Puts the button on top of every screen the root navigator shows, after
  /// the navigator has placed the screens.
  void _raise() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      final entry = _entry;
      final overlay = _overlay;
      if (!mounted || entry == null || overlay == null) return;
      if (entry.mounted) entry.remove();
      overlay.insert(entry);
    });
  }

  @override
  void dispose() {
    final entry = _entry;
    if (entry != null) {
      _router?.routerDelegate.removeListener(_routeChanged);
      QuickLogObserver.popups.removeListener(entry.markNeedsBuild);
      if (entry.mounted) entry.remove();
      entry.dispose();
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    ref.listen(goalsLayoutProvider, (_, _) => _entry?.markNeedsBuild());
    return widget.child;
  }

  /// Where the top screen is, pushed ones included (the URL leaves them out).
  String get _path {
    try {
      return _router?.state.matchedLocation ?? '';
    } on Object {
      return '';
    }
  }

  Widget _button(BuildContext context) {
    // The Log tab has the full composer; dialogs and sheets cover it.
    if (_path == AppRoutes.log ||
        QuickLogObserver.popups.value > 0 ||
        hidesQuickLog(_path)) {
      return const SizedBox.shrink();
    }
    // In the Goals layout the bar's ＋ does its job wherever the bar shows
    // (FR-NLI-11).
    if (ref.read(goalsLayoutProvider) && underTheBar(_path)) {
      return const SizedBox.shrink();
    }
    final l10n = AppLocalizations.of(context);
    return Positioned(
      right: TokenLayout.screenPaddingX,
      bottom: systemBarInset(context) + 88,
      child: RoundGradientButton(
        icon: LucideIcons.mic,
        tooltip: l10n.quickLogOpen,
        size: 56,
        onPressed: () => openQuickLog(this.context, ref),
      ),
    );
  }
}

/// Opens the quick log over the screen on top (FR-NLI-01, FR-NLI-11), with
/// what's on screen as context (FR-NLI-04), then goes where it asks: the
/// full Log chat, or a coach screen.
Future<void> openQuickLog(BuildContext context, WidgetRef ref) async {
  unawaited(HapticFeedback.selectionClick());
  final router = GoRouter.of(context);
  String path;
  try {
    path = router.state.matchedLocation;
  } on Object {
    path = '';
  }
  final screen = screenContext(path, ref.read(clockProvider));
  // The day view's route keeps the day it opened on; swiping moves on.
  if (screen['screen'] == 'day') {
    if (ref.read(shownDayProvider) case final day?) {
      screen['date'] = isoDate(day);
    }
  }
  final shown = await showAppSheet<CoachNavigationRequest>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    useRootNavigator: true,
    builder: (_) =>
        QuickLogSheet(screen: screen, add: ref.read(goalsLayoutProvider)),
  );
  if (shown == null || !context.mounted) return;
  switch (shown) {
    case OpenLog(:final start):
      router.go(start == null ? AppRoutes.log : AppRoutes.logStart(start));
    case OpenCoachScreen(:final signal):
      openCoachScreen(context, signal.navigation);
  }
}

/// Whether [path] is one of the bottom bar's tabs, or a screen inside one,
/// so the bar shows under it.
bool underTheBar(String path) => AppTab.values.any(
  (tab) => path == tab.path || path.startsWith('${tab.path}/'),
);

/// Screens whose own buttons sit where the floating button would: the live
/// session, the camera, and the tour.
bool hidesQuickLog(String path) =>
    path.startsWith('/train-session/') ||
    path == AppRoutes.bodyPhotoCamera ||
    path == AppRoutes.tour;

/// What's on screen at [path], for the coach (FR-NLI-04): the tab's name, or
/// the screen with its day.
Map<String, Object?> screenContext(String path, DateTime Function() clock) {
  final segments = Uri.parse(path).pathSegments;
  final today = isoDate(todayBy(clock));
  return switch (segments) {
    ['log', 'day', final date, 'history'] => {
      'screen': 'history',
      'date': date,
    },
    ['log', 'day', final date] => {'screen': 'day', 'date': date},
    ['log', 'drafts', ...] => {'screen': 'drafts', 'date': today},
    ['log', 'library'] => {'screen': 'library', 'date': today},
    ['log', 'measurement-types'] => {
      'screen': 'measurement_types',
      'date': today,
    },
    ['profile', 'coach', ...] => {'screen': 'your_coach', 'date': today},
    [final first, ...] => {'screen': first, 'date': today},
    [] => {'screen': 'today', 'date': today},
  };
}

/// What the sheet asks for once it's closed.
sealed class CoachNavigationRequest {
  const CoachNavigationRequest();
}

final class OpenLog extends CoachNavigationRequest {
  const OpenLog({this.start});

  /// What the Log should start, such as the camera ([LogStart.photo]).
  final String? start;
}

final class OpenCoachScreen extends CoachNavigationRequest {
  const OpenCoachScreen(this.signal);

  final OpenScreen signal;
}

/// The compact composer (text and voice) over any screen. It sends to today's
/// chat with [screen] as context, and shows what comes back inline:
/// confirmations with Undo, questions and confirms. "Open in Log" goes to
/// the full chat.
class QuickLogSheet extends ConsumerStatefulWidget {
  const QuickLogSheet({super.key, required this.screen, this.add = false});

  final Map<String, Object?> screen;

  /// The Goals layout's Add (FR-NLI-11): the mic, Photo, Type, Measure and
  /// Again across the top.
  final bool add;

  @override
  ConsumerState<QuickLogSheet> createState() => _QuickLogSheetState();
}

class _QuickLogSheetState extends ConsumerState<QuickLogSheet> {
  final _text = TextEditingController();
  final _textFocus = FocusNode();

  /// The sheet's own Scaffold, under its own messenger, so toasts show in
  /// the sheet rather than behind it.
  final _scaffold = GlobalKey<ScaffoldState>();
  late final StreamSubscription<LogSignal> _signals;
  late final _voice = VoiceSession(
    recogniser: ref.read(speechRecogniserProvider),
    pause: () => Duration(milliseconds: _settings.voicePauseMs),
    onHeard: _heard,
  );

  /// Items from before the sheet opened stay in the Log tab.
  late final int _firstKey;

  LogChatController get _chat => ref.read(logChatProvider.notifier);

  LogSettings get _settings =>
      ref.read(logSettingsProvider).value ?? const LogSettings();

  @override
  void initState() {
    super.initState();
    _firstKey = ref
        .read(logChatProvider)
        .items
        .fold(-1, (last, item) => item.key > last ? item.key : last);
    _signals = _chat.signals.listen(_onSignal);
  }

  @override
  void dispose() {
    _signals.cancel();
    unawaited(_voice.cancel());
    _voice.dispose();
    _text.dispose();
    _textFocus.dispose();
    super.dispose();
  }

  void _onSignal(LogSignal signal) {
    if (!mounted) return;
    switch (signal) {
      case Saved(:final applied, :final undoSeconds):
        ref.read(entriesChangedProvider.notifier).changed();
        unawaited(HapticFeedback.lightImpact());
        final context = _scaffold.currentContext;
        if (context == null) return;
        showUndoToast(
          context,
          ref,
          message: applied.summary,
          changesetId: applied.changesetId,
          seconds: undoSeconds ?? _settings.undoSeconds,
        );
      case Changed(:final message, :final changesetIds, :final undoSeconds):
        final context = _scaffold.currentContext;
        if (context == null) return;
        showUndoToast(
          context,
          ref,
          message: message,
          changesetId: changesetIds.lastOrNull,
          changesetIds: changesetIds,
          seconds: undoSeconds ?? _settings.undoSeconds,
        );
      case Synced():
        // The sync pill says so; the sheet stays out of the way.
        break;
      case OpenScreen():
        Navigator.of(context).pop(OpenCoachScreen(signal));
      case OpenDraft(:final draftId):
        unawaited(showDraftReview(context, draftId));
    }
  }

  void _heard(String words) {
    if (!mounted) return;
    if (_settings.voiceAutoSend && _chat.canSend) {
      voiceCue(sent: true);
      _send(words);
      return;
    }
    _text.text = words;
  }

  /// Logs a favourite on the shown day, with no AI call (FR-FOOD-09).
  Future<void> _logFavourite(Favourite favourite) async {
    final l10n = AppLocalizations.of(context);
    try {
      await _chat.logFavourite(
        favourite,
        ref.read(logDateProvider),
        l10n.logLoggedFavourite(favourite.described),
        summaryOf: l10n.logLoggedFavourite,
      );
    } on Object catch (error) {
      final context = _scaffold.currentContext;
      if (context == null || !context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  void _send(String text) {
    if (text.trim().isEmpty || !_chat.canSend) return;
    _text.clear();
    unawaited(_chat.send(text, screen: widget.screen));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final chat = ref.watch(logChatProvider);
    ref.watch(logSettingsProvider);
    final items = foldProcessed([
      for (final item in chat.items)
        if (item.key > _firstKey) item,
    ]);
    final children = [
      for (final item in items)
        ChatItemTile(key: ValueKey(item.key), item: item),
      if (chat.sending) const CoachThinking(),
    ];

    final height = MediaQuery.sizeOf(context).height;
    // Compact: a little over half the screen. The sheet makes room for the
    // keyboard below it (showAppSheet).
    return SizedBox(
      // Add's buttons take room of their own.
      height: height * (widget.add ? 0.7 : 0.55),
      child: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s16,
              TokenSpace.s8,
              0,
            ),
            child: Row(
              children: [
                const CoachBadge(),
                const SizedBox(width: TokenSpace.s10),
                Expanded(
                  child: Text(l10n.quickLogTitle, style: TokenText.title),
                ),
                TextButton(
                  onPressed: () => Navigator.of(context).pop(const OpenLog()),
                  child: Text(l10n.quickLogOpenInLog),
                ),
              ],
            ),
          ),
          if (widget.add)
            _AddHeader(
              onMic: LogFeatures.voice ? _voice.start : null,
              onPhoto: LogFeatures.photos
                  ? () =>
                        Navigator.of(context)
                            .pop(const OpenLog(start: LogStart.photo))
                  : null,
              onType: _textFocus.requestFocus,
              onMeasure: () {
                _text.text = l10n.logMeasurementPrefill;
                _text.selection = TextSelection.collapsed(
                  offset: _text.text.length,
                );
                _textFocus.requestFocus();
              },
              onFavourite: _logFavourite,
            ),
          Expanded(
            child: ToastArea(
              scaffoldKey: _scaffold,
              child: ListView.separated(
                reverse: true,
                padding: const EdgeInsets.fromLTRB(
                  TokenLayout.screenPaddingX,
                  TokenSpace.s12,
                  TokenLayout.screenPaddingX,
                  TokenSpace.s8,
                ),
                itemCount: children.length,
                separatorBuilder: (_, _) =>
                    const SizedBox(height: TokenSpace.s12),
                itemBuilder: (_, index) =>
                    children[children.length - 1 - index],
              ),
            ),
          ),
          if (LogFeatures.voice) ListeningPanel(session: _voice),
          Composer(
            controller: _text,
            focusNode: _textFocus,
            onSend: _send,
            sending: chat.sending && chat.side != null,
            mic: LogFeatures.voice ? MicButton(session: _voice) : null,
          ),
        ],
      ),
    );
  }
}

/// The top of Add in the Goals layout (FR-NLI-11): the mic, largest, which
/// starts listening on a tap; Photo, Type and Measure; then Again, your
/// favourites a tap each, shown only when you have some.
class _AddHeader extends StatelessWidget {
  const _AddHeader({
    required this.onMic,
    required this.onPhoto,
    required this.onType,
    required this.onMeasure,
    required this.onFavourite,
  });

  final VoidCallback? onMic;
  final VoidCallback? onPhoto;
  final VoidCallback onType;
  final VoidCallback onMeasure;
  final ValueChanged<Favourite> onFavourite;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget action(Key key, IconData icon, String label, VoidCallback? onTap) =>
        Expanded(
          child: TextButton(
            key: key,
            onPressed: onTap,
            style: TextButton.styleFrom(
              foregroundColor: TokenColors.textPrimary,
              minimumSize: const Size.fromHeight(TokenLayout.minTouchTarget),
            ),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(icon, size: 22),
                const SizedBox(height: TokenSpace.s4),
                Text(label, style: TokenText.caption),
              ],
            ),
          ),
        );
    return Column(
      key: const ValueKey('addHeader'),
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s12,
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
          ),
          child: Row(
            children: [
              if (onMic case final onMic?) ...[
                Semantics(
                  button: true,
                  label: l10n.addSpeak,
                  excludeSemantics: true,
                  child: SizedBox.square(
                    dimension: 64,
                    child: IconButton.filled(
                      key: const ValueKey('addMic'),
                      onPressed: onMic,
                      iconSize: 28,
                      style: IconButton.styleFrom(
                        backgroundColor: TokenColors.accentBlue,
                        foregroundColor: TokenColors.textPrimary,
                      ),
                      icon: const Icon(LucideIcons.mic),
                    ),
                  ),
                ),
                const SizedBox(width: TokenSpace.s12),
              ],
              if (onPhoto case final onPhoto?)
                action(
                  const ValueKey('addPhoto'),
                  LucideIcons.camera,
                  l10n.addPhoto,
                  onPhoto,
                ),
              action(
                const ValueKey('addType'),
                LucideIcons.keyboard,
                l10n.addType,
                onType,
              ),
              action(
                const ValueKey('addMeasure'),
                LucideIcons.ruler,
                l10n.addMeasure,
                onMeasure,
              ),
            ],
          ),
        ),
        FavouritesRow(onTap: onFavourite),
      ],
    );
  }
}
