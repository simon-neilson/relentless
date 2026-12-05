import 'dart:math' as math;

import 'package:flutter/foundation.dart';

/// The plates for a weight on a bar, each side (FR-TRN-20).
@immutable
class PlateLoad {
  const PlateLoad({required this.perSide, required this.total});

  /// The plates on each side, largest first.
  final List<num> perSide;

  /// What the bar and these plates weigh.
  final num total;
}

/// What the plates can make (FR-TRN-20): the plates for a weight on each
/// side of a bar, the nearest weights they make when they can't make it, and
/// a warm-up ramp up to it. Weights are in one unit, whichever the plates
/// are in. Pure, so the phone works it out offline.
class PlateMath {
  PlateMath({required this.bar, required Iterable<num> plates})
    : plates = (plates.where((p) => p > 0).toSet().toList()
        ..sort((a, b) => b.compareTo(a)));

  final num bar;

  /// The plates you have, largest first. There are as many of each as
  /// needed.
  final List<num> plates;

  /// Weights are worked out in hundredths, so 1.25 and 2.5 are exact.
  static int _units(num w) => (w * 100).round();
  static num _weight(int units) {
    final w = units / 100;
    return w == w.roundToDouble() ? w.round() : w;
  }

  /// Fewest-coins up to [units] a side: for each amount, the last plate of
  /// the fewest that make it, or 0 when none do. Worked out this way, as
  /// taking the largest first misses some (20 a side from 15s and 10s is two
  /// 10s).
  List<int> _table(int units) {
    final coins = [for (final p in plates) _units(p)];
    final fewest = List<int>.filled(units + 1, -1)..[0] = 0;
    final last = List<int>.filled(units + 1, 0);
    for (var u = 1; u <= units; u++) {
      for (final c in coins) {
        if (c > u || fewest[u - c] < 0) continue;
        final n = fewest[u - c] + 1;
        // Coins come largest first, so a tie keeps the larger plate.
        if (fewest[u] < 0 || n < fewest[u]) {
          fewest[u] = n;
          last[u] = c;
        }
      }
    }
    return last;
  }

  PlateLoad _from(List<int> last, int side) {
    final perSide = <int>[];
    for (var u = side; u > 0; u -= last[u]) {
      perSide.add(last[u]);
    }
    perSide.sort((a, b) => b.compareTo(a));
    return PlateLoad(
      perSide: [for (final u in perSide) _weight(u)],
      total: _weight(_units(bar) + 2 * side),
    );
  }

  /// The side, in hundredths, for a total of [units]; null when it isn't a
  /// whole number of hundredths a side.
  int? _sideOf(int units) {
    final extra = units - _units(bar);
    return extra < 0 || extra.isOdd ? null : extra ~/ 2;
  }

  /// The plates for [weight], or null when the bar and plates can't make it.
  PlateLoad? load(num weight) {
    final side = _sideOf(_units(weight));
    if (side == null) return null;
    final last = _table(side);
    return side == 0 || last[side] > 0 ? _from(last, side) : null;
  }

  /// The heaviest weight at most [weight] the plates make, if any.
  PlateLoad? below(num weight) {
    final top = _units(weight) - _units(bar);
    if (top < 0) return null;
    final last = _table(top ~/ 2);
    for (var side = top ~/ 2; side > 0; side--) {
      if (last[side] > 0) return _from(last, side);
    }
    return _from(last, 0);
  }

  /// The lightest weight at least [weight] the plates make, if any.
  PlateLoad? above(num weight) {
    final from = math.max(0, (_units(weight) - _units(bar) + 1) ~/ 2);
    if (from == 0) return load(bar);
    if (plates.isEmpty) return null;
    final last = _table(from + _units(plates.first));
    for (var side = from; side < last.length; side++) {
      if (last[side] > 0) return _from(last, side);
    }
    return null;
  }

  /// The weight the plates make nearest [weight], the lighter when two are
  /// as near.
  PlateLoad? nearest(num weight) {
    final down = below(weight);
    final up = above(weight);
    if (down == null) return up;
    if (up == null) return down;
    return (weight - down.total) <= (up.total - weight) ? down : up;
  }

  /// Warm-up sets before a working set of [working] (FR-TRN-20): each step of
  /// [ramp] as a share of it (0 for the empty bar), rounded to what the
  /// plates make, and left out when it's no heavier than the step before or
  /// as heavy as the working set.
  List<({num load, int reps})> warmups(
    num working,
    List<({num percent, int reps})> ramp,
  ) {
    final sets = <({num load, int reps})>[];
    num? before;
    for (final step in ramp) {
      final weight = step.percent <= 0
          ? bar
          : nearest(working * step.percent / 100)?.total;
      if (weight == null || weight >= working) continue;
      if (before != null && weight <= before) continue;
      sets.add((load: weight, reps: step.reps));
      before = weight;
    }
    return sets;
  }
}
