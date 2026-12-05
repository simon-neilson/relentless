part of 'session_summary_screen.dart';

// The summary's figures: against last time, the tiles and the energy notes.

/// The session against last time: on its type's headline total when it has
/// one (FR-TRN-40), otherwise on volume.
class _Comparison {
  _Comparison(
    this.workout, {
    this.weights = true,
    this.weightUnit = WeightUnit.kg,
  }) : headline = TrainFeatures.quantities ? workout.summary!.headline : null;

  final WorkoutView workout;

  /// The unit the session's volume shows in.
  final WeightUnit weightUnit;
  final WorkoutViewSummaryHeadline? headline;

  /// Whether the session is weights; one that isn't, with no headline, is
  /// its minutes, with nothing to compare (FR-TRN-40).
  final bool weights;

  bool get _minutes => headline == null && !weights;

  /// Last time's figure, if there was a last time.
  num? get previous => switch (headline) {
    final h? => h.previousValue,
    null when _minutes => null,
    null => workout.previousVolume,
  };

  bool get beat => switch (headline) {
    final h? => _beats(h),
    null => !_minutes && workout.beatPrevious == true,
  };

  /// Against last time, in percent; null with nothing to compare.
  num? get percent => switch (headline) {
    final h? => _change(h),
    null when _minutes => null,
    null => workout.summary!.percentChange,
  };

  String get value => switch (headline) {
    final h? => TrainFormat.load(h.value),
    null when _minutes => '${workout.summary!.durationMinutes ?? 0}',
    null => WeightFormat.volume(workout.volume, weightUnit),
  };

  String unit(AppLocalizations l10n) => switch (headline) {
    final h? => h.unit ?? '',
    null when _minutes => l10n.trainMinutesUnit,
    null => weightUnit.symbol(l10n),
  };

  /// How far toward last time's [previous] figure it got, 1 when it matched.
  double share(num previous) => switch (headline) {
    final h? => _share(h),
    null => ((workout.volume ?? 0) / previous).toDouble(),
  };

  /// Last time's [previous] figure in words.
  String lastTime(AppLocalizations l10n, num previous) => switch (headline) {
    final h? => l10n.trainLastTimeHeadline(
      h.name ?? '',
      TrainFormat.load(previous),
      h.unit ?? '',
    ),
    null when workout.weekNo != null && workout.weekNo! > 1 =>
      l10n.trainLastSessionWeek(
        workout.name ?? '',
        workout.weekNo! - 1,
        WeightFormat.volume(previous, weightUnit),
        weightUnit.symbol(l10n),
      ),
    null => l10n.trainLastSession(
      workout.name ?? '',
      WeightFormat.volume(previous, weightUnit),
      weightUnit.symbol(l10n),
    ),
  };

  /// Whether [h] beat last time, in the direction its type counts as better.
  static bool _beats(WorkoutViewSummaryHeadline h) {
    final value = h.value, previous = h.previousValue;
    if (value == null || previous == null) return false;
    return switch (h.better) {
      'LESS' => value < previous,
      'MORE' => value > previous,
      _ => false,
    };
  }

  /// [h] against last time, in percent; null with nothing to compare.
  static num? _change(WorkoutViewSummaryHeadline h) {
    final value = h.value, previous = h.previousValue;
    if (value == null || previous == null || previous == 0) return null;
    if (h.better != 'MORE' && h.better != 'LESS') return null;
    return (value - previous) / previous * 100;
  }

  /// How far toward last time's figure [h] got, 1 when it matched.
  static double _share(WorkoutViewSummaryHeadline h) {
    final value = h.value ?? 0, previous = h.previousValue ?? 0;
    if (h.better == 'LESS') {
      return value <= 0 ? 0 : (previous / value).toDouble();
    }
    return previous <= 0 ? 0 : (value / previous).toDouble();
  }
}

/// The hero card: whether it beat last time, the figure and the change, and
/// a bar toward last time's figure.
class _AgainstLastTime extends StatelessWidget {
  const _AgainstLastTime(this.comparison);

  final _Comparison comparison;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final previous = comparison.previous;
    final percent = comparison.percent;
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(TokenRadius.card),
        border: Border.all(color: TokenColors.borderGlass),
        boxShadow: const [TokenGlow.card],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (previous != null)
            comparison.beat
                ? GradientText(
                    l10n.trainBeatLastWeek,
                    style: TokenText.bodyS.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  )
                : Text(l10n.trainShortOfLastWeek, style: muted),
          const SizedBox(height: 10),
          Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Expanded(
                child: Text.rich(
                  TextSpan(
                    text: comparison.value,
                    style: TokenText.displayXL.copyWith(fontSize: 40),
                    children: [
                      TextSpan(
                        text: ' ${comparison.unit(l10n)}',
                        style: TokenText.body.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
              if (percent != null) _PercentPill(percent),
            ],
          ),
          if (previous != null && previous > 0) ...[
            const SizedBox(height: 10),
            _TargetBar(share: comparison.share(previous)),
            const SizedBox(height: 8),
            Text(
              comparison.lastTime(l10n, previous),
              style: TokenText.caption.copyWith(
                fontSize: 12,
                color: TokenColors.textMuted,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// The change against last time, in percent, on a pill.
class _PercentPill extends StatelessWidget {
  const _PercentPill(this.percent);

  final num percent;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
    decoration: BoxDecoration(
      color: TokenColors.accentLight,
      borderRadius: BorderRadius.circular(14),
    ),
    child: Text(
      TrainFormat.percent(percent),
      style: TokenText.bodyS.copyWith(
        fontWeight: FontWeight.w700,
        color: TokenColors.textOnGradient,
      ),
    ),
  );
}

/// Duration, sets, distance or count when the session has them, and the
/// active burn, which a session finished offline has once it's back online.
class _Tiles extends StatelessWidget {
  const _Tiles({
    required this.summary,
    required this.onPhone,
    this.weights = true,
    this.duration = true,
    this.burns = true,
  });

  final WorkoutViewSummary summary;
  final bool onPhone;

  /// Whether the session is weights: one that isn't shows sets only when it
  /// has some.
  final bool weights;

  /// Whether to show its length, which the hero shows when it has nothing
  /// else to lead with.
  final bool duration;

  /// Whether its type burns energy, so its active burn has a place.
  final bool burns;

  /// The distance covered, else the count, when the session has one.
  static Widget? _quantityTile(AppLocalizations l10n, SetTotals? totals) {
    if ((totals?.meters ?? 0) > 0) {
      return _Tile(
        label: l10n.trainDistance,
        value: TrainFormat.distance(totals!.meters),
      );
    }
    if ((totals?.count ?? 0) > 0) {
      return _Tile(label: l10n.trainCount, value: '${totals!.count}');
    }
    return null;
  }

  /// The active burn, or when it comes once a session finished offline is
  /// back online.
  String _active(AppLocalizations l10n) {
    if (summary.activeKcal case final kcal?) return l10n.trainKcal(kcal);
    return onPhone ? l10n.trainKcalWhenOnline : '–';
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final s = summary;
    final totals = TrainFeatures.quantities ? s.quantities : null;
    final tiles = <Widget>[
      if (duration)
        _Tile(
          label: l10n.trainDuration,
          value: l10n.trainMinutes(s.durationMinutes ?? 0),
        ),
      if (weights || (s.sets ?? 0) > 0)
        _Tile(label: l10n.trainSets, value: '${s.sets ?? 0}'),
      ?_quantityTile(l10n, totals),
      if (burns) _Tile(label: l10n.trainActive, value: _active(l10n)),
    ];
    if (tiles.isEmpty) return const SizedBox.shrink();
    return Row(
      children: [
        for (final (i, tile) in tiles.indexed) ...[
          if (i > 0) const SizedBox(width: 8),
          tile,
        ],
      ],
    );
  }
}

/// Says a session finished offline is worked out once it's back online.
class _OnPhoneNote extends StatelessWidget {
  const _OnPhoneNote();

  @override
  Widget build(BuildContext context) => _IconLine(
    icon: LucideIcons.cloudOff,
    colour: TokenColors.textMuted,
    text: AppLocalizations.of(context).trainSummaryOnPhone,
  );
}

/// The active burn added to today's, and where it came from.
class _KcalAdded extends StatelessWidget {
  const _KcalAdded({required this.kcal, required this.source});

  final int kcal;
  final String? source;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _IconLine(
      icon: LucideIcons.check,
      colour: TokenColors.accentLight,
      alignment: CrossAxisAlignment.center,
      text: switch (source) {
        'WATCH' => l10n.trainKcalFromWatch(kcal),
        'COACH' => l10n.trainKcalFromCoach(kcal),
        'LEARNED' => l10n.trainKcalLearned(kcal),
        _ => l10n.trainKcalEstimated(kcal),
      },
    );
  }
}

class _Tile extends StatelessWidget {
  const _Tile({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        decoration: BoxDecoration(
          color: TokenColors.surfaceGlass,
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          border: Border.all(color: TokenColors.borderGlass),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              label,
              style: TokenText.caption.copyWith(
                fontSize: 12,
                color: TokenColors.textMuted,
              ),
            ),
            FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(
                value,
                style: TokenText.displayM.copyWith(fontSize: 19),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.label, required this.children});

  final String label;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(TokenRadius.card),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [SectionLabel(label), ...children],
      ),
    );
  }
}
