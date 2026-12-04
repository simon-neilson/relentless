import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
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

/// A finished output: any prompt to seek care first (FR-COACH-08), then the
/// text and its charts, then a button listing where its figures come from
/// (FR-COACH-06).
class CoachOutputView extends StatelessWidget {
  const CoachOutputView({super.key, required this.output, this.previewBuilder});

  final CoachOutput output;

  /// Draws a setting change the coach offers (FR-TRD-11); without it, none
  /// are shown.
  final Widget Function(PreviewMarker preview)? previewBuilder;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final stats = output.stats ?? const <StatRef>[];
    final uncited = output.uncitedFigures ?? const <String>[];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final alert in output.alerts ?? const <MedicalAlert>[]) ...[
          MedicalAlertCard(alert: alert),
          const SizedBox(height: TokenSpace.s12),
        ],
        CoachMarkdown(
          output.bodyMd ?? '',
          chartBuilder: (chart) => ChartEmbed(chart: chart),
          previewBuilder: previewBuilder,
        ),
        if ((output.proposals ?? const []).isNotEmpty) ...[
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
              onPressed: () => showStats(context, stats),
              icon: const Icon(LucideIcons.listChecks, size: 18),
              label: Text(l10n.coachSources(stats.length)),
            ),
          ),
        ],
        if (uncited.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s12),
          Text(
            l10n.coachUncited(uncited.length),
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ],
    );
  }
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

/// Shows where cited figures come from (FR-COACH-06): what was asked for, the
/// value, the window, and how much data stood behind it.
Future<void> showStats(BuildContext context, List<StatRef> stats) {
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
          if (stats.isEmpty)
            Text(l10n.coachStatsMissing, style: TokenText.body),
          for (final stat in stats) ...[
            _StatDetail(stat: stat),
            const SizedBox(height: TokenSpace.s16),
          ],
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
    final mix = stat.provenanceMix ?? const <String, num>{};
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(stat.label ?? stat.tool ?? '', style: TokenText.bodyS),
        if (value != null)
          Text(
            '${_number(value)} ${stat.unit ?? ''}'.trim(),
            style: TokenText.displayM,
          ),
        if (stat.from != null && stat.to != null)
          Text(
            l10n.coachStatWindow(stat.from!, stat.to!),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        if (coverage != null)
          Text(
            l10n.coachStatCoverage((coverage * 100).round()),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        if (mix.isNotEmpty)
          Text(
            l10n.coachStatMix(
              _percent(mix['precise']),
              _percent(mix['estimated']),
              _percent(mix['reconstructed']),
            ),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
      ],
    );
  }

  static String _number(num value) =>
      value == value.roundToDouble() ? value.toInt().toString() : '$value';

  static int _percent(Object? share) =>
      share is num ? (share * 100).round() : 0;
}
