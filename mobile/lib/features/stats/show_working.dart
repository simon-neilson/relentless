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
import 'body_units.dart';
import 'figure_working.dart';
import 'stats_format.dart';
import 'working_ask.dart';
import 'working_preview.dart';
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
          AsyncData(:final value) => _content(
            context,
            l10n,
            value,
            ref.watch(bodyWeightUnitProvider).symbol(l10n),
          ),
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
    String weightUnit,
  ) {
    final pictures = e.bmr != null;
    return [
      Semantics(
        header: true,
        child: Text(e.label ?? '', style: TokenText.title),
      ),
      const SizedBox(height: TokenSpace.s4),
      _figure(l10n, e),
      // Resting burn leads with the answer (FR-TRD-06): what it is, how sure
      // it is, why in two lines and the one thing to do. Then its pictures:
      // the equation it's solved from, the days and weigh-ins behind it, and
      // how far they moved it. The lines of arithmetic are a tap away, and
      // the coach's card comes after them: it's about the settings, which the
      // full working lists.
      if (pictures) ...[
        const SizedBox(height: TokenSpace.s8),
        BmrWorkingView(explanation: e),
        BmrPictures(explanation: e),
      ] else if (e.picture case final picture?)
        ..._figurePictures(e, picture)
      else
        ..._plain(e),
      ..._madeOf(l10n, e),
      const SizedBox(height: TokenSpace.s12),
      _WorkingTile(
        title: pictures ? l10n.workingFull : l10n.workingHow,
        children: [..._fullLead(e), ..._details(l10n, e, weightUnit)],
      ),
      // Suggestions are about a figure's settings, so only once there's one.
      if (pictures && e.value != null) ...[
        const SizedBox(height: TokenSpace.s8),
        CoachSuggestionsCard(figure: e.figure ?? query.figure, date: e.date),
      ],
    ];
  }

  /// The figure and its unit, or that there's no figure yet.
  static Widget _figure(AppLocalizations l10n, Explanation e) {
    final pictures = e.bmr != null;
    if (pictures && e.value == null) {
      return Text(l10n.workingNoFigure, style: TokenText.displayL);
    }
    return Text.rich(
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
    );
  }

  /// Every other figure as pictures too (FR-TRD-06): its equation and its
  /// last four weeks; the paragraph moves into How it's worked out.
  List<Widget> _figurePictures(Explanation e, ExplanationPicture picture) => [
    const SizedBox(height: TokenSpace.s14),
    FigureWorkingView(explanation: e, picture: picture),
    // Suggestions only where the figure has settings to change.
    if ((e.settings ?? const []).isNotEmpty) ...[
      const SizedBox(height: TokenLayout.cardGap),
      CoachSuggestionsCard(figure: e.figure ?? query.figure, date: e.date),
    ],
    ..._notes(e.notes),
  ];

  /// In layers (app review, recommendation 16): the notes, one plain
  /// sentence, then the numbers that went in, then how it's worked out for
  /// anyone who wants it.
  static List<Widget> _plain(Explanation e) => [
    ..._notes(e.notes),
    const SizedBox(height: TokenSpace.s14),
    Text(e.summary ?? '', style: TokenText.body),
  ];

  static List<Widget> _notes(List<String>? notes) => [
    for (final note in notes ?? const <String>[]) ...[
      const SizedBox(height: TokenSpace.s10),
      WorkingNote(note),
    ],
  ];

  /// Today's energy figures show what they're made of (FR-TRD-08): the
  /// sources or meals, and which counted. Their numbers stay a layer down.
  /// Otherwise a figure without pictures lists the numbers that went in.
  static List<Widget> _madeOf(AppLocalizations l10n, Explanation e) {
    final pictures = e.bmr != null;
    if ((e.parts ?? const []).isNotEmpty) {
      return [
        const SizedBox(height: TokenSpace.s20),
        // Resting burn's parts are how much of today's has gone by.
        SectionLabel(pictures ? l10n.workingTodaySoFar : l10n.workingBreakdown),
        const SizedBox(height: TokenSpace.s4),
        for (final part in e.parts!) _PartRow(part: part, l10n: l10n),
      ];
    }
    if (pictures || (e.steps ?? const []).isEmpty) return const [];
    return [
      const SizedBox(height: TokenSpace.s20),
      SectionLabel(l10n.workingYourNumbers),
      const SizedBox(height: TokenSpace.s4),
      for (final step in e.steps!)
        _Row(
          leading: '',
          title: step.label ?? '',
          trailing: _stepValue(step.value, step.unit),
        ),
    ];
  }

  /// What the full working opens with: resting burn's notes not already
  /// said, under the figure or with the picture of the days; or the
  /// paragraph a figure's pictures moved here.
  static List<Widget> _fullLead(Explanation e) {
    if (e.bmr case final bmr?) {
      return [
        for (final note in e.notes ?? const <String>[])
          if (!(bmr.notes ?? const <String>[]).contains(note) &&
              !(bmr.dayNotes ?? const <String>[]).contains(note)) ...[
            const SizedBox(height: TokenSpace.s10),
            WorkingNote(note),
          ],
      ];
    }
    if (e.picture == null) return const [];
    return [
      const SizedBox(height: TokenSpace.s14),
      Text(e.summary ?? '', style: TokenText.bodyS),
    ];
  }

  static final _share = NumberFormat('#,##0.###', 'en_AU');

  /// A number in the working, as the lines above it show it: whole kcal, and
  /// anything else without places it doesn't need.
  static String _stepValue(num? value, String? unit) {
    if (value == null) return StatsFormat.missing;
    // A share reads as it does in the lines above it: 3.5%.
    if (unit == '%') return '${_share.format(value)}%';
    final text = unit == 'kcal'
        ? StatsFormat.whole(value)
        : StatsFormat.tidy(value);
    return unit == null ? text : '$text $unit';
  }

  /// The days behind the figure, one row each. A run of days with nothing on
  /// them is one row, so weeks away don't fill the list.
  static List<Widget> _dayRows(
    AppLocalizations l10n,
    List<InputDay> days,
    String unit,
  ) {
    const foldFrom = 3;
    final rows = <Widget>[];
    for (var i = 0; i < days.length; i++) {
      var end = i;
      while (end < days.length && _DayRow.nothingOn(days[end])) {
        end++;
      }
      if (end - i >= foldFrom) {
        rows.add(_DayRunRow(from: days[i], to: days[end - 1], l10n: l10n));
        i = end - 1;
      } else {
        rows.add(_DayRow(day: days[i], l10n: l10n, unit: unit));
      }
    }
    return rows;
  }

  /// How the figure is worked out: the formula with the user's numbers, the
  /// window, the data behind it, and the settings applied (FR-TRD-06).
  /// [weightUnit] is what the server writes weights in: the body-weight unit
  /// (FR-MEAS-02).
  List<Widget> _details(
    AppLocalizations l10n,
    Explanation e,
    String weightUnit,
  ) => [
    if ((e.formula ?? '').isNotEmpty) ..._formula(l10n, e),
    ..._window(l10n, e),
    ..._stepsAndDays(l10n, e, weightUnit),
    if ((e.settings ?? const []).isNotEmpty) ..._settings(l10n, e),
    const SizedBox(height: TokenSpace.s16),
    Text(
      l10n.workingParams(e.paramsHash ?? ''),
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
  ];

  /// The formula, then with your numbers in it.
  static List<Widget> _formula(AppLocalizations l10n, Explanation e) => [
    const SizedBox(height: TokenSpace.s20),
    SectionLabel(l10n.workingFormula),
    const SizedBox(height: TokenSpace.s8),
    _Code(e.formula!),
    const SizedBox(height: TokenSpace.s8),
    SectionLabel(l10n.workingWithYourNumbers),
    const SizedBox(height: TokenSpace.s8),
    _Code(e.worked ?? ''),
    const SizedBox(height: TokenSpace.s8),
    Text(
      l10n.workingRounded,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
  ];

  /// The days it looks at, and how many of them had data.
  static List<Widget> _window(AppLocalizations l10n, Explanation e) {
    final dates = DateFormat('d MMM yyyy', 'en_AU');
    final window = e.window;
    return [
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
      // Resting burn's picture of its days says how many counted, so it isn't
      // said again here.
      if (e.bmr == null) ...[
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.workingCoverage(
            StatsFormat.percent(e.coverage),
            e.daysUsed ?? 0,
          ),
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
        if (e.provenanceMix case final Mix mix) ...[
          const SizedBox(height: TokenSpace.s8),
          ProvenanceBar(mix: mix),
        ],
      ],
    ];
  }

  /// The steps of the sum, then the days behind it.
  static List<Widget> _stepsAndDays(
    AppLocalizations l10n,
    Explanation e,
    String weightUnit,
  ) => [
    if ((e.steps ?? const []).isNotEmpty) ...[
      const SizedBox(height: TokenSpace.s20),
      SectionLabel(l10n.workingSteps),
      const SizedBox(height: TokenSpace.s4),
      for (final step in e.steps!)
        _Row(
          leading: step.symbol ?? '',
          title: step.label ?? '',
          trailing: _stepValue(step.value, step.unit),
        ),
    ],
    if ((e.inputs ?? const []).isNotEmpty) ...[
      const SizedBox(height: TokenSpace.s20),
      // Resting burn's rows say whether each day counts, not where it's from.
      SectionLabel(e.bmr == null ? l10n.workingDays : l10n.workingDaysOneByOne),
      const SizedBox(height: TokenSpace.s4),
      // A trend's readings are in its own unit; elsewhere they're weigh-ins.
      ..._dayRows(
        l10n,
        e.inputs!,
        (e.figure ?? '').endsWith('.trend') ? e.unit ?? '' : weightUnit,
      ),
    ],
  ];

  /// The settings applied, in plain words.
  static List<Widget> _settings(AppLocalizations l10n, Explanation e) => [
    const SizedBox(height: TokenSpace.s20),
    SectionLabel(l10n.workingSettings),
    const SizedBox(height: TokenSpace.s4),
    for (final setting in e.settings!)
      _Row(
        leading: '',
        // In plain words, as the coach and its suggestions name it.
        title: setting.name ?? setting.key ?? '',
        subtitle: setting.description,
        // In plain words too: days, a percentage, on or off.
        trailing: settingValueText(l10n, setting.key ?? '', setting.value),
      ),
  ];
}

/// The row that opens the working behind a figure. Its chevron turns over
/// while it's open, so it never points down at what's already showing.
class _WorkingTile extends StatefulWidget {
  const _WorkingTile({required this.title, required this.children});

  final String title;
  final List<Widget> children;

  @override
  State<_WorkingTile> createState() => _WorkingTileState();
}

class _WorkingTileState extends State<_WorkingTile> {
  bool _open = false;

  @override
  Widget build(BuildContext context) {
    return Theme(
      data: Theme.of(context).copyWith(dividerColor: Colors.transparent),
      child: ExpansionTile(
        key: const ValueKey('workingHow'),
        tilePadding: EdgeInsets.zero,
        childrenPadding: EdgeInsets.zero,
        expandedCrossAxisAlignment: CrossAxisAlignment.start,
        onExpansionChanged: (open) => setState(() => _open = open),
        title: Text(widget.title, style: TokenText.bodyS),
        trailing: AnimatedRotation(
          turns: _open ? 0.5 : 0,
          duration: MediaQuery.of(context).disableAnimations
              ? Duration.zero
              : TokenMotion.fast,
          child: const Icon(
            LucideIcons.chevronDown,
            size: 18,
            color: TokenColors.textMuted,
          ),
        ),
        children: widget.children,
      ),
    );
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
      // One paragraph for each line of working, so a line that wraps on a
      // narrow screen still reads as one line.
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final (i, line) in text.split('\n').indexed) ...[
            if (i > 0) const SizedBox(height: TokenSpace.s8),
            // A line of working is read, not lined up in columns.
            SelectableText(
              line,
              style: workingProse(TokenText.bodyS.copyWith(height: 1.4)),
            ),
          ],
        ],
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
                // Words are read, not lined up in columns as the value is.
                Text(title, style: workingProse(TokenText.bodyS)),
                if (subtitle != null && subtitle!.isNotEmpty)
                  Text(
                    subtitle!,
                    style: workingProse(
                      TokenText.caption.copyWith(color: TokenColors.textMuted),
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

  bool get _entry => (part.level ?? 0) > 0;

  /// The figure and its unit, or nothing.
  String get _value => part.value == null
      ? ''
      : '${StatsFormat.whole(part.value)}${part.unit == null ? '' : ' ${part.unit}'}';

  /// What a screen reader says: the label, figure, detail and whether it
  /// counted.
  String get _semantics {
    final counted = part.counted;
    final detail = part.detail;
    return [
      part.label ?? '',
      if (_value.isNotEmpty) _value,
      if (detail != null && detail.isNotEmpty) detail,
      if (counted != null)
        counted ? l10n.workingCounted : l10n.workingNotCounted,
    ].join('. ');
  }

  /// A part's own text: muted for an entry under it, or one not counted.
  TextStyle get _style =>
      (_entry ? TokenText.caption : TokenText.bodyS).copyWith(
        color: part.counted == false || _entry
            ? TokenColors.textMuted
            : TokenColors.textPrimary,
      );

  @override
  Widget build(BuildContext context) {
    final entry = _entry;
    final counted = part.counted;
    return Semantics(
      label: _semantics,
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
            Expanded(child: _texts()),
            const SizedBox(width: TokenSpace.s8),
            Text(_value, style: _style),
          ],
        ),
      ),
    );
  }

  /// The label, its detail, and that it didn't count.
  Widget _texts() {
    final detail = part.detail;
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(part.label ?? '', style: _style),
        if (detail != null && detail.isNotEmpty) Text(detail, style: muted),
        if (!_entry && part.counted == false)
          Text(l10n.workingPartNotCounted, style: muted),
      ],
    );
  }
}

/// A run of days with nothing logged on any of them, as one row.
class _DayRunRow extends StatelessWidget {
  const _DayRunRow({required this.from, required this.to, required this.l10n});

  final InputDay from;
  final InputDay to;
  final AppLocalizations l10n;

  @override
  Widget build(BuildContext context) {
    final dates = DateFormat('d MMM', 'en_AU');
    final first = ApiDate.parse(from.date!);
    final last = ApiDate.parse(to.date!);
    final range = l10n.workingDayRun(dates.format(first), dates.format(last));
    final days = l10n.workingNDays(last.difference(first).inDays + 1);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
      child: Row(
        children: [
          const Icon(
            LucideIcons.circleDashed,
            size: 16,
            color: TokenColors.textMuted,
          ),
          const SizedBox(width: TokenSpace.s8),
          Expanded(
            child: Text.rich(
              TextSpan(
                text: range,
                children: [
                  TextSpan(
                    text: ' · $days · ${l10n.workingDayNothing}',
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ),
              style: TokenText.bodyS,
            ),
          ),
        ],
      ),
    );
  }
}

class _DayRow extends StatelessWidget {
  const _DayRow({required this.day, required this.l10n, required this.unit});

  final InputDay day;
  final AppLocalizations l10n;

  /// The unit of the day's reading.
  final String unit;

  static const double _iconSize = 16;

  /// Whether nothing was logged on the day at all: no food, no activity, no
  /// weigh-in, and no value of its own.
  static bool nothingOn(InputDay day) =>
      day.intake == null &&
      day.active == null &&
      day.weighIn == null &&
      day.value == null &&
      !(day.counted ?? false);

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
        l10n.workingDayWeighIn(StatsFormat.oneDp(day.weighIn), unit),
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
        // The day and what it is to the figure on one line, and what was
        // logged on it under that, so neither wraps on a narrow phone.
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Icon(
                  counted ? LucideIcons.circleCheck : LucideIcons.circleDashed,
                  size: _iconSize,
                  color: counted
                      ? TokenColors.accentLight
                      : TokenColors.textMuted,
                ),
                const SizedBox(width: TokenSpace.s8),
                Expanded(child: Text(date, style: TokenText.bodyS)),
                // A day with nothing on it says so on the line below.
                if (parts.isNotEmpty)
                  Text(
                    day.source ?? '',
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
              ],
            ),
            Padding(
              padding: const EdgeInsets.only(left: _iconSize + TokenSpace.s8),
              child: Text(
                parts.isEmpty ? l10n.workingDayNothing : parts.join(' · '),
                style: TokenText.caption.copyWith(
                  color: counted
                      ? TokenColors.textPrimary
                      : TokenColors.textMuted,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
