import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/stuck_watch.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/sync_pill.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../auth/demo_account.dart';
import '../reminders/reminder_offer.dart';
import '../today/goals_data.dart' show tickHabit;
import '../today/today_data.dart' show currentDayProvider;
import 'chat_item.dart';
import 'chat_widgets.dart';
import 'composer.dart';
import 'draft_review_sheet.dart';
import 'day_data.dart';
import 'favourites.dart';
import 'backfill.dart';
import 'gaps.dart';
import 'log_chat.dart';
import 'log_date.dart';
import 'log_features.dart';
import 'log_navigation.dart';
import 'log_settings.dart';
import 'photos.dart';
import 'speech.dart';
import 'toast_area.dart';
import 'undo.dart';
import 'voice_session.dart';
import 'voice_widgets.dart';
import '../../ui/slow_load_note.dart';

/// The Log tab: a chat with the coach (§7.4 Log, FR-NLI-01, FR-NLI-03,
/// FR-NLI-06). Say what you had or did, for today or any day the date chip
/// picks; what's saved comes back as cards you can edit or undo, and
/// questions come as native controls.
class LogScreen extends ConsumerStatefulWidget {
  const LogScreen({super.key, this.start, this.habitGoal, this.habitName});

  /// Something to start as the tab opens, from a reminder: a [LogStart].
  final String? start;

  /// With [LogStart.habit]: the habit goal to offer to tick, and its name.
  final String? habitGoal;
  final String? habitName;

  @override
  ConsumerState<LogScreen> createState() => _LogScreenState();
}

class _LogScreenState extends ConsumerState<LogScreen> {
  final _text = TextEditingController();
  final _textFocus = FocusNode();

  /// The chat's own scaffold, so toasts show above the composer, not on it.
  final _toasts = GlobalKey<ScaffoldState>();
  late final StreamSubscription<LogSignal> _signals;
  late final _voice = VoiceSession(
    recogniser: ref.read(speechRecogniserProvider),
    pause: () => Duration(milliseconds: _settings.voicePauseMs),
    onHeard: _heard,
  );

  /// Photos to send with the next message (FR-FOOD-04).
  List<Uint8List> _photos = const [];

  /// The unlogged day the person put the prompt away for.
  DateTime? _gapDismissed;

  /// The last day of the backfillable gap the person put away (FR-BACK-08).
  String? _backfillDismissed;

  LogChatController get _chat => ref.read(logChatProvider.notifier);

  /// Where toasts go: over the chat, just above the composer.
  BuildContext get _toastContext => _toasts.currentContext ?? context;

  @override
  void initState() {
    super.initState();
    _signals = _chat.signals.listen(_onSignal);
    _startFrom(widget.start);
  }

  @override
  void didUpdateWidget(LogScreen old) {
    super.didUpdateWidget(old);
    if (widget.start != old.start) _startFrom(widget.start);
  }

  /// A reminder's tap (FR-NOT-01): the measurement reminder readies the
  /// composer, the unlogged-day one offers the back-fill of those days, and
  /// one of the user's own tied to a habit offers to tick it (FR-NOT-03).
  void _startFrom(String? start) {
    if (start == null) return;
    final habitGoal = widget.habitGoal;
    final habitName = widget.habitName ?? '';
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      if (!mounted) return;
      // Back to the plain tab, so the next reminder starts it again.
      context.go(AppRoutes.log);
      switch (start) {
        case LogStart.measurement:
          _text.text = AppLocalizations.of(context).logMeasurementPrefill;
          _textFocus.requestFocus();
        case LogStart.photo when LogFeatures.photos:
          await _pickPhotos(camera: true);
        case LogStart.backfill:
          final List<DateTime> days;
          try {
            days = newestGap(await ref.read(gapsProvider.future));
          } on Object {
            return;
          }
          if (!mounted) return;
          if (days.length == 1) {
            _fillDay(days.first);
          } else if (days.isNotEmpty) {
            await _fillRun(days);
          }
        case LogStart.habit when habitGoal != null:
          await _offerHabit(habitGoal, habitName);
      }
    });
  }

  /// Ticks the habit for the log day, if the person says so.
  Future<void> _offerHabit(String goalId, String name) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(_toastContext);
    final tick = await showReminderOffer(
      context,
      title: name,
      body: l10n.logHabitReady,
      action: l10n.logHabitTick,
    );
    if (!tick || !mounted) return;
    try {
      await tickHabit(
        ref,
        goalId: goalId,
        date: isoDate(ref.read(currentDayProvider)),
        done: true,
      );
      unawaited(HapticFeedback.lightImpact());
      messenger.showSnackBar(
        SnackBar(content: Text(l10n.logHabitTicked(name))),
      );
    } on Object {
      messenger.showSnackBar(SnackBar(content: Text(l10n.goalTickFailed)));
    }
  }

  @override
  void dispose() {
    _signals.cancel();
    unawaited(_voice.cancel());
    _voice.dispose();
    _textFocus.dispose();
    _text.dispose();
    super.dispose();
  }

  void _onSignal(LogSignal signal) {
    // Only while the Log tab is what's on screen. Elsewhere, the type-or-talk
    // sheet shows the toast or opens the screen.
    if (!mounted ||
        !TickerMode.valuesOf(context).enabled ||
        ModalRoute.of(context)?.isCurrent == false) {
      return;
    }
    switch (signal) {
      case Saved(:final applied, :final undoSeconds):
        ref.read(entriesChangedProvider.notifier).changed();
        unawaited(HapticFeedback.lightImpact());
        showUndoToast(
          _toastContext,
          ref,
          message: applied.summary,
          changesetId: applied.changesetId,
          seconds: undoSeconds ?? _settings.undoSeconds,
        );
      case Changed(:final message, :final changesetIds, :final undoSeconds):
        showUndoToast(
          _toastContext,
          ref,
          message: message,
          changesetId: changesetIds.lastOrNull,
          changesetIds: changesetIds,
          seconds: undoSeconds ?? _settings.undoSeconds,
        );
      case Synced(:final count):
        ScaffoldMessenger.of(_toastContext)
          ..hideCurrentSnackBar()
          ..showSnackBar(
            SnackBar(
              content: Text(AppLocalizations.of(context).logSynced(count)),
            ),
          );
      case OpenScreen(:final navigation):
        openCoachScreen(context, navigation);
      case OpenDraft(:final draftId):
        unawaited(showDraftReview(context, draftId));
    }
  }

  LogSettings get _settings =>
      ref.read(logSettingsProvider).value ?? const LogSettings();

  void _send(String text) {
    if (!_chat.canSend) return;
    if (_photos.isNotEmpty) {
      final photos = _photos;
      setState(() => _photos = const []);
      _text.clear();
      unawaited(_chat.sendPhotos(photos, text: text));
      return;
    }
    if (text.trim().isEmpty) return;
    _text.clear();
    unawaited(_chat.send(text));
  }

  /// Takes a photo, or picks up to four from the gallery (FR-FOOD-04).
  Future<void> _pickPhotos({required bool camera}) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final room = 4 - _photos.length;
    if (room <= 0) return;
    try {
      final picked = await ref
          .read(photoPickerProvider)
          .pick(camera: camera, max: room);
      if (!mounted || picked.isEmpty) return;
      setState(() => _photos = [..._photos, ...picked].take(4).toList());
    } on Object {
      messenger.showSnackBar(SnackBar(content: Text(l10n.logPhotoFailed)));
    }
  }

  /// An unlogged day: log to it, with the composer ready (FR-BACK-07).
  void _fillDay(DateTime day) {
    final l10n = AppLocalizations.of(context);
    ref.read(logDateProvider.notifier).set(day);
    _text.text = l10n.gapsPrefill;
    _textFocus.requestFocus();
  }

  /// A run of unlogged days: start a back-fill and say what happened
  /// (FR-BACK-03, FR-BACK-07).
  Future<void> _fillRun(List<DateTime> days) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await _chat.startBackfill();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
      return;
    }
    final format = DateFormat('EEE d MMM');
    _text.text = l10n.gapsRunPrefill(
      format.format(days.first),
      format.format(days.last),
    );
    _textFocus.requestFocus();
  }

  /// The gap prompt: an estimate from the weight change when a gap has one
  /// (FR-BACK-08), otherwise "tell me roughly what happened" (FR-BACK-07).
  Widget _gapPrompt() {
    final estimable = LogFeatures.backfillEstimates
        ? ref.watch(backfillGapsProvider).value ?? const <BackfillGap>[]
        : const <BackfillGap>[];
    if (estimable.isEmpty) {
      return GapsCard(
        dismissed: _gapDismissed,
        onDay: _fillDay,
        onRun: _fillRun,
        onDismiss: (day) => setState(() => _gapDismissed = day),
      );
    }
    final gap = estimable.first;
    if (gap.to == _backfillDismissed) return const SizedBox.shrink();
    return BackfillCard(
      gap: gap,
      onReview: () => _reviewBackfill(gap),
      onTellMe: () {
        final from = parseIsoDate(gap.from!);
        final to = parseIsoDate(gap.to!);
        if (from == to) {
          _fillDay(from);
        } else {
          _fillRun([
            for (
              var d = from;
              !d.isAfter(to);
              d = d.add(const Duration(days: 1))
            )
              d,
          ]);
        }
      },
      onDismiss: () => setState(() => _backfillDismissed = gap.to),
    );
  }

  /// Reviews a gap's estimate; once saved, it shows in the chat like a tap
  /// log, with the Undo toast (FR-BACK-08, FR-HIST-02).
  Future<void> _reviewBackfill(BackfillGap gap) async {
    final l10n = AppLocalizations.of(context);
    final result = await showBackfillReview(context, gap);
    if (result == null || !mounted) return;
    _chat.logged(l10n.backfillSaved(backfillRange(l10n, gap)), result);
  }

  /// What was said: sent straight away, or put in the composer to edit
  /// first when `voice.autoSend` is off (FR-NLI-07).
  void _heard(String words) {
    if (!mounted) return;
    if (_settings.voiceAutoSend && _chat.canSend) {
      voiceCue(sent: true);
      _send(words);
      return;
    }
    _text.value = TextEditingValue(
      text: words,
      selection: TextSelection.collapsed(offset: words.length),
    );
    _textFocus.requestFocus();
  }

  /// The date chip: look at the day, its history, or log to a different
  /// one (FR-BACK-01, FR-BACK-02, FR-HIST-02). Each says what it does, so
  /// looking and logging aren't confused (app review, recommendation 19).
  Future<void> _dayChip() async {
    if (!LogFeatures.dayView) return _pickDay();
    final l10n = AppLocalizations.of(context);
    final day = ref.read(logDateProvider);
    final today = ref.read(currentDayProvider);
    final label = dayLabel(l10n, day, today);
    final choice = await showAppSheet<_DayChoice>(
      context: context,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(LucideIcons.calendarDays),
              title: Text(l10n.logSeeDay(label)),
              subtitle: Text(l10n.logSeeDayBody),
              onTap: () => Navigator.of(context).pop(_DayChoice.look),
            ),
            ListTile(
              leading: const Icon(LucideIcons.history),
              title: Text(l10n.logDayHistory(label)),
              subtitle: Text(l10n.logDayHistoryBody),
              onTap: () => Navigator.of(context).pop(_DayChoice.history),
            ),
            const Divider(height: 1),
            ListTile(
              leading: const Icon(LucideIcons.calendarPlus),
              title: Text(l10n.logAnotherDay),
              subtitle: Text(l10n.logAnotherDayBody),
              onTap: () => Navigator.of(context).pop(_DayChoice.logTo),
            ),
          ],
        ),
      ),
    );
    if (choice == null || !mounted) return;
    switch (choice) {
      case _DayChoice.look:
        await context.push(AppRoutes.logDay(isoDate(day)));
      case _DayChoice.history:
        await context.push(AppRoutes.logDayHistory(isoDate(day)));
      case _DayChoice.logTo:
        await _pickDay();
    }
  }

  Future<void> _pickDay() async {
    // After midnight, before the day ends, the calendar's new day can be
    // picked too.
    final today = todayBy(ref.read(clockProvider));
    final picked = await showDatePicker(
      context: context,
      initialDate: ref.read(logDateProvider),
      firstDate: DateTime(today.year - 5),
      lastDate: today,
      helpText: AppLocalizations.of(context).logPickDayHelp,
    );
    if (picked != null) ref.read(logDateProvider.notifier).set(picked);
  }

  Future<void> _logFavourite(Favourite favourite) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      // With no connection it waits on the phone (NFR-UX-06).
      await _chat.logFavourite(
        favourite,
        ref.read(logDateProvider),
        l10n.logLoggedFavourite(favourite.described),
        summaryOf: l10n.logLoggedFavourite,
      );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final chat = ref.watch(logChatProvider);
    final day = ref.watch(logDateProvider);
    final today = ref.watch(currentDayProvider);
    // Read early, so the undo time is there by the first save.
    ref.watch(logSettingsProvider);

    return SafeArea(
      bottom: false,
      child: Column(
        children: [
          const _Header(),
          if (LogFeatures.library) const LogShortcuts(),
          if (LogFeatures.gaps && chat.side == null) _gapPrompt(),
          Expanded(
            child: ToastArea(scaffoldKey: _toasts, child: _body(l10n, chat)),
          ),
          if (chat.side case final side?)
            StuckWatch(
              // A side conversation can rightly run a while; one up this long
              // was likely left behind (FR-ADM-15).
              what: 'log side banner',
              after: const Duration(minutes: 10),
              child: _SideBanner(side: side, onStop: _chat.endSide),
            ),
          if (LogFeatures.voice) ListeningPanel(session: _voice),
          Composer(
            controller: _text,
            focusNode: _textFocus,
            mic: LogFeatures.voice ? MicButton(session: _voice) : null,
            onCamera: LogFeatures.photos
                ? () => _pickPhotos(camera: true)
                : null,
            onGallery: LogFeatures.photos
                ? () => _pickPhotos(camera: false)
                : null,
            canSendEmpty: _photos.isNotEmpty,
            attachments: _photos.isEmpty
                ? null
                : _PhotoTray(
                    photos: _photos,
                    onRemove: (index) =>
                        setState(() => _photos = [..._photos]..removeAt(index)),
                  ),
            dayLabel: dayLabel(l10n, day, today),
            backDated: day != today,
            onPickDay: _dayChip,
            onSend: _send,
            onFavourite: _logFavourite,
            sending: chat.sending && chat.side != null,
          ),
        ],
      ),
    );
  }

  Widget _body(AppLocalizations l10n, LogChatState chat) {
    if (chat.loading && chat.items.isEmpty) {
      return const LoadingCentre();
    }
    if (chat.loadError case final error? when chat.conversationId == null) {
      return ListView(
        padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
        children: [
          ErrorMessage(ApiProblem.from(error).message(l10n)),
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton(
              onPressed: _chat.open,
              child: Text(l10n.tryAgain),
            ),
          ),
        ],
      );
    }
    final items = foldProcessed(chat.items);
    if (items.isEmpty) return const _Welcome();
    final children = [
      for (final item in items)
        ChatItemTile(key: ValueKey(item.key), item: item),
      if (chat.sending)
        const StuckWatch(what: 'log coach thinking', child: CoachThinking()),
    ];
    // Reversed, so the newest stays at the bottom by the composer.
    return ListView.separated(
      reverse: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
      ),
      itemCount: children.length,
      separatorBuilder: (_, _) => const SizedBox(height: TokenSpace.s12),
      itemBuilder: (_, index) => children[children.length - 1 - index],
    );
  }
}

/// Says the chat is in a photo or back-fill conversation, with Stop.
class _SideBanner extends StatelessWidget {
  const _SideBanner({required this.side, required this.onStop});

  final SideConversation side;
  final VoidCallback onStop;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s4,
        TokenSpace.s8,
        0,
      ),
      child: Row(
        children: [
          Icon(
            side.task == SideTask.backfill
                ? LucideIcons.history
                : LucideIcons.camera,
            size: 16,
            color: TokenColors.accentLight,
          ),
          const SizedBox(width: TokenSpace.s8),
          Expanded(
            child: SectionLabel(
              side.task == SideTask.backfill
                  ? l10n.logBackfillBanner
                  : l10n.logPhotoBanner,
              color: TokenColors.accentLight,
            ),
          ),
          TextButton(onPressed: onStop, child: Text(l10n.logSideStop)),
        ],
      ),
    );
  }
}

/// The photos about to be sent, each with a cross to take it out.
class _PhotoTray extends StatelessWidget {
  const _PhotoTray({required this.photos, required this.onRemove});

  final List<Uint8List> photos;
  final ValueChanged<int> onRemove;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        0,
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
      ),
      child: Row(
        children: [
          for (final (index, photo) in photos.indexed)
            Padding(
              padding: const EdgeInsets.only(right: TokenSpace.s8),
              child: Stack(
                clipBehavior: Clip.none,
                children: [
                  Semantics(
                    image: true,
                    label: l10n.logPhotoNumber(index + 1),
                    child: ClipRRect(
                      borderRadius: BorderRadius.circular(TokenRadius.chip),
                      child: Image.memory(
                        photo,
                        width: 56,
                        height: 56,
                        fit: BoxFit.cover,
                        excludeFromSemantics: true,
                        errorBuilder: (_, _, _) => Container(
                          width: 56,
                          height: 56,
                          color: TokenColors.surfacePill,
                          child: const Icon(LucideIcons.image),
                        ),
                      ),
                    ),
                  ),
                  Positioned(
                    top: -14,
                    right: -14,
                    child: IconButton(
                      tooltip: l10n.logRemovePhoto,
                      iconSize: 16,
                      icon: const Icon(LucideIcons.x),
                      onPressed: () => onRemove(index),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// The tab's title, with the avatar that opens Profile (SPEC §7.3).
class _Header extends ConsumerWidget {
  const _Header();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final failed = ref.watch(
      logChatProvider.select((chat) => chat.failedCount),
    );
    void openProfile() => context.push(AppRoutes.profile);
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenLayout.screenPaddingTop,
        TokenLayout.screenPaddingX,
        TokenSpace.s4,
      ),
      child: Row(
        children: [
          Expanded(
            child: Semantics(
              container: true,
              header: true,
              child: Text(l10n.tabLog, style: TokenText.displayL),
            ),
          ),
          const SyncPill(
            padding: EdgeInsetsDirectional.only(end: TokenSpace.s4),
          ),
          // The shown day's changes, each one undoable (FR-HIST-02; app
          // review, recommendation 19).
          if (LogFeatures.dayView)
            IconButton(
              tooltip: l10n.historyAndUndo,
              icon: const Icon(LucideIcons.history),
              onPressed: () => context.push(
                AppRoutes.logDayHistory(isoDate(ref.read(logDateProvider))),
              ),
            ),
          LogMenu(
            failed: failed,
            onClearFailed: ref.read(logChatProvider.notifier).clearFailed,
          ),
          Semantics(
            container: true,
            button: true,
            label: l10n.openProfile,
            onTap: openProfile,
            excludeSemantics: true,
            child: InkResponse(
              onTap: openProfile,
              radius: TokenLayout.minTouchTarget / 2,
              child: Container(
                width: TokenLayout.minTouchTarget,
                height: TokenLayout.minTouchTarget,
                decoration: BoxDecoration(
                  color: TokenColors.surfacePill,
                  shape: BoxShape.circle,
                  border: Border.all(
                    color: TokenColors.borderGlass,
                    width: TokenColors.borderGlassWidth,
                  ),
                ),
                child: const Icon(
                  LucideIcons.userRound,
                  size: 22,
                  color: TokenColors.textPrimary,
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// The Log tab's other screens: drafts to review and importing a file.
class LogMenu extends ConsumerWidget {
  const LogMenu({super.key, this.failed = 0, this.onClearFailed});

  /// How many messages didn't get through or got no reply.
  final int failed;

  /// Removes them all (§7.4 Log).
  final VoidCallback? onClearFailed;

  static const _clearFailed = 'clear-failed';

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // A demo account takes in no files (FR-ACC-12).
    final demo = ref.watch(demoAccountProvider);
    final items = [
      if (failed > 0 && onClearFailed != null)
        (LucideIcons.trash2, l10n.logClearFailed(failed), _clearFailed),
      if (LogFeatures.drafts)
        (LucideIcons.listChecks, l10n.draftsTitle, AppRoutes.logDrafts),
      if (LogFeatures.imports && !demo)
        (LucideIcons.fileUp, l10n.importsTitle, AppRoutes.logImports),
      // The library and measurements are on the Log tab itself, and body
      // photos are with Trends (app review, recommendation 15).
    ];
    if (items.isEmpty) return const SizedBox.shrink();
    return PopupMenuButton<String>(
      tooltip: l10n.logMore,
      icon: const Icon(LucideIcons.ellipsisVertical),
      onSelected: (route) =>
          route == _clearFailed ? onClearFailed?.call() : context.push(route),
      itemBuilder: (_) => [
        for (final (icon, label, route) in items)
          PopupMenuItem(
            value: route,
            child: Row(
              children: [
                Icon(icon, size: 20),
                const SizedBox(width: TokenSpace.s12),
                Text(label),
              ],
            ),
          ),
      ],
    );
  }
}

/// Your library and what you measure, one tap from Log rather than in its
/// menu (app review, recommendation 15).
class LogShortcuts extends StatelessWidget {
  const LogShortcuts({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget chip(IconData icon, String label, String route, Key key) =>
        ActionChip(
          key: key,
          avatar: Icon(icon, size: 16),
          label: Text(label),
          onPressed: () => context.push(route),
        );
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        0,
        TokenLayout.screenPaddingX,
        TokenSpace.s4,
      ),
      child: Align(
        alignment: Alignment.centerLeft,
        child: Wrap(
          spacing: TokenSpace.s8,
          children: [
            chip(
              LucideIcons.bookOpen,
              l10n.libraryTitle,
              AppRoutes.logLibrary,
              const ValueKey('logLibrary'),
            ),
            chip(
              LucideIcons.ruler,
              l10n.logShortcutMeasurements,
              AppRoutes.logMeasurementTypes,
              const ValueKey('logMeasurements'),
            ),
          ],
        ),
      ),
    );
  }
}

/// Before anything's been said today.
class _Welcome extends StatelessWidget {
  const _Welcome();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListView(
      padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
      children: [
        GlassCard(
          hero: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  const CoachBadge(),
                  const SizedBox(width: TokenSpace.s10),
                  SectionLabel(l10n.logCoachLabel),
                ],
              ),
              const SizedBox(height: TokenSpace.s10),
              Text(l10n.logWelcome, style: TokenText.body),
            ],
          ),
        ),
      ],
    );
  }
}

/// What the date chip's sheet was asked to do.
enum _DayChoice { look, history, logTo }
