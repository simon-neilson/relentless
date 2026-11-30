import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/stat_line.dart';
import 'day_data.dart';
import 'log_date.dart';

/// Gaps in food logging that weigh-ins bound, newest first, each with its
/// day-by-day estimate (`GET /estimates/gaps`, FR-BACK-08). Empty if they
/// can't be loaded: the prompt is a nicety.
final backfillGapsProvider = FutureProvider<List<BackfillGap>>((ref) async {
  ref.watch(entriesChangedProvider);
  try {
    final response = await ref.watch(apiProvider).estimates.getEstimatesGaps();
    return response.gaps ?? const [];
  } on Object {
    return const [];
  }
});

final _day = DateFormat('EEE d MMM');
final _number = NumberFormat.decimalPattern('en_AU');

String _kcal(num? value) => _number.format((value ?? 0).round());

/// "Fri 20 Nov to Thu 26 Nov", or the one day.
String backfillRange(AppLocalizations l10n, BackfillGap gap) {
  final from = parseIsoDate(gap.from!);
  final to = parseIsoDate(gap.to!);
  return from == to
      ? _day.format(from)
      : l10n.backfillRange(_day.format(from), _day.format(to));
}

/// What the weight change says, in a sentence.
String backfillBalanceText(AppLocalizations l10n, int balance) {
  if (balance.abs() < 25) return l10n.backfillEven;
  return balance < 0
      ? l10n.backfillDeficit(_kcal(-balance))
      : l10n.backfillSurplus(_kcal(balance));
}

/// The Log's offer to backfill the newest gap a weight change bounds
/// (FR-BACK-08): "No food logged Fri 20 to Thu 26 Nov. Your weight says a
/// deficit of about 540 kcal a day." Review estimate opens the days; Tell me
/// instead starts the conversational back-fill.
class BackfillCard extends StatelessWidget {
  const BackfillCard({
    super.key,
    required this.gap,
    required this.onReview,
    required this.onTellMe,
    required this.onDismiss,
  });

  final BackfillGap gap;
  final VoidCallback onReview;
  final VoidCallback onTellMe;
  final VoidCallback onDismiss;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final from = parseIsoDate(gap.from!);
    final to = parseIsoDate(gap.to!);
    final title = from == to
        ? l10n.backfillCardOneDay(_day.format(from))
        : l10n.backfillCardDays(_day.format(from), _day.format(to));
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        0,
      ),
      child: GlassCard(
        padding: const EdgeInsets.fromLTRB(
          TokenSpace.s16,
          TokenSpace.s4,
          TokenSpace.s4,
          TokenSpace.s12,
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                const Icon(
                  LucideIcons.calendarDays,
                  size: 20,
                  color: TokenColors.accentLight,
                ),
                const SizedBox(width: TokenSpace.s12),
                Expanded(child: Text(title, style: TokenText.bodyS)),
                IconButton(
                  tooltip: l10n.gapsDismiss,
                  icon: const Icon(LucideIcons.x, size: 18),
                  onPressed: onDismiss,
                ),
              ],
            ),
            Padding(
              padding: const EdgeInsets.only(left: 32, right: TokenSpace.s12),
              child: Text(
                backfillBalanceText(l10n, gap.balance ?? 0),
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
            ),
            const SizedBox(height: TokenSpace.s8),
            Padding(
              padding: const EdgeInsets.only(left: 32, right: TokenSpace.s12),
              child: Wrap(
                spacing: TokenSpace.s8,
                runSpacing: TokenSpace.s8,
                children: [
                  FilledButton(
                    onPressed: onReview,
                    child: Text(l10n.backfillReview),
                  ),
                  OutlinedButton(
                    onPressed: onTellMe,
                    child: Text(l10n.backfillTellMe),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Shows a gap's estimate day by day, with its working, and saves it
/// (`POST /estimates`). Returns what was saved, or null when it wasn't.
Future<EntryChangeResult?> showBackfillReview(
  BuildContext context,
  BackfillGap gap,
) {
  ScaffoldMessenger.of(context).hideCurrentSnackBar();
  return showAppSheet<EntryChangeResult>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    useRootNavigator: true,
    builder: (context) => SizedBox(
      height: MediaQuery.sizeOf(context).height * 0.9,
      child: ScaffoldMessenger(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          body: BackfillReview(gap: gap),
        ),
      ),
    ),
  );
}

/// The review of one gap's estimate (DESIGN.md §8, Log → Backfilled
/// estimates).
class BackfillReview extends ConsumerStatefulWidget {
  const BackfillReview({super.key, required this.gap});

  final BackfillGap gap;

  @override
  ConsumerState<BackfillReview> createState() => _BackfillReviewState();
}

class _BackfillReviewState extends ConsumerState<BackfillReview> {
  bool _saving = false;

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final navigator = Navigator.of(context);
    setState(() => _saving = true);
    try {
      final result = await ref
          .read(apiProvider)
          .estimates
          .postEstimates(
            body: BackfillRequest(from: widget.gap.from!, to: widget.gap.to!),
          );
      navigator.pop(result);
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _saving = false);
      // The gap may have changed: look again.
      ref.invalidate(backfillGapsProvider);
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final gap = widget.gap;
    final days = gap.days ?? const <BackfillDay>[];
    final saving = days.where((d) => d.food != null || d.activity != null);
    final working = days.isEmpty
        ? const <String>[]
        : (days.first.working ?? const <String>[]).take(2).toList();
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
                    Text(l10n.backfillTitle, style: TokenText.title),
                    Text(
                      backfillRange(l10n, gap),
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
          child: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s12,
              TokenLayout.screenPaddingX,
              TokenSpace.s16,
            ),
            children: [
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Expanded(
                          child: StatLine(
                            label: l10n.backfillBalanceLabel,
                            value: _signed(gap.balance ?? 0),
                            unit: l10n.backfillPerDay,
                            note: gap.capped == true
                                ? l10n.backfillCapped
                                : null,
                            warning: gap.capped == true,
                          ),
                        ),
                        Expanded(
                          child: StatLine(
                            label: l10n.backfillBmrLabel,
                            value: _kcal(gap.bmr),
                            unit: 'kcal',
                          ),
                        ),
                        Expanded(
                          child: StatLine(
                            label: l10n.backfillFoodLabel,
                            value: _kcal(gap.estimatedKcal),
                            unit: 'kcal',
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: TokenSpace.s12),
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
                  ],
                ),
              ),
              const SizedBox(height: TokenSpace.s12),
              GlassCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    for (final (i, day) in days.indexed) ...[
                      if (i > 0)
                        const Divider(
                          height: 1,
                          color: TokenColors.borderGlass,
                        ),
                      BackfillDayRow(day: day),
                    ],
                  ],
                ),
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            0,
            TokenLayout.screenPaddingX,
            TokenSpace.s16,
          ),
          child: GradientButton(
            label: l10n.backfillSave(saving.length),
            busy: _saving,
            onPressed: saving.isEmpty ? null : _save,
          ),
        ),
      ],
    );
  }

  static String _signed(int value) =>
      value < 0 ? '−${_kcal(-value)}' : '+${_kcal(value)}';
}

/// One day of a gap: what will be saved, the activity it counted, and,
/// tapped, how it was worked out.
class BackfillDayRow extends StatefulWidget {
  const BackfillDayRow({super.key, required this.day});

  final BackfillDay day;

  @override
  State<BackfillDayRow> createState() => _BackfillDayRowState();
}

class _BackfillDayRowState extends State<BackfillDayRow> {
  bool _open = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final day = widget.day;
    final food = day.food;
    final figures = food == null
        ? l10n.backfillCovered
        : '${_kcal(food.kcal)} kcal · P ${_kcal(food.proteinG)} g · '
              'C ${_kcal(food.carbsG)} g · F ${_kcal(food.fatG)} g';
    final activity = switch (day.activityBasis) {
      BackfillDayActivityBasis.recorded => l10n.backfillActivityRecorded(
        _kcal(day.activeKcal),
      ),
      BackfillDayActivityBasis.typical =>
        day.activity?.steps == null
            ? l10n.backfillActivityUsualKcal(_kcal(day.activeKcal))
            : l10n.backfillActivityUsual(
                _kcal(day.activity!.steps),
                _kcal(day.activeKcal),
              ),
      _ => l10n.backfillActivityNone,
    };
    final logged = (day.loggedKcal ?? 0) > 0
        ? ' · ${l10n.backfillLogged(_kcal(day.loggedKcal))}'
        : '';
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final lines = [...?day.working, ...?day.activityWorking];
    return Semantics(
      button: true,
      expanded: _open,
      child: InkWell(
        onTap: () => setState(() => _open = !_open),
        child: Padding(
          padding: const EdgeInsets.symmetric(
            horizontal: TokenSpace.s16,
            vertical: TokenSpace.s12,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  SizedBox(
                    width: 92,
                    child: Text(
                      _day.format(parseIsoDate(day.date!)),
                      style: TokenText.bodyS.copyWith(
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.end,
                      children: [
                        Text(
                          figures,
                          textAlign: TextAlign.end,
                          style: TokenText.bodyS.copyWith(
                            fontFeatures: const [FontFeature.tabularFigures()],
                          ),
                        ),
                        Text(
                          '$activity$logged',
                          textAlign: TextAlign.end,
                          style: muted,
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(width: TokenSpace.s4),
                  Icon(
                    _open ? LucideIcons.chevronUp : LucideIcons.chevronDown,
                    size: 16,
                    color: TokenColors.textMuted,
                  ),
                ],
              ),
              if (_open)
                for (final line in lines)
                  Padding(
                    padding: const EdgeInsets.only(top: TokenSpace.s4),
                    child: Text(line, style: muted),
                  ),
            ],
          ),
        ),
      ),
    );
  }
}
