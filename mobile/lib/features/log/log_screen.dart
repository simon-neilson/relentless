import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'chat_widgets.dart';
import 'composer.dart';
import 'day_data.dart';
import 'entry_sheet.dart';
import 'favourites.dart';
import 'log_chat.dart';
import 'log_date.dart';
import 'log_features.dart';
import 'log_navigation.dart';
import 'log_settings.dart';
import 'question_card.dart';
import 'speech.dart';
import 'undo.dart';
import 'voice_session.dart';
import 'voice_widgets.dart';

/// The Log tab: a chat with the coach (§7.4 Log, FR-NLI-01, FR-NLI-03,
/// FR-NLI-06). Say what you had or did, for today or any day the date chip
/// picks; what's saved comes back as cards you can edit or undo, and
/// questions come as native controls.
class LogScreen extends ConsumerStatefulWidget {
  const LogScreen({super.key});

  @override
  ConsumerState<LogScreen> createState() => _LogScreenState();
}

class _LogScreenState extends ConsumerState<LogScreen> {
  final _text = TextEditingController();
  final _textFocus = FocusNode();
  late final StreamSubscription<LogSignal> _signals;
  late final _voice = VoiceSession(
    recogniser: ref.read(speechRecogniserProvider),
    pause: () => Duration(milliseconds: _settings.voicePauseMs),
    onHeard: _heard,
  );

  LogChatController get _chat => ref.read(logChatProvider.notifier);

  @override
  void initState() {
    super.initState();
    _signals = _chat.signals.listen(_onSignal);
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
    if (!mounted) return;
    switch (signal) {
      case Saved(:final applied, :final undoSeconds):
        ref.read(entriesChangedProvider.notifier).changed();
        unawaited(HapticFeedback.lightImpact());
        showUndoToast(
          context,
          ref,
          message: applied.summary,
          changesetId: applied.changesetId,
          seconds: undoSeconds ?? _settings.undoSeconds,
        );
      case OpenScreen(:final navigation):
        openCoachScreen(context, navigation);
    }
  }

  LogSettings get _settings =>
      ref.read(logSettingsProvider).value ?? const LogSettings();

  void _send(String text) {
    if (text.trim().isEmpty || ref.read(logChatProvider).sending) return;
    _text.clear();
    unawaited(_chat.send(text));
  }

  /// What was said: sent straight away, or put in the composer to edit
  /// first when `voice.autoSend` is off (FR-NLI-07).
  void _heard(String words) {
    if (!mounted) return;
    if (_settings.voiceAutoSend && !ref.read(logChatProvider).sending) {
      unawaited(HapticFeedback.selectionClick());
      _send(words);
      return;
    }
    _text.value = TextEditingValue(
      text: words,
      selection: TextSelection.collapsed(offset: words.length),
    );
    _textFocus.requestFocus();
  }

  /// The date chip: see the day, or log to another one (FR-BACK-01,
  /// FR-BACK-02).
  Future<void> _dayChip() async {
    if (!LogFeatures.dayView) return _pickDay();
    final l10n = AppLocalizations.of(context);
    final day = ref.read(logDateProvider);
    final today = todayBy(ref.read(clockProvider));
    final choice = await showModalBottomSheet<bool>(
      context: context,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(LucideIcons.calendarDays),
              title: Text(l10n.logSeeDay(dayLabel(l10n, day, today))),
              onTap: () => Navigator.of(context).pop(true),
            ),
            ListTile(
              leading: const Icon(LucideIcons.calendar),
              title: Text(l10n.logAnotherDay),
              onTap: () => Navigator.of(context).pop(false),
            ),
          ],
        ),
      ),
    );
    if (choice == null || !mounted) return;
    if (choice) {
      await context.push(AppRoutes.logDay(isoDate(day)));
    } else {
      await _pickDay();
    }
  }

  Future<void> _pickDay() async {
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
      final result = await favourite.log(
        ref.read(apiProvider),
        ref.read(logDateProvider),
      );
      _chat.logged(l10n.logLoggedFavourite(favourite.name), result);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _edit(Entry entry) async {
    final l10n = AppLocalizations.of(context);
    final edit = await editEntry(context, entry);
    if (edit == null || !mounted) return;
    ref.read(entriesChangedProvider.notifier).changed();
    final changed = edit.changed;
    if (changed != null) _chat.entryChanged(changed);
    if (edit.deletedId case final id?) _chat.entryDeleted(id);
    showUndoToast(
      context,
      ref,
      message: changed != null ? l10n.logEntrySaved : l10n.logEntryDeleted,
      changesetId: edit.result.changesetId,
      seconds: edit.result.undoSeconds ?? _settings.undoSeconds,
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final chat = ref.watch(logChatProvider);
    final day = ref.watch(logDateProvider);
    final today = todayBy(ref.watch(clockProvider));
    // Read early, so the undo time is there by the first save.
    ref.watch(logSettingsProvider);

    return SafeArea(
      bottom: false,
      child: Column(
        children: [
          const _Header(),
          Expanded(child: _body(l10n, chat)),
          if (LogFeatures.voice) ListeningPanel(session: _voice),
          Composer(
            controller: _text,
            focusNode: _textFocus,
            mic: LogFeatures.voice ? MicButton(session: _voice) : null,
            dayLabel: dayLabel(l10n, day, today),
            backDated: day != today,
            onPickDay: _dayChip,
            onSend: _send,
            onFavourite: _logFavourite,
            sending: chat.sending,
          ),
        ],
      ),
    );
  }

  Widget _body(AppLocalizations l10n, LogChatState chat) {
    if (chat.loading && chat.items.isEmpty) {
      return const Center(child: CircularProgressIndicator());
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
    final items = chat.items;
    if (items.isEmpty) return const _Welcome();
    final children = [
      for (final item in items) _item(l10n, item),
      if (chat.sending) const CoachThinking(),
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

  Widget _item(AppLocalizations l10n, ChatItem item) {
    final key = ValueKey(item.key);
    return switch (item) {
      PersonSaid(:final text, :final failed) => PersonBubble(
        key: key,
        text: text,
        failed: failed,
        onRetry: () => _chat.retry(item),
      ),
      CoachSaid(:final text) => CoachBubble(key: key, text: text),
      AppliedCard(:final applied, :final undone) => AppliedCardView(
        key: key,
        applied: applied,
        undone: undone,
        onUndo: () => undoChange(context, ref, applied.changesetId!),
        onEdit: _edit,
      ),
      QuestionAsked(:final question, :final open) => QuestionCard(
        key: key,
        question: question,
        open: open,
        onAnswer: (answer) => _chat.answer(
          item,
          shown: answer.shown,
          value: answer.value,
          skipped: answer.skipped,
          confirmed: answer.confirmed,
        ),
      ),
      Notice(kind: NoticeKind.handoff) => NoticeLine(
        key: key,
        icon: LucideIcons.sparkles,
        text: l10n.logHandoff,
      ),
      Notice(kind: NoticeKind.error, :final text) => NoticeLine(
        key: key,
        icon: LucideIcons.circleAlert,
        text: text ?? l10n.logCoachError,
        color: TokenColors.statusError,
      ),
    };
  }
}

/// The tab's title, with the avatar that opens Profile (SPEC §7.3).
class _Header extends StatelessWidget {
  const _Header();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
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
          const LogMenu(),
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

/// The Log tab's other screens: drafts to review, the library and
/// measurement types.
class LogMenu extends StatelessWidget {
  const LogMenu({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final items = [
      if (LogFeatures.drafts)
        (LucideIcons.listChecks, l10n.draftsTitle, AppRoutes.logDrafts),
      if (LogFeatures.library) ...[
        (LucideIcons.bookOpen, l10n.libraryTitle, AppRoutes.logLibrary),
        (
          LucideIcons.ruler,
          l10n.measurementTitle,
          AppRoutes.logMeasurementTypes,
        ),
      ],
    ];
    if (items.isEmpty) return const SizedBox.shrink();
    return PopupMenuButton<String>(
      tooltip: l10n.logMore,
      icon: const Icon(LucideIcons.ellipsisVertical),
      onSelected: (route) => context.push(route),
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
