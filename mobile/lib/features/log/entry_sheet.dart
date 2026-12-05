import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';
import 'day_data.dart';
import 'entry_view.dart';
import 'library_screen.dart'
    show libraryFoodsProvider, librarySuggestionsProvider;
import 'log_date.dart';
import '../stats/body_units.dart';

/// What came of the entry sheet: the entry as saved, or deleted, with the
/// change to undo.
class EntryEdit {
  const EntryEdit({required this.result, this.changed, this.deletedId});

  final EntryChangeResult result;
  final Entry? changed;
  final String? deletedId;
}

/// Opens an entry to edit or delete it (FR-FOOD-06). Null when nothing
/// changed.
Future<EntryEdit?> editEntry(BuildContext context, Entry entry) {
  // A toast from the last save would sit over the sheet's buttons.
  ScaffoldMessenger.of(context).hideCurrentSnackBar();
  return showAppSheet<EntryEdit>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => EntrySheet(entry: entry),
  );
}

/// The form for one entry: what it was, its amount and its time.
class EntrySheet extends ConsumerStatefulWidget {
  const EntrySheet({super.key, required this.entry});

  final Entry entry;

  @override
  ConsumerState<EntrySheet> createState() => _EntrySheetState();
}

class _EntrySheetState extends ConsumerState<EntrySheet> {
  late final _description = TextEditingController(
    text: widget.entry.description ?? '',
  );
  late final _amount = TextEditingController(text: _amountText());
  late String? _day = widget.entry.occurredOn;
  late String? _time = widget.entry.time;
  late EntryFoodMealSlot? _slot = widget.entry.food?.mealSlot;
  bool _busy = false;
  Object? _error;

  /// The library food this entry was saved as, once it is (FR-FOOD-05).
  FoodSavedFromEntry? _saved;

  Entry get _entry => widget.entry;

  /// A measurement as the form shows it: a reading in kg in the body-weight
  /// unit (FR-MEAS-02).
  ({num? value, String? unit})? get _reading {
    final m = _entry.measurement;
    return m == null ? null : readingIn(m, ref.read(bodyWeightUnitProvider));
  }

  /// The number the form edits: kcal for food, active kcal for activity, the
  /// value for a measurement, in the unit it's shown in.
  num? get _currentAmount => switch (_entry.kind) {
    EntryKind.food => _entry.food?.kcal,
    EntryKind.activity => _entry.activity?.activeKcal,
    EntryKind.measurement => _reading?.value,
    null => null,
  };

  String _amountText() {
    final amount = _currentAmount;
    return amount == null ? '' : shownNumber(amount).replaceAll(',', '');
  }

  @override
  void dispose() {
    _description.dispose();
    _amount.dispose();
    super.dispose();
  }

  /// A gym session from Train: a new date or time moves the session, and
  /// deleting the entry deletes it until it's restored.
  bool get _isWorkout => _entry.source == EntrySource.workout;

  Future<void> _pickDay() async {
    final today = todayBy(ref.read(clockProvider));
    final current = _day == null ? today : parseIsoDate(_day!);
    final picked = await showDatePicker(
      context: context,
      initialDate: current.isAfter(today) ? today : current,
      firstDate: DateTime(today.year - 10),
      lastDate: today,
    );
    if (picked == null) return;
    setState(() => _day = isoDate(picked));
  }

  Future<void> _pickTime() async {
    final current = _time;
    final picked = await showTimePicker(
      context: context,
      initialTime: current == null
          ? TimeOfDay.now()
          : TimeOfDay(
              hour: int.parse(current.substring(0, 2)),
              minute: int.parse(current.substring(3, 5)),
            ),
    );
    if (picked == null) return;
    setState(
      () => _time =
          '${'${picked.hour}'.padLeft(2, '0')}:'
          '${'${picked.minute}'.padLeft(2, '0')}:00',
    );
  }

  Future<void> _save() async {
    if (_patch().toJson().isEmpty) {
      Navigator.of(context).pop();
      return;
    }
    // Changed on another device since this copy: refused, and said so
    // (FR-SYNC-05).
    final patch = _patch(expectedVersion: _entry.version);
    await _run(
      () => ref
          .read(apiProvider)
          .entries
          .patchEntriesById(id: _entry.id!, body: patch),
      deleted: false,
    );
  }

  /// What the form changed; empty when nothing did and no
  /// [expectedVersion] is given.
  EntryPatch _patch({int? expectedVersion}) {
    final description = _description.text.trim();
    final amount = num.tryParse(_amount.text.trim());
    final amountChanged = amount != null && amount != _currentAmount;
    return EntryPatch(
      occurredOn: _day != null && _day != _entry.occurredOn ? _day : null,
      description: description.isNotEmpty && description != _entry.description
          ? description
          : null,
      time: _time != _entry.time ? _time : null,
      clearTime: _time == null && _entry.time != null ? true : null,
      food: _foodPatch(amountChanged ? amount : null),
      activity: amountChanged && _entry.kind == EntryKind.activity
          ? EntryPatchActivity(activeKcal: amount)
          : null,
      measurement: amountChanged && _entry.kind == EntryKind.measurement
          ? EntryPatchMeasurement(
              value: amount,
              // Typed in lb, it's kept as typed with kg underneath.
              unit: _reading?.unit == _entry.measurement?.unit
                  ? null
                  : _reading?.unit,
            )
          : null,
      expectedVersion: expectedVersion,
    );
  }

  /// A food's new energy, [changedKcal], or meal slot; null for neither.
  EntryPatchFood? _foodPatch(num? changedKcal) {
    if (_entry.kind != EntryKind.food) return null;
    final slotChanged = _slot != null && _slot != _entry.food?.mealSlot;
    if (changedKcal == null && !slotChanged) return null;
    return EntryPatchFood(
      kcal: changedKcal,
      mealSlot: slotChanged ? _slot : null,
    );
  }

  /// Saves the food to the library, per 100 g, 100 ml, piece or serving, and
  /// links earlier entries of it (FR-FOOD-05). The sheet stays open.
  Future<void> _saveToFoods() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final saved = await ref
          .read(apiProvider)
          .library2
          .postLibraryFoodsFromEntryByEntryId(entryId: _entry.id!);
      ref
        ..invalidate(libraryFoodsProvider)
        ..invalidate(librarySuggestionsProvider);
      if (mounted) {
        setState(() {
          _busy = false;
          _saved = saved;
        });
      }
    } on Object catch (error) {
      if (mounted) {
        setState(() {
          _busy = false;
          _error = error;
        });
      }
    }
  }

  String _savedLine(AppLocalizations l10n, FoodSavedFromEntry saved) {
    final name = saved.food?.name ?? '';
    final basis = switch (saved.food?.basis) {
      FoodItemViewBasis.per100g => l10n.logFoodPer100g,
      FoodItemViewBasis.per100ml => l10n.logFoodPer100ml,
      FoodItemViewBasis.perPiece => l10n.logFoodPerPiece,
      _ => l10n.logFoodPerServing,
    };
    final what = saved.created == true
        ? l10n.logFoodSavedAs(name, basis)
        : l10n.logFoodAlreadySaved(name);
    final linked = saved.linked;
    return linked == 0 ? what : '$what ${l10n.logFoodLinked(linked)}';
  }

  Future<void> _delete() => _run(
    () => ref
        .read(apiProvider)
        .entries
        .deleteEntriesById(id: _entry.id!, expectedVersion: _entry.version),
    deleted: true,
  );

  Future<void> _run(
    Future<EntryChangeResult> Function() change, {
    required bool deleted,
  }) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final result = await change();
      unawaited(HapticFeedback.lightImpact());
      if (!mounted) return;
      Navigator.of(context).pop(
        EntryEdit(
          result: result,
          changed: deleted ? null : result.entries?.firstOrNull,
          deletedId: deleted ? _entry.id : null,
        ),
      );
    } on Object catch (error) {
      // The screen behind shows the other device's copy (FR-SYNC-05).
      if (ApiProblem.from(error).reason == ApiProblem.changedElsewhereReason) {
        ref.read(entriesChangedProvider.notifier).changed();
      }
      if (mounted) {
        setState(() {
          _busy = false;
          _error = error;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final unit = switch (_entry.kind) {
      EntryKind.measurement => _reading?.unit ?? '',
      _ => l10n.logKcalUnit,
    };
    final amountLabel = switch (_entry.kind) {
      EntryKind.food => l10n.logEnergy,
      EntryKind.activity => l10n.logActiveEnergy,
      _ => _entry.measurement?.label ?? l10n.logValue,
    };
    final error = _error;
    final time = shownTime(_time);
    final day = _day;
    final today = todayBy(ref.watch(clockProvider));
    final assumptions = _entry.assumptions;

    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Row(
          children: [
            Expanded(child: Text(l10n.logEditEntry, style: TokenText.title)),
            ProvenanceBadge(_entry.provenance),
          ],
        ),
        const SizedBox(height: TokenSpace.s16),
        TextField(
          controller: _description,
          maxLength: 200,
          decoration: InputDecoration(labelText: l10n.logDescription),
        ),
        const SizedBox(height: TokenSpace.s8),
        if (_entry.kind != EntryKind.measurement ||
            _entry.measurement?.value != null)
          TextField(
            controller: _amount,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: InputDecoration(
              labelText: amountLabel,
              suffixText: unit,
            ),
          ),
        if (_entry.kind == EntryKind.food) ..._mealSlots(l10n),
        const SizedBox(height: TokenSpace.s8),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.calendar),
          title: Text(
            day == null ? '' : dayLabel(l10n, parseIsoDate(day), today),
          ),
          subtitle: Text(l10n.logDate),
          onTap: _pickDay,
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.clock),
          title: Text(time ?? l10n.logNoTime),
          subtitle: Text(l10n.logTime),
          onTap: _pickTime,
          trailing: _time == null
              ? null
              : IconButton(
                  tooltip: l10n.logClearTime,
                  icon: const Icon(LucideIcons.x),
                  onPressed: () => setState(() => _time = null),
                ),
        ),
        ..._notes(l10n, assumptions, error),
        const SizedBox(height: TokenSpace.s20),
        GradientButton(label: l10n.logSave, busy: _busy, onPressed: _save),
        ..._yourFoods(l10n),
        const SizedBox(height: TokenSpace.s8),
        TextButton.icon(
          onPressed: _busy ? null : _delete,
          icon: const Icon(LucideIcons.trash2, color: TokenColors.statusError),
          label: Text(
            l10n.logDeleteEntry,
            style: const TextStyle(color: TokenColors.statusError),
          ),
        ),
      ],
    );
  }

  List<Widget> _mealSlots(AppLocalizations l10n) => [
    const SizedBox(height: TokenSpace.s12),
    Text(
      l10n.logMealSlot,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
    const SizedBox(height: TokenSpace.s4),
    Wrap(
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s4,
      children: [
        for (final slot in EntryFoodMealSlot.values)
          ChoiceChip(
            label: Text(mealSlotLabel(l10n, slot)),
            selected: _slot == slot,
            onSelected: (_) => setState(() => _slot = slot),
          ),
      ],
    ),
  ];

  List<Widget> _notes(
    AppLocalizations l10n,
    List<String> assumptions,
    Object? error,
  ) => [
    if (_isWorkout) ...[
      const SizedBox(height: TokenSpace.s4),
      Text(
        l10n.logGymSessionNote,
        style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
      ),
    ],
    if (assumptions.isNotEmpty) ...[
      const SizedBox(height: TokenSpace.s8),
      SectionLabel(l10n.logAssumptions),
      const SizedBox(height: TokenSpace.s4),
      for (final assumption in assumptions)
        Text(
          '• $assumption',
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
    ],
    if (error != null) ...[
      const SizedBox(height: TokenSpace.s12),
      ErrorMessage(ApiProblem.from(error).message(l10n)),
    ],
  ];

  List<Widget> _yourFoods(AppLocalizations l10n) => [
    if (_entry.kind == EntryKind.food && _entry.food?.kcal != null) ...[
      const SizedBox(height: TokenSpace.s8),
      if (_saved != null)
        Text(
          _savedLine(l10n, _saved!),
          textAlign: TextAlign.center,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        )
      else if (_entry.food?.foodItemId != null)
        Text(
          l10n.logFoodInYourFoods,
          textAlign: TextAlign.center,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        )
      else
        TextButton.icon(
          onPressed: _busy ? null : _saveToFoods,
          icon: const Icon(LucideIcons.bookmarkPlus),
          label: Text(l10n.logSaveToMyFoods),
        ),
    ],
  ];
}

/// A meal slot in a word (FR-FOOD-07).
String mealSlotLabel(AppLocalizations l10n, EntryFoodMealSlot slot) =>
    switch (slot) {
      EntryFoodMealSlot.breakfast => l10n.logSlotBreakfast,
      EntryFoodMealSlot.lunch => l10n.logSlotLunch,
      EntryFoodMealSlot.dinner => l10n.logSlotDinner,
      EntryFoodMealSlot.snack => l10n.logSlotSnack,
      EntryFoodMealSlot.drink => l10n.logSlotDrink,
    };
