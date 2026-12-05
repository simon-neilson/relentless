part of 'session_kinds_screen.dart';

// The forms that add or change a category or a type.

/// What the category form gives back.
typedef _CategoryValues = ({
  String name,
  String? icon,
  String? description,
  bool burnsEnergy,
  bool exercise,
  String? coachBrief,
  List<SessionPromptInput> prompts,
});

/// A new category, or [category] to edit. Pops its values, or nothing.
class _CategoryForm extends StatefulWidget {
  const _CategoryForm({this.category});

  final SessionCategoryView? category;

  @override
  State<_CategoryForm> createState() => _CategoryFormState();
}

class _CategoryFormState extends State<_CategoryForm> {
  late final _name = TextEditingController(text: widget.category?.name ?? '');
  late final _description = TextEditingController(
    text: widget.category?.description ?? '',
  );
  late final _brief = TextEditingController(
    text: widget.category?.coachBrief ?? '',
  );
  late String? _icon = widget.category?.icon;
  late bool _burns = widget.category?.burnsEnergy ?? false;
  late bool _exercise = widget.category?.exercise ?? false;
  late final _prompts = PromptRows(widget.category?.prompts);
  String? _error;

  @override
  void dispose() {
    for (final field in [_name, _description, _brief]) {
      field.dispose();
    }
    _prompts.dispose();
    super.dispose();
  }

  void _save() {
    final name = _name.text.trim();
    if (name.isEmpty) {
      setState(() => _error = AppLocalizations.of(context).kindsNameNeeded);
      return;
    }
    String? text(TextEditingController c) =>
        c.text.trim().isEmpty ? null : c.text.trim();
    Navigator.of(context).pop<_CategoryValues>((
      name: name,
      icon: _icon,
      description: text(_description),
      burnsEnergy: _burns,
      exercise: _exercise,
      coachBrief: text(_brief),
      prompts: _prompts.values,
    ));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final category = widget.category;
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(
          category == null
              ? l10n.kindsNewCategory
              : l10n.kindsEditTitle(category.name ?? ''),
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s16),
        TextField(
          controller: _name,
          maxLength: 60,
          decoration: InputDecoration(labelText: l10n.kindsName),
        ),
        TextField(
          controller: _description,
          maxLength: 200,
          minLines: 1,
          maxLines: 3,
          decoration: InputDecoration(labelText: l10n.kindsDescription),
        ),
        SectionLabel(l10n.kindsIcon),
        const SizedBox(height: TokenSpace.s8),
        IconPicker(
          selected: _icon,
          onChanged: (icon) => setState(() => _icon = icon),
        ),
        const SizedBox(height: TokenSpace.s8),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: _burns,
          onChanged: (on) => setState(() => _burns = on),
          title: Text(l10n.kindsBurns),
          subtitle: Text(l10n.kindsBurnsBody),
        ),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: _exercise,
          onChanged: (on) => setState(() => _exercise = on),
          title: Text(l10n.kindsExercise),
          subtitle: Text(l10n.kindsExerciseBody),
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _brief,
          maxLength: 1000,
          minLines: 2,
          maxLines: 5,
          decoration: InputDecoration(
            labelText: l10n.kindsCoachBrief,
            hintText: l10n.kindsCoachBriefHint,
          ),
        ),
        PromptsEditor(rows: _prompts, onChanged: () => setState(() {})),
        if (_error case final error?) ...[
          ErrorMessage(error),
          const SizedBox(height: TokenSpace.s12),
        ],
        const SizedBox(height: TokenSpace.s8),
        GradientButton(label: l10n.kindsSave, onPressed: _save),
      ],
    );
  }
}

/// What the type form gives back.
typedef _TypeValues = ({
  bool archive,
  String name,
  String categoryId,
  String? icon,
  List<String> aliases,
  List<String> records,
  bool ownSwitches,
  bool burnsEnergy,
  bool exercise,
  List<SessionPromptInput> prompts,
});

/// A new type in [category], or [type] to edit. Pops its values, or nothing.
class _TypeForm extends StatefulWidget {
  const _TypeForm({
    required this.category,
    required this.categories,
    this.type,
  });

  final SessionCategoryView category;
  final List<SessionCategoryView> categories;
  final SessionTypeView? type;

  @override
  State<_TypeForm> createState() => _TypeFormState();
}

class _TypeFormState extends State<_TypeForm> {
  late final _name = TextEditingController(text: widget.type?.name ?? '');
  late final _aliases = TextEditingController(
    text: (widget.type?.aliases ?? const []).join(', '),
  );
  late String? _icon = widget.type?.icon;
  late String _categoryId = widget.category.id!;
  late final Set<SetQuantity> _records = {
    for (final name in widget.type?.setRecords ?? const <String>[])
      for (final q in SetQuantity.values)
        if (q.name == name.toLowerCase()) q,
  };
  late bool _own = widget.type?.ownSwitches ?? false;
  late bool _burns =
      widget.type?.burnsEnergy ?? widget.category.burnsEnergy ?? false;
  late bool _exercise =
      widget.type?.exercise ?? widget.category.exercise ?? false;
  late final _prompts = PromptRows(
    widget.type?.prompts ?? widget.category.prompts,
  );
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    _aliases.dispose();
    _prompts.dispose();
    super.dispose();
  }

  /// Done stands alone; anything else leaves done.
  void _toggle(SetQuantity q, bool on) => setState(() {
    if (!on) {
      _records.remove(q);
    } else if (q == SetQuantity.done) {
      _records
        ..clear()
        ..add(q);
    } else {
      _records
        ..remove(SetQuantity.done)
        ..add(q);
    }
  });

  void _save() {
    if (_name.text.trim().isEmpty) {
      setState(() => _error = AppLocalizations.of(context).kindsNameNeeded);
      return;
    }
    Navigator.of(context).pop<_TypeValues>(_values(archive: false));
  }

  _TypeValues _values({required bool archive}) => (
    archive: archive,
    name: _name.text.trim(),
    categoryId: _categoryId,
    icon: _icon,
    aliases: [
      for (final alias in _aliases.text.split(','))
        if (alias.trim().isNotEmpty) alias.trim(),
    ],
    records: [
      for (final q in SetQuantity.values)
        if (_records.contains(q)) q.name.toUpperCase(),
    ],
    ownSwitches: _own,
    burnsEnergy: _burns,
    exercise: _exercise,
    prompts: _prompts.values,
  );

  /// What a set of this type records.
  List<Widget> _recordsSection(AppLocalizations l10n) => [
    SectionLabel(l10n.kindsRecords),
    const SizedBox(height: TokenSpace.s4),
    Text(
      l10n.kindsRecordsBody,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
    const SizedBox(height: TokenSpace.s8),
    Wrap(
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s8,
      children: [
        for (final q in SetQuantity.values)
          FilterChip(
            label: Text(_recordLabel(l10n, q)),
            selected: _records.contains(q),
            onSelected: (on) => _toggle(q, on),
          ),
      ],
    ),
  ];

  /// Whether it follows its category, or its own switches and prompts.
  List<Widget> _ownSwitches(AppLocalizations l10n) => [
    SwitchListTile(
      contentPadding: EdgeInsets.zero,
      value: !_own,
      onChanged: (follow) => setState(() => _own = !follow),
      title: Text(l10n.kindsFollowCategory),
      subtitle: Text(l10n.kindsFollowCategoryBody),
    ),
    if (_own) ...[
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        value: _burns,
        onChanged: (on) => setState(() => _burns = on),
        title: Text(l10n.kindsBurns),
        subtitle: Text(l10n.kindsBurnsBody),
      ),
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        value: _exercise,
        onChanged: (on) => setState(() => _exercise = on),
        title: Text(l10n.kindsExercise),
        subtitle: Text(l10n.kindsExerciseBody),
      ),
      PromptsEditor(rows: _prompts, onChanged: () => setState(() {})),
    ],
  ];

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final type = widget.type;
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(
          type == null
              ? l10n.kindsNewType(widget.category.name ?? '')
              : l10n.kindsEditTitle(type.name ?? ''),
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s16),
        TextField(
          controller: _name,
          maxLength: 60,
          decoration: InputDecoration(labelText: l10n.kindsName),
        ),
        if (type != null && widget.categories.length > 1) ...[
          DropdownButtonFormField<String>(
            initialValue: _categoryId,
            decoration: InputDecoration(labelText: l10n.kindsCategory),
            items: [
              for (final c in widget.categories)
                DropdownMenuItem(value: c.id, child: Text(c.name ?? '')),
            ],
            onChanged: (id) => setState(() => _categoryId = id ?? _categoryId),
          ),
          const SizedBox(height: TokenSpace.s12),
        ],
        TextField(
          controller: _aliases,
          maxLength: 300,
          minLines: 1,
          maxLines: 2,
          decoration: InputDecoration(
            labelText: l10n.kindsAliases,
            hintText: l10n.kindsAliasesHint,
          ),
        ),
        SectionLabel(l10n.kindsIcon),
        const SizedBox(height: TokenSpace.s8),
        IconPicker(
          selected: _icon,
          onChanged: (icon) => setState(() => _icon = icon),
        ),
        const SizedBox(height: TokenSpace.s16),
        ..._recordsSection(l10n),
        const SizedBox(height: TokenSpace.s8),
        ..._ownSwitches(l10n),
        if (type != null)
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton(
              onPressed: () =>
                  Navigator.of(context)
                      .pop<_TypeValues>(_values(archive: true)),
              child: Text(l10n.kindsArchive),
            ),
          ),
        if (_error case final error?) ...[
          ErrorMessage(error),
          const SizedBox(height: TokenSpace.s12),
        ],
        const SizedBox(height: TokenSpace.s8),
        GradientButton(label: l10n.kindsSave, onPressed: _save),
      ],
    );
  }
}
