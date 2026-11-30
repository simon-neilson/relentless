import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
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
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../body_photos/body_photo_widgets.dart';
import 'day_data.dart';
import 'entry_sheet.dart';
import 'entry_view.dart';
import 'log_date.dart';
import 'log_features.dart';
import 'log_settings.dart';
import 'undo.dart';

/// One day (§7.4, FR-BACK-01, FR-BACK-02): the day picker and swiping
/// between days, the totals, and a timeline of entries with their provenance.
/// Tapping an entry edits or deletes it; deleted ones can be restored. The
/// day's history and closing or reopening it are in the app bar.
class DayScreen extends ConsumerStatefulWidget {
  const DayScreen({super.key, required this.date});

  final DateTime date;

  @override
  ConsumerState<DayScreen> createState() => _DayScreenState();
}

class _DayScreenState extends ConsumerState<DayScreen> {
  /// Pages run from ten years ago up to today; there are no days after it.
  static const _daysBack = 3650;

  late final DateTime _today = todayBy(ref.read(clockProvider));
  late final _pages = PageController(initialPage: _pageOf(widget.date));
  late DateTime _day = _clamp(widget.date);

  DateTime _clamp(DateTime day) {
    final only = DateUtils.dateOnly(day);
    return only.isAfter(_today) ? _today : only;
  }

  int _pageOf(DateTime day) =>
      _daysBack - _today.difference(_clamp(day)).inDays;

  DateTime _dayOf(int page) =>
      DateUtils.addDaysToDate(_today, page - _daysBack);

  late final ShownDay _shown = ref.read(shownDayProvider.notifier);

  @override
  void initState() {
    super.initState();
    Future.microtask(() => _shown.show(_day));
  }

  @override
  void dispose() {
    _pages.dispose();
    Future.microtask(() => _shown.show(null));
    super.dispose();
  }

  void _go(DateTime day) {
    _pages.animateToPage(
      _pageOf(day),
      duration: TokenMotion.base,
      curve: TokenMotion.ease,
    );
  }

  Future<void> _pick() async {
    final picked = await showDatePicker(
      context: context,
      initialDate: _day,
      firstDate: _dayOf(0),
      lastDate: _today,
    );
    if (picked != null) _pages.jumpToPage(_pageOf(picked));
  }

  Future<void> _setClosed(bool close) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final entries = ref.read(apiProvider).entries;
    final date = isoDate(_day);
    try {
      if (close) {
        await entries.postDaysByDateClose(date: date);
      } else {
        await entries.postDaysByDateReopen(date: date);
      }
      ref.read(entriesChangedProvider.notifier).changed();
      messenger.showSnackBar(
        SnackBar(
          content: Text(close ? l10n.dayClosedToast : l10n.dayReopenedToast),
        ),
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
    final status = ref.watch(dayProvider(isoDate(_day))).value?.status;
    final closed = status == DayViewStatus.closed;
    final canGoBack = _pageOf(_day) > 0;
    final canGoOn = _day.isBefore(_today);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.dayTitle),
          actions: [
            IconButton(
              icon: const Icon(LucideIcons.calendarDays),
              tooltip: l10n.dayPick,
              onPressed: _pick,
            ),
            IconButton(
              icon: const Icon(LucideIcons.history),
              tooltip: l10n.dayHistory,
              onPressed: () =>
                  context.push(AppRoutes.logDayHistory(isoDate(_day))),
            ),
            if (status != null && status != DayViewStatus.unlogged)
              IconButton(
                icon: Icon(closed ? LucideIcons.lockOpen : LucideIcons.lock),
                tooltip: closed ? l10n.dayReopen : l10n.dayClose,
                onPressed: () => _setClosed(!closed),
              ),
          ],
        ),
        body: Column(
          children: [
            _DayHeader(
              day: _day,
              today: _today,
              onBack: canGoBack
                  ? () => _go(DateUtils.addDaysToDate(_day, -1))
                  : null,
              onForward: canGoOn
                  ? () => _go(DateUtils.addDaysToDate(_day, 1))
                  : null,
            ),
            Expanded(
              child: PageView.builder(
                controller: _pages,
                itemCount: _daysBack + 1,
                onPageChanged: (page) {
                  setState(() => _day = _dayOf(page));
                  _shown.show(_day);
                },
                itemBuilder: (_, page) => _DayPage(date: _dayOf(page)),
              ),
            ),
            SafeArea(
              top: false,
              minimum: const EdgeInsets.fromLTRB(
                TokenLayout.screenPaddingX,
                TokenSpace.s8,
                TokenLayout.screenPaddingX,
                TokenSpace.s12,
              ),
              child: GradientButton(
                label: l10n.dayLogHere(dayLabel(l10n, _day, _today)),
                onPressed: () {
                  ref.read(logDateProvider.notifier).set(_day);
                  context.go(AppRoutes.log);
                },
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// The weekday, the date in Display L, and back and forward buttons
/// (DESIGN.md §6, DayHeader).
class _DayHeader extends StatelessWidget {
  const _DayHeader({
    required this.day,
    required this.today,
    required this.onBack,
    required this.onForward,
  });

  final DateTime day;
  final DateTime today;
  final VoidCallback? onBack;
  final VoidCallback? onForward;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s8,
        vertical: TokenSpace.s4,
      ),
      child: Row(
        children: [
          IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: l10n.dayPrevious,
            onPressed: onBack,
          ),
          Expanded(
            child: Semantics(
              header: true,
              child: Column(
                children: [
                  SectionLabel(
                    day == today
                        ? l10n.logToday
                        : DateFormat('EEEE').format(day),
                  ),
                  const SizedBox(height: TokenSpace.s4),
                  Text(
                    DateFormat('d MMMM yyyy').format(day),
                    style: TokenText.displayM,
                  ),
                ],
              ),
            ),
          ),
          IconButton(
            icon: const Icon(LucideIcons.chevronRight),
            tooltip: l10n.dayNext,
            onPressed: onForward,
          ),
        ],
      ),
    );
  }
}

/// One day's totals, timeline and deleted entries.
class _DayPage extends ConsumerWidget {
  const _DayPage({required this.date});

  final DateTime date;

  Future<void> _edit(BuildContext context, WidgetRef ref, Entry entry) async {
    final l10n = AppLocalizations.of(context);
    final edit = await editEntry(context, entry);
    if (edit == null || !context.mounted) return;
    ref.read(entriesChangedProvider.notifier).changed();
    showUndoToast(
      context,
      ref,
      message: edit.changed != null ? l10n.logEntrySaved : l10n.logEntryDeleted,
      changesetId: edit.result.changesetId,
      seconds:
          edit.result.undoSeconds ??
          (ref.read(logSettingsProvider).value ?? const LogSettings())
              .undoSeconds,
    );
  }

  Future<void> _restore(
    BuildContext context,
    WidgetRef ref,
    Entry entry,
  ) async {
    final l10n = AppLocalizations.of(context);
    try {
      final result = await ref
          .read(apiProvider)
          .entries
          .postEntriesByIdRestore(id: entry.id!);
      ref.read(entriesChangedProvider.notifier).changed();
      if (!context.mounted) return;
      showUndoToast(
        context,
        ref,
        message: l10n.dayRestored(entry.description ?? ''),
        changesetId: result.changesetId,
        seconds: result.undoSeconds ?? const LogSettings().undoSeconds,
      );
    } on Object catch (error) {
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final key = isoDate(date);
    final day = ref.watch(dayProvider(key));
    final deleted = ref.watch(deletedEntriesProvider(key)).value ?? const [];
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);

    return ListView(
      padding: EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24 + MediaQuery.paddingOf(context).bottom,
      ),
      children: switch (day) {
        AsyncData(:final value) => [
          _Totals(day: value),
          const SizedBox(height: TokenLayout.cardGap),
          SectionLabel(l10n.dayTimeline),
          const SizedBox(height: TokenSpace.s8),
          if ((value.entries ?? const []).isEmpty)
            Text(l10n.dayNothingLogged, style: muted)
          else
            GlassCard(
              padding: const EdgeInsets.symmetric(
                horizontal: TokenSpace.s16,
                vertical: TokenSpace.s4,
              ),
              child: Column(
                children: [
                  for (final entry in _byTime(value.entries!))
                    EntryRow(
                      entry: entry,
                      onTap: () => _edit(context, ref, entry),
                    ),
                ],
              ),
            ),
          if (LogFeatures.bodyPhotos)
            DayBodyPhotos(
              day: key,
              onOpen: (id) => context.push(AppRoutes.bodyPhoto(id)),
            ),
          if (deleted.isNotEmpty) ...[
            const SizedBox(height: TokenLayout.cardGap),
            SectionLabel(l10n.dayDeleted),
            const SizedBox(height: TokenSpace.s8),
            GlassCard(
              padding: const EdgeInsets.symmetric(
                horizontal: TokenSpace.s16,
                vertical: TokenSpace.s4,
              ),
              child: Column(
                children: [
                  for (final entry in deleted)
                    Row(
                      children: [
                        Expanded(child: EntryRow(entry: entry)),
                        TextButton(
                          onPressed: () => _restore(context, ref, entry),
                          child: Text(l10n.dayRestore),
                        ),
                      ],
                    ),
                ],
              ),
            ),
          ],
        ],
        AsyncError(:final error) when !day.isLoading => [
          ErrorMessage(ApiProblem.from(error).message(l10n)),
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton(
              onPressed: () => ref.invalidate(dayProvider(key)),
              child: Text(l10n.tryAgain),
            ),
          ),
        ],
        _ => [
          const Padding(
            padding: EdgeInsets.all(TokenSpace.s24),
            child: Center(child: CircularProgressIndicator()),
          ),
        ],
      },
    );
  }

  /// Entries with a time first, in order; the rest after.
  static List<Entry> _byTime(List<Entry> entries) => [...entries]
    ..sort((a, b) {
      final at = a.time;
      final bt = b.time;
      if (at == null && bt == null) return 0;
      if (at == null) return 1;
      if (bt == null) return -1;
      return at.compareTo(bt);
    });
}

/// The day's totals: energy in and out, macros and steps, and its status.
class _Totals extends StatelessWidget {
  const _Totals({required this.day});

  final DayView day;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final totals = day.totals;
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    String grams(num? value) =>
        l10n.dayGrams(shownNumber((value ?? 0).round()));
    final status = switch (day.status) {
      DayViewStatus.open => (LucideIcons.lockOpen, l10n.dayStatusOpen),
      DayViewStatus.closed => (
        LucideIcons.lock,
        day.autoClosed == true
            ? l10n.dayStatusAutoClosed
            : l10n.dayStatusClosed,
      ),
      DayViewStatus.reconstructed => (
        LucideIcons.history,
        l10n.dayStatusReconstructed,
      ),
      DayViewStatus.unlogged ||
      null => (LucideIcons.circleDashed, l10n.dayStatusUnlogged),
    };
    Widget stat(String label, String value) => Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: muted),
        const SizedBox(height: TokenSpace.s4),
        Text(
          value,
          style: TokenText.bodyS.copyWith(
            fontWeight: FontWeight.w600,
            fontFeatures: const [FontFeature.tabularFigures()],
          ),
        ),
      ],
    );

    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(status.$1, size: 16, color: TokenColors.textMuted),
              const SizedBox(width: TokenSpace.s8),
              Text(status.$2, style: muted),
            ],
          ),
          const SizedBox(height: TokenSpace.s10),
          Text(
            l10n.logKcal(shownNumber((totals?.kcal ?? 0).round())),
            style: TokenText.displayM,
          ),
          Text(l10n.dayEaten, style: muted),
          const SizedBox(height: TokenSpace.s14),
          Wrap(
            spacing: TokenSpace.s24,
            runSpacing: TokenSpace.s12,
            children: [
              stat(l10n.dayProtein, grams(totals?.proteinG)),
              stat(l10n.dayCarbs, grams(totals?.carbsG)),
              stat(l10n.dayFat, grams(totals?.fatG)),
              stat(
                l10n.dayActive,
                l10n.logKcal(shownNumber((totals?.activeKcal ?? 0).round())),
              ),
              stat(l10n.daySteps, shownNumber(totals?.steps ?? 0)),
            ],
          ),
        ],
      ),
    );
  }
}
