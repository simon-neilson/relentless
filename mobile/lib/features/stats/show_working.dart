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
import '../../ui/error_message.dart';
import '../../ui/section_label.dart';
import 'bmr_working.dart';
import 'figure_working.dart';
import 'stats_format.dart';
import 'working_ask.dart';
import 'working_suggestions.dart';

/// Which figure to explain (FR-TRD-06), as `GET /stats/explain` takes it.
///
/// [figure] is `bmr.estimate`, `energy.balance`, `energy.balanceSmoothed`, a
/// trend such as `weight.trend`, or `aggregate` with [metric], [window] and
/// [aggregation].
typedef WorkingQuery = ({
  String figure,
  String? date,
  String? metric,
  String? window,
  String? aggregation,
});

WorkingQuery workingFor(String figure, {DateTime? on}) => (
  figure: figure,
  date: on == null ? null : ApiDate.of(on),
  metric: null,
  window: null,
  aggregation: null,
);

final explanationProvider = FutureProvider.autoDispose
    .family<Explanation, WorkingQuery>(
      (ref, query) => ref
          .watch(apiProvider)
          .stats
          .getStatsExplain(
            figure: query.figure,
            date: query.date,
            metric: query.metric,
            window: query.window,
            aggregation: query.aggregation,
          ),
      retry: (_, _) => null,
    );

/// Opens Show the working for a figure, as a sheet over the screen.
Future<void> showWorking(BuildContext context, WorkingQuery query) {
  return showAppSheet<void>(
    context: context,
    // Over the bottom bar, not under it.
    useRootNavigator: true,
    isScrollControlled: true,
    useSafeArea: true,
    showDragHandle: true,
    backgroundColor: TokenColors.bgBase,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(
        top: Radius.circular(TokenRadius.card),
      ),
    ),
    builder: (_) => DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.85,
      maxChildSize: 0.95,
      minChildSize: 0.4,
      builder: (context, controller) => Column(
        children: [
          Expanded(
            child: WorkingPanel(query: query, controller: controller),
          ),
          // Every sheet with its own working can be asked about (FR-TRD-11).
          if (query.figure != 'aggregate') AskAboutFigureBar(query: query),
        ],
      ),
    ),
  );
}

/// The Show the working panel: the formula with the actual numbers, the window
/// and how much data was behind it, the days and sources, the settings applied
/// and a plain-English explanation (FR-TRD-06).
class WorkingPanel extends ConsumerWidget {
  const WorkingPanel({super.key, required this.query, this.controller});

  final WorkingQuery query;
  final ScrollController? controller;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final explanation = ref.watch(explanationProvider(query));
    return ListView(
      controller: controller,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        0,
        TokenLayout.screenPaddingX,
        TokenSpace.s28,
      ),
      children: [
        SectionLabel(l10n.workingTitle),
        const SizedBox(height: TokenSpace.s8),
        ...switch (explanation) {
          AsyncData(:final value) => _content(context, l10n, value),
          AsyncError(:final error) => [
            ErrorMessage(ApiProblem.from(error).message(l10n)),
            TextButton(
              onPressed: () => ref.invalidate(explanationProvider(query)),
              child: Text(l10n.tryAgain),
            ),
          ],
          _ => [
            const Padding(
              padding: EdgeInsets.all(TokenSpace.s24),
              child: Center(child: CircularProgressIndicator()),
            ),
          ],
        },
      ],
    );
  }

  List<Widget> _content(
    BuildContext context,
    AppLocalizations l10n,
    Explanation e,
  ) {
    final pictures = e.bmr != null;
    return [
      Semantics(
        header: true,
        child: Text(e.label ?? '', style: TokenText.title),
      ),
      const SizedBox(height: TokenSpace.s4),
      Text.rich(
        TextSpan(
          text: StatsFormat.inUnit(e.value, e.unit),
          children: [
            if (e.unit != null)
              TextSpan(
                text: ' ${pictures ? l10n.workingPerDay : e.unit}',
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
          ],
        ),
        style: TokenText.displayXL,
      ),
      // Resting burn is shown as pictures (FR-TRD-06): the sum, what's driving
      // it, how it got to today's figure and the last 4 weeks. Its notes and
      // paragraph move into How it's worked out.
      if (pictures) ...[
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.workingBmrLead,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s14),
        BmrWorkingView(explanation: e),
        const SizedBox(height: TokenLayout.cardGap),
        CoachSuggestionsCard(figure: e.figure ?? query.figure, date: e.date),
      ] else if (e.picture case final picture?) ...[
        // Every other figure as pictures too (FR-TRD-06): its equation and
        // its last four weeks; the paragraph moves into How it's worked out.
        const SizedBox(height: TokenSpace.s14),
        FigureWorkingView(explanation: e, picture: picture),
        // Suggestions only where the figure has settings to change.
        if ((e.settings ?? const []).isNotEmpty) ...[
          const SizedBox(height: TokenLayout.cardGap),
          CoachSuggestionsCard(figure: e.figure ?? query.figure, date: e.date),
        ],
        for (final note in e.notes ?? const <String>[]) ...[
          const SizedBox(height: TokenSpace.s10),
          _Note(note),
        ],
      ] else ...[
        for (final note in e.notes ?? const <String>[]) ...[
          const SizedBox(height: TokenSpace.s10),
          _Note(note),
        ],
        // In layers (app review, recommendation 16): one plain sentence, then
        // the numbers that went in, then how it's worked out for anyone who
        // wants it.
        const SizedBox(height: TokenSpace.s14),
        Text(e.summary ?? '', style: TokenText.body),
      ],
      // Today's energy figures show what they're made of (FR-TRD-08): the
      // sources or meals, and which counted. Their numbers stay a layer down.
      if ((e.parts ?? const []).isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s20),
        SectionLabel(l10n.workingBreakdown),
        const SizedBox(height: TokenSpace.s4),
        for (final part in e.parts!) _PartRow(part: part, l10n: l10n),
      ] else if (!pictures && (e.steps ?? const []).isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s20),
        SectionLabel(l10n.workingYourNumbers),
        const SizedBox(height: TokenSpace.s4),
        for (final step in e.steps!)
          _Row(
            leading: '',
            title: step.label ?? '',
            trailing: step.value == null
                ? StatsFormat.missing
                : '${StatsFormat.twoDp(step.value)}${step.unit == null ? '' : ' ${step.unit}'}',
          ),
      ],
      const SizedBox(height: TokenSpace.s12),
      Theme(
        data: Theme.of(context).copyWith(dividerColor: Colors.transparent),
        child: ExpansionTile(
          key: const ValueKey('workingHow'),
          tilePadding: EdgeInsets.zero,
          childrenPadding: EdgeInsets.zero,
          expandedCrossAxisAlignment: CrossAxisAlignment.start,
          title: Text(l10n.workingHow, style: TokenText.bodyS),
          trailing: const Icon(
            LucideIcons.chevronDown,
            size: 18,
            color: TokenColors.textMuted,
          ),
          children: [
            if (pictures)
              for (final note in e.notes ?? const <String>[]) ...[
                const SizedBox(height: TokenSpace.s10),
                _Note(note),
              ],
            if (pictures || e.picture != null) ...[
              const SizedBox(height: TokenSpace.s14),
              Text(e.summary ?? '', style: TokenText.bodyS),
            ],
            ..._details(l10n, e),
          ],
        ),
      ),
    ];
  }

  /// How the figure is worked out: the formula with the user's numbers, the
  /// window, the data behind it, and the settings applied (FR-TRD-06).
  List<Widget> _details(AppLocalizations l10n, Explanation e) {
    final dates = DateFormat('d MMM yyyy', 'en_AU');
    final window = e.window;
    return [
      if ((e.formula ?? '').isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s20),
        SectionLabel(l10n.workingFormula),
        const SizedBox(height: TokenSpace.s8),
        _Code(e.formula!),
        const SizedBox(height: TokenSpace.s8),
        SectionLabel(l10n.workingWithYourNumbers),
        const SizedBox(height: TokenSpace.s8),
        _Code(e.worked ?? ''),
      ],
      const SizedBox(height: TokenSpace.s20),
      SectionLabel(l10n.workingWindow),
      const SizedBox(height: TokenSpace.s8),
      if (window != null)
        Text(
          l10n.workingWindowRange(
            dates.format(ApiDate.parse(window.from!)),
            dates.format(ApiDate.parse(window.to!)),
            window.days ?? 0,
          ),
          style: TokenText.bodyS,
        ),
      const SizedBox(height: TokenSpace.s4),
      Text(
        l10n.workingCoverage(StatsFormat.percent(e.coverage), e.daysUsed ?? 0),
        style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
      ),
      if (e.provenanceMix case final Mix mix) ...[
        const SizedBox(height: TokenSpace.s8),
        ProvenanceBar(mix: mix),
      ],
      if ((e.steps ?? const []).isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s20),
        SectionLabel(l10n.workingSteps),
        const SizedBox(height: TokenSpace.s4),
        for (final step in e.steps!)
          _Row(
            leading: step.symbol ?? '',
            title: step.label ?? '',
            trailing: step.value == null
                ? StatsFormat.missing
                : '${StatsFormat.twoDp(step.value)}${step.unit == null ? '' : ' ${step.unit}'}',
          ),
      ],
      if ((e.inputs ?? const []).isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s20),
        SectionLabel(l10n.workingDays),
        const SizedBox(height: TokenSpace.s4),
        for (final day in e.inputs!) _DayRow(day: day, l10n: l10n),
      ],
      if ((e.settings ?? const []).isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s20),
        SectionLabel(l10n.workingSettings),
        const SizedBox(height: TokenSpace.s4),
        for (final setting in e.settings!)
          _Row(
            leading: '',
            title: setting.key ?? '',
            subtitle: setting.description,
            trailing: setting.value == null
                ? l10n.workingNotSet
                : '${setting.value}',
          ),
      ],
      const SizedBox(height: TokenSpace.s16),
      Text(
        l10n.workingParams(e.paramsHash ?? ''),
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
    ];
  }
}

/// Shares of precise, estimated and reconstructed data, as a bar with a key.
class ProvenanceBar extends StatelessWidget {
  const ProvenanceBar({super.key, required this.mix});

  final Mix mix;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final parts = [
      (mix.precise ?? 0, TokenColors.textPrimary, l10n.provenancePrecise),
      (mix.estimated ?? 0, TokenColors.accentLight, l10n.provenanceEstimated),
      (
        mix.reconstructed ?? 0,
        TokenColors.accentBlue,
        l10n.provenanceReconstructed,
      ),
    ];
    final total = parts.fold<num>(0, (sum, p) => sum + p.$1);
    if (total <= 0) {
      return Text(
        l10n.workingNoData,
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(4),
          child: SizedBox(
            height: 8,
            child: Row(
              children: [
                for (final (share, color, _) in parts)
                  if (share > 0)
                    Expanded(
                      flex: (share * 1000).round().clamp(1, 1000),
                      child: ColoredBox(color: color),
                    ),
              ],
            ),
          ),
        ),
        const SizedBox(height: TokenSpace.s4),
        Text(
          [
            for (final (share, _, label) in parts)
              if (share > 0) '$label ${StatsFormat.percent(share)}',
          ].join(' · '),
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );
  }
}

class _Note extends StatelessWidget {
  const _Note(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    final warning =
        text.startsWith('Low confidence') ||
        text.startsWith("Can't be trusted");
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(
          color: warning ? TokenColors.statusWarning : TokenColors.borderGlass,
        ),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(
            warning ? LucideIcons.triangleAlert : LucideIcons.info,
            size: 18,
            color: warning
                ? TokenColors.statusWarning
                : TokenColors.accentLight,
          ),
          const SizedBox(width: TokenSpace.s10),
          Expanded(child: Text(text, style: TokenText.bodyS)),
        ],
      ),
    );
  }
}

class _Code extends StatelessWidget {
  const _Code(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: SelectableText(
        text,
        style: TokenText.bodyS.copyWith(
          fontFeatures: const [FontFeature.tabularFigures()],
          height: 1.6,
        ),
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row({
    required this.leading,
    required this.title,
    required this.trailing,
    this.subtitle,
  });

  final String leading;
  final String title;
  final String? subtitle;
  final String trailing;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (leading.isNotEmpty)
            SizedBox(
              width: 64,
              child: Text(
                leading,
                style: TokenText.bodyS.copyWith(color: TokenColors.accentLight),
              ),
            ),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(title, style: TokenText.bodyS),
                if (subtitle != null && subtitle!.isNotEmpty)
                  Text(
                    subtitle!,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(width: TokenSpace.s8),
          Text(trailing, style: TokenText.bodyS),
        ],
      ),
    );
  }
}

/// One line of a figure's breakdown (FR-TRD-08): a group such as Steps or a
/// meal, with a tick when it counts, or an entry within it, indented.
class _PartRow extends StatelessWidget {
  const _PartRow({required this.part, required this.l10n});

  final BreakdownPart part;
  final AppLocalizations l10n;

  @override
  Widget build(BuildContext context) {
    final entry = (part.level ?? 0) > 0;
    final counted = part.counted;
    final value = part.value == null
        ? ''
        : '${StatsFormat.whole(part.value)}${part.unit == null ? '' : ' ${part.unit}'}';
    final muted = counted == false;
    final detail = part.detail;
    return Semantics(
      label: [
        part.label ?? '',
        if (value.isNotEmpty) value,
        if (detail != null && detail.isNotEmpty) detail,
        if (counted != null)
          counted ? l10n.workingCounted : l10n.workingNotCounted,
      ].join('. '),
      excludeSemantics: true,
      child: Padding(
        padding: EdgeInsets.only(
          left: entry ? TokenSpace.s24 : 0,
          top: entry ? TokenSpace.s4 : TokenSpace.s10,
          bottom: TokenSpace.s4,
        ),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (!entry && counted != null) ...[
              Icon(
                counted ? LucideIcons.circleCheck : LucideIcons.circleDashed,
                size: 16,
                color: counted
                    ? TokenColors.accentLight
                    : TokenColors.textMuted,
              ),
              const SizedBox(width: TokenSpace.s8),
            ],
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    part.label ?? '',
                    style: (entry ? TokenText.caption : TokenText.bodyS)
                        .copyWith(
                          color: muted || entry
                              ? TokenColors.textMuted
                              : TokenColors.textPrimary,
                        ),
                  ),
                  if (detail != null && detail.isNotEmpty)
                    Text(
                      detail,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  if (!entry && counted == false)
                    Text(
                      l10n.workingPartNotCounted,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                ],
              ),
            ),
            const SizedBox(width: TokenSpace.s8),
            Text(
              value,
              style: (entry ? TokenText.caption : TokenText.bodyS).copyWith(
                color: muted || entry
                    ? TokenColors.textMuted
                    : TokenColors.textPrimary,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _DayRow extends StatelessWidget {
  const _DayRow({required this.day, required this.l10n});

  final InputDay day;
  final AppLocalizations l10n;

  @override
  Widget build(BuildContext context) {
    final date = DateFormat(
      'EEE d MMM',
      'en_AU',
    ).format(ApiDate.parse(day.date!));
    final parts = [
      if (day.intake != null)
        l10n.workingDayIntake(StatsFormat.whole(day.intake)),
      if (day.active != null)
        l10n.workingDayActive(StatsFormat.whole(day.active)),
      if (day.weighIn != null)
        l10n.workingDayWeighIn(StatsFormat.oneDp(day.weighIn)),
      if (day.intake == null && day.weighIn == null && day.value != null)
        StatsFormat.oneDp(day.value),
    ];
    final counted = day.counted ?? false;
    return Semantics(
      label:
          '$date. ${parts.join(', ')}. ${counted ? l10n.workingCounted : l10n.workingNotCounted}. ${day.source ?? ''}',
      excludeSemantics: true,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
        child: Row(
          children: [
            Icon(
              counted ? LucideIcons.circleCheck : LucideIcons.circleDashed,
              size: 16,
              color: counted ? TokenColors.accentLight : TokenColors.textMuted,
            ),
            const SizedBox(width: TokenSpace.s8),
            SizedBox(width: 88, child: Text(date, style: TokenText.bodyS)),
            Expanded(
              child: Text(
                parts.isEmpty ? l10n.workingDayNothing : parts.join(' · '),
                style: TokenText.caption.copyWith(
                  color: counted
                      ? TokenColors.textPrimary
                      : TokenColors.textMuted,
                ),
              ),
            ),
            Text(
              day.source ?? '',
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
      ),
    );
  }
}
