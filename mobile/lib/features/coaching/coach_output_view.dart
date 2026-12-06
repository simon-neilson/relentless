import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../stats/body_units.dart';
import '../stats/balance_words.dart';
import '../stats/stats_format.dart';
import '../trends/body_energy_chart.dart';
import '../trends/trends_data.dart';
import 'coach_markdown.dart';

/// A finished output: any prompt to seek care first (FR-COACH-08), when it was
/// written and whether it's old, then the text and its charts, then a button
/// listing where its figures come from (FR-COACH-06).
class CoachOutputView extends StatelessWidget {
  const CoachOutputView({
    super.key,
    required this.output,
    this.previewBuilder,
    this.onRefresh,
  });

  final CoachOutput output;

  /// Writes it again; offered once it's old. Without it, it only says so.
  final VoidCallback? onRefresh;

  /// Draws a setting change the coach offers (FR-TRD-11); without it, none
  /// are shown.
  final Widget Function(PreviewMarker preview)? previewBuilder;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final stats = output.stats;
    final uncited = output.uncitedFigures;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final alert in output.alerts) ...[
          MedicalAlertCard(alert: alert),
          const SizedBox(height: TokenSpace.s12),
        ],
        // Only on outputs that go out of date: briefings, reviews, answers.
        if (output.finishedAt != null && output.staleAt != null) ...[
          WrittenLine(output: output, onRefresh: onRefresh),
          const SizedBox(height: TokenSpace.s12),
        ],
        CoachMarkdown(
          output.bodyMd ?? '',
          chartBuilder: (chart) => ChartEmbed(chart: chart),
          previewBuilder: previewBuilder,
        ),
        if ((output.proposals).isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s8),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              onPressed: () => context.push(AppRoutes.coachProposals),
              icon: const Icon(LucideIcons.filePen),
              label: Text(AppLocalizations.of(context).proposalsReviewOne),
            ),
          ),
        ],
        if (stats.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s8),
          // Where the figures come from, kept out of the text (FR-COACH-06).
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              onPressed: () => showStats(context, stats, uncited),
              icon: const Icon(LucideIcons.listChecks, size: 18),
              label: Text(l10n.coachSources(stats.length)),
            ),
          ),
        ],
        if (uncited.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s4),
          // Opens the same sheet, which says why they couldn't be checked.
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              onPressed: () => showStats(context, stats, uncited),
              icon: const Icon(LucideIcons.info, size: 16),
              label: Text(
                l10n.coachUncited(uncited.length),
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
            ),
          ),
        ],
      ],
    );
  }
}

/// When an output was written. Once the server says it's old (its `staleAt`,
/// from the coach.staleAfterHours setting), it also says how old, and offers to
/// write it again where that's possible.
class WrittenLine extends ConsumerWidget {
  const WrittenLine({super.key, required this.output, this.onRefresh});

  final CoachOutput output;
  final VoidCallback? onRefresh;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final finished = output.finishedAt?.toLocal();
    if (finished == null) return const SizedBox.shrink();
    final now = ref.watch(clockProvider)();
    final staleAt = output.staleAt;
    final stale = staleAt != null && !now.isBefore(staleAt);
    final color = stale ? TokenColors.statusWarning : TokenColors.textMuted;
    final words = [
      _written(l10n, finished, now),
      if (stale) _age(l10n, now.difference(finished)),
    ].join(' · ');
    return Row(
      children: [
        Icon(LucideIcons.clock, size: 16, color: color),
        const SizedBox(width: TokenSpace.s8),
        Expanded(
          child: Text(words, style: TokenText.caption.copyWith(color: color)),
        ),
        if (stale && onRefresh != null)
          TextButton(onPressed: onRefresh, child: Text(l10n.coachRefresh)),
      ],
    );
  }

  static String _written(AppLocalizations l10n, DateTime at, DateTime now) {
    final time = DateFormat.jm().format(at);
    final today = DateUtils.isSameDay(at, now.toLocal());
    return today
        ? l10n.coachWrittenAt(time)
        : l10n.coachWrittenOn(DateFormat.MMMd().format(at), time);
  }

  static String _age(AppLocalizations l10n, Duration age) => age.inHours < 48
      ? l10n.coachAgeHours(age.inHours)
      : l10n.coachAgeDays(age.inDays);
}

/// A clear prompt to seek medical care, with the standard words for its level.
class MedicalAlertCard extends StatelessWidget {
  const MedicalAlertCard({super.key, required this.alert});

  final MedicalAlert alert;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final urgent = alert.level == MedicalAlertLevel.urgent;
    return Semantics(
      container: true,
      liveRegion: true,
      child: Container(
        padding: const EdgeInsets.all(TokenSpace.s16),
        decoration: BoxDecoration(
          color: TokenColors.statusError.withValues(alpha: 0.12),
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          border: Border.all(
            color: urgent ? TokenColors.statusError : TokenColors.statusWarning,
          ),
        ),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(
              LucideIcons.triangleAlert,
              color: urgent
                  ? TokenColors.statusError
                  : TokenColors.statusWarning,
            ),
            const SizedBox(width: TokenSpace.s12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    urgent ? l10n.coachAlertUrgent : l10n.coachAlertSoon,
                    style: TokenText.body.copyWith(fontWeight: FontWeight.w600),
                  ),
                  if ((alert.signs ?? '').isNotEmpty)
                    Text(alert.signs!, style: TokenText.bodyS),
                  if ((alert.advice ?? '').isNotEmpty) ...[
                    const SizedBox(height: TokenSpace.s4),
                    Text(alert.advice!, style: TokenText.body),
                  ],
                  if ((alert.careLine ?? '').isNotEmpty) ...[
                    const SizedBox(height: TokenSpace.s8),
                    Text(
                      alert.careLine!,
                      style: TokenText.body.copyWith(
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// A chart the coaching text embeds: for `body-energy`, M6's live body and
/// energy chart (FR-TRD-05) over the marker's dates. Until it loads, or if it
/// can't, it names the chart; either way it opens Trends.
class ChartEmbed extends ConsumerWidget {
  const ChartEmbed({super.key, required this.chart});

  final ChartMarker chart;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final live = chart.kind == 'body-energy';
    final title = live ? l10n.coachChartBodyEnergy : chart.kind;
    final from = chart.from;
    final to = chart.to;
    final data = live && from != null && to != null
        ? ref.watch(bodyEnergyProvider('range:$from..$to')).value
        : null;
    final summary = data?.summary;
    final weightUnit = ref.watch(bodyWeightUnitProvider).symbol(l10n);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(
                LucideIcons.chartLine,
                size: 20,
                color: TokenColors.accentLight,
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(child: Text(title, style: TokenText.title)),
            ],
          ),
          if (from != null && to != null) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              l10n.coachChartPeriod(from, to),
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          if (data != null) ...[
            const SizedBox(height: TokenSpace.s8),
            BodyEnergyChart(
              chart: data,
              lines: ChartLine.values.toSet(),
              height: 180,
              labels: ChartLabels(
                leftUnit: l10n.chartLeftUnit(weightUnit),
                rightUnit: l10n.kcal,
                startBmr: l10n.startBmr,
                newLow: l10n.newLow,
              ),
              semanticLabel: l10n.chartSemantics(
                StatsFormat.oneDp(summary?.weightTrend),
                StatsFormat.change(summary?.weightChange),
                StatsFormat.oneDp(summary?.waistTrend),
                StatsFormat.change(summary?.waistChange),
                balanceInWords(l10n, summary?.balanceSmoothed),
                StatsFormat.whole(summary?.bmr),
                weightUnit,
              ),
            ),
          ],
          const SizedBox(height: TokenSpace.s8),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton(
              onPressed: () => context.go(AppRoutes.trends),
              child: Text(l10n.coachChartOpenTrends),
            ),
          ),
        ],
      ),
    );
  }
}

/// Shows where cited figures come from (FR-COACH-06): what each is, its value,
/// where it comes from, the window, and how much and what kind of data stood
/// behind it. Then any figures the coach couldn't back with your data, and why.
Future<void> showStats(
  BuildContext context,
  List<StatRef> stats, [
  List<String> uncited = const [],
]) {
  final l10n = AppLocalizations.of(context);
  return showAppSheet<void>(
    context: context,
    backgroundColor: TokenColors.bgDeep,
    showDragHandle: true,
    builder: (context) => SafeArea(
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          0,
          TokenLayout.screenPaddingX,
          TokenSpace.s24,
        ),
        children: [
          SectionLabel(l10n.coachStatsTitle),
          const SizedBox(height: TokenSpace.s12),
          if (stats.isEmpty && uncited.isEmpty)
            Text(l10n.coachStatsMissing, style: TokenText.body),
          for (final stat in stats) ...[
            _StatDetail(stat: stat),
            const SizedBox(height: TokenSpace.s16),
          ],
          if (uncited.isNotEmpty) _Unchecked(figures: uncited),
        ],
      ),
    ),
  );
}

class _StatDetail extends StatelessWidget {
  const _StatDetail({required this.stat});

  final StatRef stat;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final value = stat.value;
    final coverage = stat.coverage;
    final quality = stat.quality;
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(stat.name ?? stat.label ?? '', style: TokenText.bodyS),
        if (value != null)
          Text(
            '${_number(value)} ${stat.unit ?? ''}'.trim(),
            style: TokenText.displayM,
          ),
        if (stat.origin case final origin?) Text(origin, style: TokenText.body),
        if (stat.from != null && stat.to != null)
          Text(l10n.coachStatWindow(stat.from!, stat.to!), style: muted),
        if (coverage != null)
          Text(l10n.coachStatCoverage((coverage * 100).round()), style: muted),
        if (quality != null) Text(_quality(l10n, quality), style: muted),
      ],
    );
  }

  static String _quality(AppLocalizations l10n, StatRefQuality quality) =>
      switch (quality) {
        StatRefQuality.measured => l10n.coachStatMeasured,
        StatRefQuality.mostlyMeasured => l10n.coachStatMostlyMeasured,
        StatRefQuality.mostlyEstimated => l10n.coachStatMostlyEstimated,
        StatRefQuality.mostlyFilledIn => l10n.coachStatMostlyFilledIn,
      };

  static String _number(num value) =>
      value == value.roundToDouble() ? value.toInt().toString() : '$value';
}

/// Figures in the text the coach couldn't back with a tool result, and why
/// that matters.
class _Unchecked extends StatelessWidget {
  const _Unchecked({required this.figures});

  final List<String> figures;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(l10n.coachUncheckedTitle),
        const SizedBox(height: TokenSpace.s8),
        Text(l10n.coachUncheckedWhy, style: TokenText.body),
        const SizedBox(height: TokenSpace.s8),
        for (final figure in figures)
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Text('• $figure', style: TokenText.bodyS),
          ),
      ],
    );
  }
}
