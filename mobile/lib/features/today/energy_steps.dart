import 'dart:math' as math;

/// What a row of the energy card's steps stands for.
enum EnergyStepKind { eaten, resting, active, steps, workouts, other }

/// One row of the steps: [kcal] moving the day from [from] to [to].
class EnergyStep {
  const EnergyStep(this.kind, this.kcal, this.from, this.to);

  final EnergyStepKind kind;
  final double kcal;
  final double from;
  final double to;
}

/// The day's energy as steps to the balance (FR-TRD-01): eating moves it
/// towards a surplus, each part of the burn back towards a deficit, each row
/// starting where the last one stopped, and the balance row lands where the
/// steps end, with the target marked.
///
/// Positions run along one axis, a deficit to the right (positive) and a
/// surplus to the left (negative), from [low] to [high]: whole steps of
/// [tidy] kcal that hold zero, every row, the balance and the target. A row
/// that rounds to nothing is left out. The phone and the web each work this
/// out, because an open day's resting burn grows by the minute on the device,
/// so `testdata/energy_steps.json` pins both copies (docs/RULES.md).
class EnergySteps {
  const EnergySteps({
    required this.rows,
    required this.deficit,
    required this.target,
    required this.low,
    required this.high,
  });

  /// Builds the steps. [parts] (steps, workouts, other) replace [active] when
  /// the day has them; [balance] is eaten less burnt (negative a deficit);
  /// [target] is the deficit aimed for, as a position on the axis.
  factory EnergySteps.of({
    num? eaten,
    num? resting,
    num? active,
    ({num steps, num workouts, num other})? parts,
    num? balance,
    num? target,
  }) {
    final rows = <EnergyStep>[];
    var at = 0.0;
    void add(EnergyStepKind kind, num? kcal, {int sign = 1}) {
      if (kcal == null || kcal.round() == 0) return;
      final to = at + sign * kcal.toDouble();
      rows.add(EnergyStep(kind, kcal.toDouble(), at, to));
      at = to;
    }

    add(EnergyStepKind.eaten, eaten, sign: -1);
    add(EnergyStepKind.resting, resting);
    if (parts != null) {
      add(EnergyStepKind.steps, parts.steps);
      add(EnergyStepKind.workouts, parts.workouts);
      add(EnergyStepKind.other, parts.other);
    } else {
      add(EnergyStepKind.active, active);
    }
    final deficit = balance == null ? null : -balance.toDouble();
    final reach = [
      0.0,
      for (final r in rows) r.to,
      ?deficit,
      ?target?.toDouble(),
    ];
    final low = (reach.reduce(math.min) / tidy).floor() * tidy;
    var high = (reach.reduce(math.max) / tidy).ceil() * tidy;
    if (high == low) high = low + tidy;
    return EnergySteps(
      rows: rows,
      deficit: deficit,
      target: target?.toDouble(),
      low: low,
      high: high,
    );
  }

  /// The axis runs in whole steps of this many kcal.
  static const double tidy = 250;

  final List<EnergyStep> rows;

  /// Where the balance row ends: the deficit, negative for a surplus. Null
  /// with no balance yet.
  final double? deficit;

  /// The target's mark, or null with no deficit target.
  final double? target;

  final double low;
  final double high;

  /// Where [kcal] sits along the axis, from 0 at [low] to 1 at [high].
  double share(double kcal) => (kcal - low) / (high - low);
}
