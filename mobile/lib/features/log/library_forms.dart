part of 'library_screen.dart';

// Library: the food, meal and activity forms, and the sheet they open in.

/// What a library form came back with.
sealed class _FormResult<T> {
  const _FormResult();
}

final class _Saved<T> extends _FormResult<T> {
  const _Saved(this.value);

  final T value;
}

final class _Archive<T> extends _FormResult<T> {
  const _Archive();
}

/// A number field's value, or null when it's blank.
num? _number(TextEditingController field) =>
    num.tryParse(field.text.trim().replaceAll(',', ''));

String _text(num? value) =>
    value == null ? '' : shownNumber(value).replaceAll(',', '');

/// Adds or edits a library food: its name, what the numbers are per, and its
/// nutrition.
class FoodForm extends StatefulWidget {
  const FoodForm({super.key, this.food, this.start});

  /// The food being edited; null to add one.
  final FoodItemView? food;

  /// What a new food starts with, such as a suggestion.
  final FoodItemInput? start;

  @override
  State<FoodForm> createState() => _FoodFormState();
}

class _FoodFormState extends State<FoodForm> {
  late final _name = TextEditingController(
    text: widget.food?.name ?? widget.start?.name ?? '',
  );
  late FoodItemInputBasis _basis = FoodItemInputBasis.fromJson(
    widget.food?.basis?.value ??
        widget.start?.basis.value ??
        FoodItemInputBasis.perServing.value,
  );
  late final _kcal = TextEditingController(
    text: _text(widget.food?.kcal ?? widget.start?.kcal),
  );
  late final _protein = TextEditingController(
    text: _text(widget.food?.proteinG ?? widget.start?.proteinG),
  );
  late final _carbs = TextEditingController(
    text: _text(widget.food?.carbsG ?? widget.start?.carbsG),
  );
  late final _fat = TextEditingController(
    text: _text(widget.food?.fatG ?? widget.start?.fatG),
  );
  late final _serving = TextEditingController(
    text: widget.food?.servingNote ?? widget.start?.servingNote ?? '',
  );
  // A food per 100 g or per 100 ml: its standard serve, in g or ml (D76).
  late final _serveSize = TextEditingController(
    text: _text(widget.food?.serveSize ?? widget.start?.serveSize),
  );
  String? _error;

  /// The unit a serve is in: g or ml for a food measured that way, or none.
  String? get _serveUnit => switch (_basis) {
    FoodItemInputBasis.per100g => 'g',
    FoodItemInputBasis.per100ml => 'ml',
    _ => null,
  };

  @override
  void dispose() {
    for (final field in [
      _name,
      _kcal,
      _protein,
      _carbs,
      _fat,
      _serving,
      _serveSize,
    ]) {
      field.dispose();
    }
    super.dispose();
  }

  void _submit() {
    final l10n = AppLocalizations.of(context);
    final name = _name.text.trim();
    final kcal = _number(_kcal);
    if (name.isEmpty || kcal == null) {
      setState(() => _error = l10n.libraryNameAndKcal);
      return;
    }
    final serving = _serving.text.trim();
    final serveSize = _serveUnit == null ? null : _number(_serveSize);
    if (serveSize != null && (serveSize < 0.1 || serveSize > 10000)) {
      setState(() => _error = l10n.libraryServeSizeRange);
      return;
    }
    Navigator.of(context).pop(
      _Saved(
        FoodItemInput(
          name: name,
          basis: _basis,
          kcal: kcal,
          proteinG: _number(_protein),
          carbsG: _number(_carbs),
          fatG: _number(_fat),
          servingNote: serving.isEmpty ? null : serving,
          serveSize: serveSize,
          aliases: widget.food?.aliases,
          provenance: FoodItemInputProvenance.fromJson(
            widget.food?.provenance?.value ??
                FoodItemInputProvenance.precise.value,
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const numberKeyboard = TextInputType.numberWithOptions(decimal: true);
    Widget grams(TextEditingController field, String label) => Expanded(
      child: TextField(
        controller: field,
        keyboardType: numberKeyboard,
        decoration: InputDecoration(labelText: label, suffixText: 'g'),
      ),
    );
    return _Sheet(
      title: widget.food == null ? l10n.libraryAddFood : l10n.libraryEditFood,
      error: _error,
      onSave: _submit,
      onArchive: widget.food == null
          ? null
          : () async {
              if (await _confirmArchive(context, widget.food!.name ?? '') &&
                  context.mounted) {
                Navigator.of(context).pop(const _Archive<FoodItemInput>());
              }
            },
      children: [
        TextField(
          controller: _name,
          maxLength: 100,
          decoration: InputDecoration(labelText: l10n.libraryName),
        ),
        DropdownButtonFormField<FoodItemInputBasis>(
          initialValue: _basis,
          decoration: InputDecoration(labelText: l10n.libraryNumbersPer),
          items: [
            for (final basis in FoodItemInputBasis.values)
              DropdownMenuItem(
                value: basis,
                child: Text(_basisLabel(l10n, basis.value)),
              ),
          ],
          onChanged: (basis) => setState(() => _basis = basis ?? _basis),
        ),
        if (_serveUnit case final unit?) ...[
          const SizedBox(height: TokenSpace.s8),
          TextField(
            key: const ValueKey('serveSize'),
            controller: _serveSize,
            keyboardType: numberKeyboard,
            decoration: InputDecoration(
              labelText: l10n.libraryServeSize,
              helperText: l10n.libraryServeSizeHelp,
              suffixText: unit,
            ),
          ),
        ],
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _kcal,
          keyboardType: numberKeyboard,
          decoration: InputDecoration(
            labelText: l10n.logEnergy,
            suffixText: l10n.logKcalUnit,
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        Row(
          children: [
            grams(_protein, l10n.dayProtein),
            const SizedBox(width: TokenSpace.s8),
            grams(_carbs, l10n.dayCarbs),
            const SizedBox(width: TokenSpace.s8),
            grams(_fat, l10n.dayFat),
          ],
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _serving,
          maxLength: 100,
          decoration: InputDecoration(
            labelText: l10n.libraryServingNote,
            hintText: l10n.libraryServingHint,
          ),
        ),
      ],
    );
  }
}

// --- Meals ---

/// Adds or edits a meal template, saving it when the form says so.
Future<void> openMealForm(
  BuildContext context,
  WidgetRef ref, {
  MealTemplateView? meal,
  MealTemplateInput? start,
}) async {
  final result = await showAppSheet<_FormResult<MealTemplateInput>>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => MealForm(meal: meal, start: start),
  );
  if (result == null || !context.mounted) return;
  await _save(context, ref, (api) async {
    switch (result) {
      case _Archive():
        await api.deleteLibraryMealsById(
          id: meal!.id!,
          expectedVersion: meal.version,
        );
      case _Saved(:final value) when meal == null:
        await api.postLibraryMeals(body: value);
      case _Saved(:final value):
        await api.putLibraryMealsById(
          id: meal!.id!,
          body: MealTemplateInput.fromJson({
            ...value.toJson(),
            'expectedVersion': meal.version,
          }),
        );
    }
  }, [libraryMealsProvider, librarySuggestionsProvider]);
}

/// A meal: its name and the foods in it, each with its kcal.
class MealForm extends StatefulWidget {
  const MealForm({super.key, this.meal, this.start});

  final MealTemplateView? meal;
  final MealTemplateInput? start;

  @override
  State<MealForm> createState() => _MealFormState();
}

class _MealFormState extends State<MealForm> {
  late final _name = TextEditingController(
    text: widget.meal?.name ?? widget.start?.name ?? '',
  );
  late final List<MealItem> _kept =
      widget.meal?.items ?? widget.start?.items ?? const [];
  late final _rows = [
    for (final item in _kept)
      (
        TextEditingController(text: item.description),
        TextEditingController(text: _text(item.kcal)),
      ),
  ];
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    for (final (description, kcal) in _rows) {
      description.dispose();
      kcal.dispose();
    }
    super.dispose();
  }

  void _submit() {
    final l10n = AppLocalizations.of(context);
    final name = _name.text.trim();
    final items = [
      for (final (index, (description, kcal)) in _rows.indexed)
        if (description.text.trim().isNotEmpty)
          MealItem(
            description: description.text.trim(),
            kcal: _number(kcal),
            // Keep what the form doesn't show, for the items it started with.
            foodItemId: index < _kept.length ? _kept[index].foodItemId : null,
            quantity: index < _kept.length ? _kept[index].quantity : null,
            unit: index < _kept.length ? _kept[index].unit : null,
            proteinG: index < _kept.length ? _kept[index].proteinG : null,
            carbsG: index < _kept.length ? _kept[index].carbsG : null,
            fatG: index < _kept.length ? _kept[index].fatG : null,
          ),
    ];
    if (name.isEmpty || items.isEmpty) {
      setState(() => _error = l10n.libraryMealNeeds);
      return;
    }
    Navigator.of(context).pop(
      _Saved(
        MealTemplateInput(
          name: name,
          items: items,
          mealSlot: switch (widget.meal?.mealSlot?.value ??
              widget.start?.mealSlot?.value) {
            final String slot => MealTemplateInputMealSlot.fromJson(slot),
            null => null,
          },
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _Sheet(
      title: widget.meal == null ? l10n.libraryAddMeal : l10n.libraryEditMeal,
      error: _error,
      onSave: _submit,
      onArchive: widget.meal == null
          ? null
          : () async {
              if (await _confirmArchive(context, widget.meal!.name ?? '') &&
                  context.mounted) {
                Navigator.of(context).pop(const _Archive<MealTemplateInput>());
              }
            },
      children: [
        TextField(
          controller: _name,
          maxLength: 100,
          decoration: InputDecoration(labelText: l10n.libraryName),
        ),
        SectionLabel(l10n.libraryInTheMeal),
        for (final (index, (description, kcal)) in _rows.indexed)
          Row(
            children: [
              Expanded(
                flex: 3,
                child: TextField(
                  controller: description,
                  decoration: InputDecoration(
                    labelText: l10n.libraryMealItem(index + 1),
                  ),
                ),
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(
                child: TextField(
                  controller: kcal,
                  keyboardType: const TextInputType.numberWithOptions(
                    decimal: true,
                  ),
                  decoration: InputDecoration(labelText: l10n.logKcalUnit),
                ),
              ),
              IconButton(
                tooltip: l10n.libraryRemoveItem,
                icon: const Icon(LucideIcons.x),
                onPressed: () => setState(() => _rows.removeAt(index)),
              ),
            ],
          ),
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: TextButton.icon(
            onPressed: () => setState(
              () =>
                  _rows.add((TextEditingController(), TextEditingController())),
            ),
            icon: const Icon(LucideIcons.plus),
            label: Text(l10n.libraryAddItem),
          ),
        ),
      ],
    );
  }
}

// --- Activities ---

/// A habitual activity: its name, type and typical burn (FR-ACT-04).
class ActivityForm extends StatefulWidget {
  const ActivityForm({super.key, this.activity});

  final ActivityItemView? activity;

  @override
  State<ActivityForm> createState() => _ActivityFormState();
}

class _ActivityFormState extends State<ActivityForm> {
  late final _name = TextEditingController(text: widget.activity?.name ?? '');
  late final _type = TextEditingController(text: widget.activity?.type ?? '');
  late ActivityItemInputBasis _basis = ActivityItemInputBasis.fromJson(
    widget.activity?.basis?.value ?? ActivityItemInputBasis.perSession.value,
  );
  late final _kcal = TextEditingController(
    text: _text(widget.activity?.typicalActiveKcal),
  );
  late final _minutes = TextEditingController(
    text: _text(widget.activity?.typicalDurationMin),
  );
  String? _error;

  @override
  void dispose() {
    for (final field in [_name, _type, _kcal, _minutes]) {
      field.dispose();
    }
    super.dispose();
  }

  void _submit() {
    final l10n = AppLocalizations.of(context);
    final name = _name.text.trim();
    final kcal = _number(_kcal);
    if (name.isEmpty || kcal == null) {
      setState(() => _error = l10n.libraryNameAndKcal);
      return;
    }
    final type = _type.text.trim().toLowerCase();
    Navigator.of(context).pop(
      _Saved(
        ActivityItemInput(
          name: name,
          type: type.isEmpty ? 'other' : type,
          basis: _basis,
          typicalActiveKcal: kcal,
          typicalDurationMin: _number(_minutes),
          aliases: widget.activity?.aliases,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const numberKeyboard = TextInputType.numberWithOptions(decimal: true);
    return _Sheet(
      title: widget.activity == null
          ? l10n.libraryAddActivity
          : l10n.libraryEditActivity,
      error: _error,
      onSave: _submit,
      onArchive: widget.activity == null
          ? null
          : () async {
              if (await _confirmArchive(context, widget.activity!.name ?? '') &&
                  context.mounted) {
                Navigator.of(context).pop(const _Archive<ActivityItemInput>());
              }
            },
      children: [
        TextField(
          controller: _name,
          maxLength: 100,
          decoration: InputDecoration(labelText: l10n.libraryName),
        ),
        TextField(
          controller: _type,
          maxLength: 40,
          decoration: InputDecoration(
            labelText: l10n.libraryActivityType,
            hintText: l10n.libraryActivityTypeHint,
          ),
        ),
        DropdownButtonFormField<ActivityItemInputBasis>(
          initialValue: _basis,
          decoration: InputDecoration(labelText: l10n.libraryNumbersPer),
          items: [
            for (final basis in ActivityItemInputBasis.values)
              DropdownMenuItem(
                value: basis,
                child: Text(_basisLabel(l10n, basis.value)),
              ),
          ],
          onChanged: (basis) => setState(() => _basis = basis ?? _basis),
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _kcal,
          keyboardType: numberKeyboard,
          decoration: InputDecoration(
            labelText: l10n.libraryTypicalBurn,
            suffixText: l10n.logKcalUnit,
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _minutes,
          keyboardType: numberKeyboard,
          decoration: InputDecoration(
            labelText: l10n.libraryTypicalMinutes,
            suffixText: l10n.libraryMinutesUnit,
          ),
        ),
      ],
    );
  }
}

// --- Suggestions ---

/// The bottom sheet every library form shares: a title, the fields, an
/// error, Save, and Archive for an existing item.
class _Sheet extends StatelessWidget {
  const _Sheet({
    required this.title,
    required this.children,
    required this.onSave,
    this.onArchive,
    this.error,
  });

  final String title;
  final List<Widget> children;
  final VoidCallback onSave;
  final VoidCallback? onArchive;
  final String? error;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(title, style: TokenText.title),
        const SizedBox(height: TokenSpace.s16),
        ...children,
        if (error case final error?) ...[
          const SizedBox(height: TokenSpace.s12),
          ErrorMessage(error),
        ],
        const SizedBox(height: TokenSpace.s20),
        GradientButton(label: l10n.logSave, onPressed: onSave),
        if (onArchive != null) ...[
          const SizedBox(height: TokenSpace.s8),
          TextButton.icon(
            onPressed: onArchive,
            icon: const Icon(LucideIcons.archive),
            label: Text(l10n.libraryArchive),
          ),
        ],
      ],
    );
  }
}
