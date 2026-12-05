import 'dart:math' as math;

import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/session_icons.dart';

/// The class an entry belongs to (NFR-UX-09, DESIGN.md §1 Entry classes).
///
/// This file is the one place that maps an entry to its class and kind, so
/// the Log, the day view, Today and anything later (such as goals) agree.
enum EntryClass {
  /// Food and drink: energy eaten.
  caloriesIn,

  /// Activity: energy burned.
  caloriesOut,

  /// Figures reconstructed rather than logged: back-fills, gap estimates
  /// and anything marked Reconstructed.
  estimated,

  /// Everything else: measurements and notes.
  other;

  /// The class's colour.
  Color get color => switch (this) {
    caloriesIn => TokenColors.entryIn,
    caloriesOut => TokenColors.entryOut,
    estimated => TokenColors.entryEstimated,
    other => TokenColors.textPrimary,
  };

  /// The class's name, for chips, headings and screen readers.
  String label(AppLocalizations l10n) => switch (this) {
    caloriesIn => l10n.entryClassIn,
    caloriesOut => l10n.entryClassOut,
    estimated => l10n.entryClassEstimated,
    other => l10n.entryClassOther,
  };
}

/// What an entry is, within its class: what its icon shows.
enum EntryKindOf {
  meal(LucideIcons.utensils),
  snack(LucideIcons.apple),
  drink(LucideIcons.cupSoda),
  alcohol(LucideIcons.wine),

  /// A session: it shows its category's icon instead ([entryIconOf]).
  session(LucideIcons.activity),
  steps(LucideIcons.footprints),
  activity(LucideIcons.activity),
  weight(LucideIcons.scale),
  waist(LucideIcons.ruler),
  measurement(LucideIcons.gauge),
  note(LucideIcons.stickyNote);

  const EntryKindOf(this.icon);

  final IconData icon;

  /// The kind's name, for screen readers.
  String label(AppLocalizations l10n) => switch (this) {
    meal => l10n.entryKindMeal,
    snack => l10n.entryKindSnack,
    drink => l10n.entryKindDrink,
    alcohol => l10n.entryKindAlcohol,
    session => l10n.entryKindSession,
    steps => l10n.entryKindSteps,
    activity => l10n.entryKindActivity,
    weight => l10n.entryKindWeight,
    waist => l10n.entryKindWaist,
    measurement => l10n.entryKindMeasurement,
    note => l10n.entryKindNote,
  };
}

/// The class of [entry] (NFR-UX-09).
EntryClass entryClassOf(Entry entry) {
  if (isEstimatedEntry(entry)) return EntryClass.estimated;
  return energyClassOf(entry);
}

/// Whether [entry] is a session whose type burns no energy: it stays neutral
/// and adds nothing to the calories out (FR-TRN-41).
bool burnsNoEnergy(Entry entry) =>
    entry.kind == EntryKind.activity &&
    entry.activity?.session?.burnsEnergy == false;

/// Whether [entry]'s figures were reconstructed rather than logged. An
/// AI-estimated portion from a chat log is a real log, so it isn't.
bool isEstimatedEntry(Entry entry) =>
    entry.provenance == EntryProvenance.reconstructed ||
    entry.source == EntrySource.backfill ||
    entry.source == EntrySource.estimate;

/// The class an entry would have if it weren't estimated: in, out or other.
/// Grouped totals use it to count an estimate's calories the right way.
EntryClass energyClassOf(Entry entry) => switch (entry.kind) {
  EntryKind.food => EntryClass.caloriesIn,
  EntryKind.activity =>
    burnsNoEnergy(entry) ? EntryClass.other : EntryClass.caloriesOut,
  _ => EntryClass.other,
};

/// The kind of [entry]: what its icon shows.
EntryKindOf entryKindOf(Entry entry) => switch (entry.kind) {
  EntryKind.food => _foodKind(entry.food),
  EntryKind.activity => _activityKind(entry.activity),
  EntryKind.measurement => _measurementKind(entry.measurement),
  null => EntryKindOf.note,
};

EntryKindOf _foodKind(EntryFood? food) {
  if ((food?.alcoholStd ?? 0) > 0) return EntryKindOf.alcohol;
  return switch (food?.mealSlot) {
    EntryFoodMealSlot.drink => EntryKindOf.drink,
    EntryFoodMealSlot.snack => EntryKindOf.snack,
    _ => EntryKindOf.meal,
  };
}

EntryKindOf _activityKind(EntryActivity? activity) {
  // The server says which activities are sessions, by the person's own
  // categories and types; the app keeps no list of words.
  if (activity?.session != null) return EntryKindOf.session;
  final type = _key(activity?.type);
  if (type == 'steps' ||
      (activity?.steps != null && activity?.durationMin == null)) {
    return EntryKindOf.steps;
  }
  return EntryKindOf.activity;
}

EntryKindOf _measurementKind(EntryMeasurement? measurement) {
  final type = _key(measurement?.typeKey);
  if (type == 'weight' || type.startsWith('weight_')) {
    return EntryKindOf.weight;
  }
  if (type == 'waist' || type.startsWith('waist_')) {
    return EntryKindOf.waist;
  }
  if (measurement?.value == null && (measurement?.text ?? '').isNotEmpty) {
    return EntryKindOf.note;
  }
  return EntryKindOf.measurement;
}

String _key(String? value) =>
    (value ?? '').toLowerCase().replaceAll(RegExp('[^a-z0-9]+'), '_');

/// The icon [entry] shows: a session's category icon, else its kind's.
IconData entryIconOf(Entry entry) {
  final session = entry.activity?.session;
  if (entry.kind == EntryKind.activity && session != null) {
    return sessionIcon(session.icon);
  }
  return entryKindOf(entry).icon;
}

/// What [entry] is, in words: a session's category name, else its kind's.
String entryKindLabel(AppLocalizations l10n, Entry entry) {
  final name = entry.activity?.session?.categoryName;
  if (entry.kind == EntryKind.activity && name != null && name.isNotEmpty) {
    return name;
  }
  return entryKindOf(entry).label(l10n);
}

/// What a screen reader hears for [entry]'s chip: "Calories in, snack".
String entryKindSemantics(AppLocalizations l10n, Entry entry) =>
    l10n.entryKindSemantics(
      entryClassOf(entry).label(l10n),
      entryKindLabel(l10n, entry),
    );

/// An entry's class and kind at a glance (DESIGN.md §6 `EntryKindChip`):
/// a circle in the class's colour with the kind's icon. Estimated entries
/// get a dashed, unfilled ring in a muted colour.
class EntryKindChip extends StatelessWidget {
  const EntryKindChip({super.key, required this.entry, this.size = 32});

  final Entry entry;
  final double size;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      label: entryKindSemantics(l10n, entry),
      excludeSemantics: true,
      child: EntryClassBadge(
        entryClass: entryClassOf(entry),
        icon: entryIconOf(entry),
        size: size,
      ),
    );
  }
}

/// The circle behind an [EntryKindChip], for any class and icon.
class EntryClassBadge extends StatelessWidget {
  const EntryClassBadge({
    super.key,
    required this.entryClass,
    required this.icon,
    this.size = 32,
  });

  final EntryClass entryClass;
  final IconData icon;
  final double size;

  @override
  Widget build(BuildContext context) {
    final color = entryClass.color;
    final iconWidget = Icon(icon, size: size / 2, color: color);
    switch (entryClass) {
      case EntryClass.estimated:
        return CustomPaint(
          painter: _DashedRing(color: color),
          child: SizedBox.square(
            dimension: size,
            child: Center(child: iconWidget),
          ),
        );
      case EntryClass.other:
        return Container(
          width: size,
          height: size,
          decoration: const BoxDecoration(
            shape: BoxShape.circle,
            color: TokenColors.surfacePill,
            border: Border.fromBorderSide(
              BorderSide(color: TokenColors.borderGlass),
            ),
          ),
          child: Center(child: iconWidget),
        );
      case EntryClass.caloriesIn:
      case EntryClass.caloriesOut:
        return Container(
          width: size,
          height: size,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: color.withValues(alpha: 0.14),
            border: Border.all(color: color.withValues(alpha: 0.5)),
          ),
          child: Center(child: iconWidget),
        );
    }
  }
}

class _DashedRing extends CustomPainter {
  const _DashedRing({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    const stroke = 1.5;
    const dash = 3.0;
    const gap = 3.0;
    final radius = (size.shortestSide - stroke) / 2;
    final centre = size.center(Offset.zero);
    final paint = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke
      ..strokeCap = StrokeCap.round;
    final circumference = 2 * math.pi * radius;
    final count = (circumference / (dash + gap)).floor().clamp(1, 1000);
    final step = 2 * math.pi / count;
    final sweep = step * dash / (dash + gap);
    final rect = Rect.fromCircle(center: centre, radius: radius);
    for (var i = 0; i < count; i++) {
      canvas.drawArc(rect, -math.pi / 2 + i * step, sweep, false, paint);
    }
  }

  @override
  bool shouldRepaint(_DashedRing old) => old.color != color;
}
