import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import 'day_data.dart';
import 'log_date.dart';
import 'revert.dart';
import 'undo.dart';

/// A day's history (FR-HIST-01 to FR-HIST-03): every change, newest first,
/// each with Undo, and "put this day back as it was at…" (or a range of
/// days), which shows what would change before it does.
class DayHistoryScreen extends ConsumerWidget {
  const DayHistoryScreen({super.key, required this.date});

  final DateTime date;

  Future<void> _revert(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final now = ref.read(clockProvider)();
    final picked = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(now),
      helpText: l10n.historyRevertPickTime,
    );
    if (picked == null || !context.mounted) return;
    var at = DateTime(
      date.year,
      date.month,
      date.day,
      picked.hour,
      picked.minute,
    );
    // The day as it is now is already "as it was"; anything later is too.
    if (at.isAfter(now)) at = now;
    await putBack(
      context,
      ref,
      scope: RevertScope(
        kind: RevertScopeKind.range,
        from: isoDate(date),
        to: isoDate(date),
      ),
      at: at,
      title: l10n.historyRevertTitle(
        DateFormat('h:mm a').format(at).toLowerCase(),
      ),
      nothing: l10n.historyRevertNothing,
      done: l10n.historyReverted,
    );
  }

  /// Puts a range of days back as they were at a chosen moment (FR-HIST-03).
  Future<void> _revertRange(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final now = ref.read(clockProvider)();
    final today = DateTime(now.year, now.month, now.day);
    final shown = date.isAfter(today) ? today : date;
    final range = await showDateRangePicker(
      context: context,
      firstDate: DateTime(today.year - 10),
      lastDate: today,
      initialDateRange: DateTimeRange(start: shown, end: shown),
      helpText: l10n.historyRangePickDays,
    );
    if (range == null || !context.mounted) return;
    final day = await showDatePicker(
      context: context,
      firstDate: range.start,
      lastDate: today,
      initialDate: today,
      helpText: l10n.historyRangePickWhen,
    );
    if (day == null || !context.mounted) return;
    final time = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(now),
      helpText: l10n.historyRevertPickTime,
    );
    if (time == null || !context.mounted) return;
    var at = DateTime(day.year, day.month, day.day, time.hour, time.minute);
    if (at.isAfter(now)) at = now;
    final days = DateFormat('d MMM');
    await putBack(
      context,
      ref,
      scope: RevertScope(
        kind: RevertScopeKind.range,
        from: isoDate(range.start),
        to: isoDate(range.end),
      ),
      at: at,
      title: l10n.historyRangeTitle(
        range.start == range.end
            ? days.format(range.start)
            : '${days.format(range.start)} – ${days.format(range.end)}',
        '${DateFormat('EEE d MMM').format(at)}, '
        '${DateFormat('h:mm a').format(at).toLowerCase()}',
      ),
      nothing: l10n.historyRangeNothing,
      done: l10n.historyRangeReverted,
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final key = isoDate(date);
    final history = ref.watch(dayHistoryProvider(key));

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.historyTitle(DateFormat('EEE d MMM').format(date))),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            OutlinedButton.icon(
              onPressed: () => _revert(context, ref),
              icon: const Icon(LucideIcons.rotateCcw),
              label: Text(l10n.historyRevert),
            ),
            Align(
              alignment: AlignmentDirectional.centerStart,
              child: TextButton(
                onPressed: () => _revertRange(context, ref),
                child: Text(l10n.historyRange),
              ),
            ),
            const SizedBox(height: TokenLayout.cardGap),
            ...switch (history) {
              AsyncData(:final value) when value.isEmpty => [
                Text(
                  l10n.historyEmpty,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
              AsyncData(:final value) => [
                for (final changeset in value) ...[
                  _ChangesetCard(
                    changeset: changeset,
                    onUndo: () => undoChange(context, ref, changeset.id!),
                  ),
                  const SizedBox(height: TokenLayout.cardGap),
                ],
              ],
              AsyncError(:final error) when !history.isLoading => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton(
                    onPressed: () => ref.invalidate(dayHistoryProvider(key)),
                    child: Text(l10n.tryAgain),
                  ),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
          ],
        ),
      ),
    );
  }
}

/// One change: what it was, where it came from and when, what it touched,
/// and Undo while it stands.
class _ChangesetCard extends StatelessWidget {
  const _ChangesetCard({required this.changeset, required this.onUndo});

  final ChangesetView changeset;
  final VoidCallback onUndo;

  static final _time = DateFormat('h:mm a');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final undone = changeset.revertedAt != null;
    final at = changeset.createdAt;
    final details = [
      _origin(l10n, changeset.origin),
      if (at != null) _time.format(at.toLocal()).toLowerCase(),
      if (undone) l10n.logUndone,
    ].join(' · ');
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      changeset.description ?? '',
                      style: TokenText.bodyS.copyWith(
                        fontWeight: FontWeight.w600,
                        decoration: undone ? TextDecoration.lineThrough : null,
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s4),
                    Text(details, style: muted),
                  ],
                ),
              ),
              if (!undone)
                TextButton(onPressed: onUndo, child: Text(l10n.logUndo)),
            ],
          ),
          for (final change in changeset.changes ?? const <EntityChange>[])
            Padding(
              padding: const EdgeInsets.only(top: TokenSpace.s4),
              child: Text(
                '${changeActionLabel(l10n, change.action)} ${change.description ?? ''}',
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ),
        ],
      ),
    );
  }

  static String _origin(AppLocalizations l10n, ChangesetViewOrigin? origin) =>
      switch (origin) {
        ChangesetViewOrigin.chat => l10n.historyFromChat,
        ChangesetViewOrigin.form => l10n.historyFromForm,
        ChangesetViewOrigin.photo => l10n.historyFromPhoto,
        ChangesetViewOrigin.import2 => l10n.historyFromImport,
        ChangesetViewOrigin.backfill => l10n.historyFromBackfill,
        ChangesetViewOrigin.estimate => l10n.historyFromEstimate,
        ChangesetViewOrigin.sync2 => l10n.historyFromSync,
        ChangesetViewOrigin.coach => l10n.historyFromCoach,
        ChangesetViewOrigin.workout => l10n.historyFromWorkout,
        ChangesetViewOrigin.undo => l10n.historyFromUndo,
        ChangesetViewOrigin.revert => l10n.historyFromRevert,
        ChangesetViewOrigin.source => l10n.historyFromSource,
        null => '',
      };
}
