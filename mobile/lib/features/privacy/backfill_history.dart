import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/stat_line.dart';
import '../log/backfill.dart';
import '../log/log_date.dart';

/// Every gap in the whole history with its estimate, as a dry run
/// (`GET /estimates/history`, FR-BACK-09). Nothing is saved by looking.
final backfillHistoryProvider =
    FutureProvider.autoDispose<BackfillHistoryResponse>(
      (ref) => ref.watch(apiProvider).estimates.getEstimatesHistory(),
    );

final _range = DateFormat('d MMM yyyy');
final _number = NumberFormat.decimalPattern('en_AU');

String _kcal(num? value) => _number.format((value ?? 0).round());

/// "3 Feb 2026 to 4 Feb 2026", or the one day, with the year: history
/// can go back more than a year.
String backfillHistoryRange(AppLocalizations l10n, BackfillGap gap) {
  final from = parseIsoDate(gap.from!);
  final to = parseIsoDate(gap.to!);
  return from == to
      ? _range.format(from)
      : l10n.backfillRange(_range.format(from), _range.format(to));
}

/// Opens the dry run of Backfill history and saves it all when asked
/// (`POST /estimates/history`). Returns what was saved, or null.
Future<EntryChangeResult?> showBackfillHistory(BuildContext context) {
  return showModalBottomSheet<EntryChangeResult>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    useRootNavigator: true,
    builder: (context) => SizedBox(
      height: MediaQuery.sizeOf(context).height * 0.9,
      child: const ScaffoldMessenger(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          body: BackfillHistoryReview(),
        ),
      ),
    ),
  );
}

/// The dry run: a summary, then each gap with its days (DESIGN.md §8,
/// Data & privacy → Backfill history).
class BackfillHistoryReview extends ConsumerStatefulWidget {
  const BackfillHistoryReview({super.key});

  @override
  ConsumerState<BackfillHistoryReview> createState() =>
      _BackfillHistoryReviewState();
}

class _BackfillHistoryReviewState extends ConsumerState<BackfillHistoryReview> {
  bool _saving = false;

  /// One key for this review, so a retry saves it once.
  final String _key =
      'history-${DateTime.now().microsecondsSinceEpoch.toRadixString(36)}';

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final navigator = Navigator.of(context);
    setState(() => _saving = true);
    try {
      final result = await ref
          .read(apiProvider)
          .estimates
          .postEstimatesHistory(idempotencyKey: _key);
      navigator.pop(result);
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _saving = false);
      ref.invalidate(backfillHistoryProvider);
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = ref.watch(backfillHistoryProvider);
    final gaps = history.value?.gaps ?? const <BackfillGap>[];
    final days = history.value?.days ?? 0;
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s12,
            TokenSpace.s8,
            0,
          ),
          child: Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(l10n.backfillHistoryTitle, style: TokenText.title),
                    Text(
                      l10n.backfillHistoryDryRun,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              IconButton(
                tooltip: MaterialLocalizations.of(context).closeButtonTooltip,
                icon: const Icon(LucideIcons.x),
                onPressed: () => Navigator.of(context).pop(),
              ),
            ],
          ),
        ),
        Expanded(
          child: switch (history) {
            AsyncValue(:final error?) => Padding(
              padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
              child: ErrorMessage(ApiProblem.from(error).message(l10n)),
            ),
            AsyncValue(hasValue: false) => const Center(
              child: CircularProgressIndicator(),
            ),
            _ when gaps.isEmpty => Padding(
              padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
              child: Text(
                l10n.backfillHistoryNone,
                style: TokenText.body.copyWith(color: TokenColors.textMuted),
              ),
            ),
            _ => ListView(
              padding: const EdgeInsets.fromLTRB(
                TokenLayout.screenPaddingX,
                TokenSpace.s12,
                TokenLayout.screenPaddingX,
                TokenSpace.s16,
              ),
              children: [
                GlassCard(
                  child: Row(
                    children: [
                      Expanded(
                        child: StatLine(
                          label: l10n.backfillHistoryGaps,
                          value: _kcal(gaps.length),
                        ),
                      ),
                      Expanded(
                        child: StatLine(
                          label: l10n.backfillHistoryDays,
                          value: _kcal(days),
                        ),
                      ),
                      Expanded(
                        child: StatLine(
                          label: l10n.backfillFoodLabel,
                          value: _kcal(history.value?.estimatedKcal),
                          unit: 'kcal',
                        ),
                      ),
                    ],
                  ),
                ),
                for (final gap in gaps) ...[
                  const SizedBox(height: TokenSpace.s12),
                  _GapCard(gap: gap),
                ],
              ],
            ),
          },
        ),
        Padding(
          // The sheet runs under the phone's navigation bar, so the button clears it.
          padding: EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            0,
            TokenLayout.screenPaddingX,
            TokenSpace.s16 + MediaQuery.paddingOf(context).bottom,
          ),
          child: GradientButton(
            label: l10n.backfillSave(days),
            busy: _saving,
            onPressed: days == 0 ? null : _save,
          ),
        ),
      ],
    );
  }
}

/// One gap: its dates, what the weight says, and its days when opened.
class _GapCard extends StatelessWidget {
  const _GapCard({required this.gap});

  final BackfillGap gap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final days = gap.days ?? const <BackfillDay>[];
    final working = days.isEmpty
        ? const <String>[]
        : (days.first.working ?? const <String>[]).take(2).toList();
    return GlassCard(
      padding: EdgeInsets.zero,
      child: Theme(
        data: Theme.of(context).copyWith(dividerColor: Colors.transparent),
        child: ExpansionTile(
          tilePadding: const EdgeInsets.symmetric(horizontal: TokenSpace.s16),
          childrenPadding: EdgeInsets.zero,
          title: Text(backfillHistoryRange(l10n, gap), style: TokenText.body),
          subtitle: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.backfillHistoryGapLine(
                  days.length,
                  _kcal(gap.estimatedKcal),
                ),
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
              for (final line in working)
                Padding(
                  padding: const EdgeInsets.only(top: TokenSpace.s4),
                  child: Text(
                    line,
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ),
              if (gap.capped == true)
                Text(
                  l10n.backfillCapped,
                  style: TokenText.caption.copyWith(
                    color: TokenColors.statusWarning,
                  ),
                ),
            ],
          ),
          children: [
            for (final (i, day) in days.indexed) ...[
              if (i > 0)
                const Divider(height: 1, color: TokenColors.borderGlass),
              BackfillDayRow(day: day),
            ],
          ],
        ),
      ),
    );
  }
}
