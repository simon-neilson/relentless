import 'package:intl/intl.dart' hide TextDirection;
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../stats/stats_format.dart';

/// A metric's own figures in the period, newest first (Simon, 5 Dec 2026):
/// the readings behind a trend, each with how far it sits from the trend
/// that day, or a daily total's figure for each day. The latest few show,
/// and See all opens the rest.
class ReadingsCard extends StatefulWidget {
  const ReadingsCard({super.key, required this.trend, required this.readings});

  final TrendResponse trend;

  /// The figures are readings with a trend through them (a measurement), so
  /// each says how far it is from the trend; else they're each day's total.
  final bool readings;

  /// How many show before See all.
  static const shown = 6;

  @override
  State<ReadingsCard> createState() => _ReadingsCardState();
}

class _ReadingsCardState extends State<ReadingsCard> {
  bool _all = false;

  static final _day = DateFormat('EEE d MMM', 'en_AU');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rows = [
      for (final p in (widget.trend.series ?? const <TrendPoint>[]).reversed)
        if ((DateTime.tryParse(p.date ?? ''), p.value) case (
          final date?,
          final value?,
        ))
          (date: date, value: value.toDouble(), trend: p.trend?.toDouble()),
    ];
    if (rows.isEmpty) return const SizedBox.shrink();
    final more = rows.length > ReadingsCard.shown;
    final listed = _all || !more ? rows : rows.take(ReadingsCard.shown);
    return GlassCard(
      key: const ValueKey('readingsCard'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  (widget.readings
                          ? l10n.readingsTitle
                          : l10n.readingsEachDayTitle)
                      .toUpperCase(),
                  style: TokenText.label.copyWith(color: TokenColors.textMuted),
                ),
              ),
              if (more)
                TextButton(
                  key: const ValueKey('readingsSeeAll'),
                  onPressed: () => setState(() => _all = !_all),
                  child: Text(
                    _all
                        ? l10n.readingsShowFewer
                        : l10n.readingsSeeAll(rows.length),
                  ),
                ),
            ],
          ),
          for (final (i, r) in listed.indexed)
            _Row(
              day: _day.format(r.date),
              value: StatsFormat.inUnit(r.value, widget.trend.unit),
              unit: widget.trend.unit,
              vsTrend: widget.readings && r.trend != null
                  ? l10n.readingsVsTrend(StatsFormat.change(r.value - r.trend!))
                  : null,
              last: i == listed.length - 1,
            ),
        ],
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row({
    required this.day,
    required this.value,
    required this.unit,
    required this.vsTrend,
    required this.last,
  });

  final String day;
  final String value;
  final String? unit;
  final String? vsTrend;
  final bool last;

  @override
  Widget build(BuildContext context) {
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final unit = this.unit;
    final vsTrend = this.vsTrend;
    return Container(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s10),
      decoration: BoxDecoration(
        border: last
            ? null
            : const Border(bottom: BorderSide(color: TokenColors.borderFaint)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.baseline,
        textBaseline: TextBaseline.alphabetic,
        children: [
          Expanded(child: Text(day, style: TokenText.bodyS)),
          Text.rich(
            TextSpan(
              text: value,
              style: TokenText.title,
              children: [
                if (unit != null && unit.isNotEmpty)
                  TextSpan(text: ' $unit', style: muted),
              ],
            ),
          ),
          if (vsTrend != null)
            SizedBox(
              width: 104,
              child: Text(vsTrend, style: muted, textAlign: TextAlign.right),
            ),
        ],
      ),
    );
  }
}
