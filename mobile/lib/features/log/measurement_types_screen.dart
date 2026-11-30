import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';

/// Every measurement type, archived ones too.
final allMeasurementTypesProvider =
    FutureProvider.autoDispose<List<MeasurementTypeView>>((ref) async {
      final response = await ref
          .watch(apiProvider)
          .measurementTypes
          .getMeasurementTypes();
      return response.types ?? const <MeasurementTypeView>[];
    }, retry: (_, _) => null);

/// Your measurement types, archived ones left out.
final measurementTypesProvider =
    FutureProvider.autoDispose<List<MeasurementTypeView>>((ref) async {
      return [
        for (final type in await ref.watch(allMeasurementTypesProvider.future))
          if (type.archivedAt == null) type,
      ];
    }, retry: (_, _) => null);

/// Every version of a type's definition, newest first (FR-MEAS-05).
final definitionVersionsProvider = FutureProvider.autoDispose
    .family<List<MeasurementDefinitionVersion>, String>((ref, id) async {
      final response = await ref
          .watch(apiProvider)
          .measurementTypes
          .getMeasurementTypesByIdVersions(id: id);
      final versions = [...?response.versions]
        ..sort((a, b) => (b.version ?? 0).compareTo(a.version ?? 0));
      return versions;
    }, retry: (_, _) => null);

/// Measurement types with their definitions (FR-MEAS-01, FR-MEAS-04,
/// FR-MEAS-05): what, how, when and with what each one is measured. Confirm
/// a seeded definition as it is, or edit it, which starts a new version;
/// earlier values keep the version they were taken under.
class MeasurementTypesScreen extends ConsumerWidget {
  const MeasurementTypesScreen({super.key});

  Future<void> _change(
    BuildContext context,
    WidgetRef ref,
    MeasurementTypeView type,
    UpdateMeasurementTypeRequest change,
    String done,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await ref
          .read(apiProvider)
          .measurementTypes
          .patchMeasurementTypesById(id: type.id!, body: change);
      ref
        ..invalidate(allMeasurementTypesProvider)
        ..invalidate(definitionVersionsProvider(type.id!));
      messenger.showSnackBar(SnackBar(content: Text(done)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _edit(
    BuildContext context,
    WidgetRef ref,
    MeasurementTypeView type,
  ) async {
    final l10n = AppLocalizations.of(context);
    final change = await showModalBottomSheet<UpdateMeasurementTypeRequest>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => _DefinitionForm(type: type),
    );
    if (change == null || !context.mounted) return;
    await _change(
      context,
      ref,
      type,
      change,
      l10n.measurementSavedVersion((type.definitionVersion ?? 0) + 1),
    );
  }

  /// Adds a type of your own (FR-MEAS-01).
  Future<void> _create(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final request = await showModalBottomSheet<CreateMeasurementTypeRequest>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => const _NewTypeForm(),
    );
    if (request == null || !context.mounted) return;
    try {
      await ref
          .read(apiProvider)
          .measurementTypes
          .postMeasurementTypes(body: request);
      ref.invalidate(allMeasurementTypesProvider);
      messenger.showSnackBar(
        SnackBar(content: Text(l10n.measurementAdded(request.label))),
      );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final all = ref.watch(allMeasurementTypesProvider);
    final archived = [
      for (final type in all.value ?? const <MeasurementTypeView>[])
        if (type.archivedAt != null) type,
    ];
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.measurementTitle),
        ),
        body: ListView(
          padding: EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24 + MediaQuery.paddingOf(context).bottom,
          ),
          children: [
            Text(
              l10n.measurementIntro,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s12),
            Align(
              alignment: AlignmentDirectional.centerStart,
              child: OutlinedButton.icon(
                onPressed: () => _create(context, ref),
                icon: const Icon(LucideIcons.plus),
                label: Text(l10n.measurementAdd),
              ),
            ),
            const SizedBox(height: TokenLayout.cardGap),
            ...switch (all) {
              AsyncData(:final value) => [
                for (final type in value)
                  if (type.archivedAt == null) ...[
                    _TypeCard(
                      type: type,
                      onConfirm: () => _change(
                        context,
                        ref,
                        type,
                        const UpdateMeasurementTypeRequest(confirm: true),
                        l10n.measurementConfirmedToast(type.label ?? ''),
                      ),
                      onEdit: () => _edit(context, ref, type),
                      onArchive: () => _change(
                        context,
                        ref,
                        type,
                        const UpdateMeasurementTypeRequest(archived: true),
                        l10n.measurementArchivedToast(type.label ?? ''),
                      ),
                      onHistory: () => showModalBottomSheet<void>(
                        context: context,
                        isScrollControlled: true,
                        useSafeArea: true,
                        builder: (_) => _VersionsSheet(type: type),
                      ),
                    ),
                    const SizedBox(height: TokenLayout.cardGap),
                  ],
                if (archived.isNotEmpty) ...[
                  const SizedBox(height: TokenSpace.s8),
                  SectionLabel(l10n.measurementArchived),
                  const SizedBox(height: TokenSpace.s8),
                  GlassCard(
                    padding: EdgeInsets.zero,
                    child: Column(
                      children: [
                        for (final (index, type) in archived.indexed) ...[
                          if (index > 0) const Divider(height: 1),
                          ListTile(
                            title: Text(type.label ?? ''),
                            subtitle: (type.unit ?? '').isEmpty
                                ? null
                                : Text(type.unit!),
                            trailing: TextButton(
                              onPressed: () => _change(
                                context,
                                ref,
                                type,
                                const UpdateMeasurementTypeRequest(
                                  archived: false,
                                ),
                                l10n.measurementRestoredToast(type.label ?? ''),
                              ),
                              child: Text(l10n.measurementRestore),
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
                ],
              ],
              AsyncError(:final error) when !all.isLoading => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton(
                    onPressed: () =>
                        ref.invalidate(allMeasurementTypesProvider),
                    child: Text(l10n.tryAgain),
                  ),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
          ],
        ),
      ),
    );
  }
}

class _TypeCard extends StatelessWidget {
  const _TypeCard({
    required this.type,
    required this.onConfirm,
    required this.onEdit,
    required this.onHistory,
    required this.onArchive,
  });

  final MeasurementTypeView type;
  final VoidCallback onConfirm;
  final VoidCallback onEdit;
  final VoidCallback onHistory;
  final VoidCallback onArchive;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final confirmed = type.definitionConfirmed == true;
    final unit = type.unit ?? '';
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  unit.isEmpty ? type.label ?? '' : '${type.label} ($unit)',
                  style: TokenText.title,
                ),
              ),
              Text(
                l10n.measurementVersion(type.definitionVersion ?? 1),
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
          DefinitionText(type.definition),
          const SizedBox(height: TokenSpace.s8),
          if (!confirmed)
            Row(
              children: [
                const Icon(
                  LucideIcons.info,
                  size: 16,
                  color: TokenColors.statusWarning,
                ),
                const SizedBox(width: TokenSpace.s8),
                Expanded(
                  child: Text(
                    l10n.measurementNotConfirmed,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.statusWarning,
                    ),
                  ),
                ),
              ],
            ),
          Wrap(
            alignment: WrapAlignment.end,
            children: [
              TextButton(
                onPressed: onArchive,
                child: Text(l10n.measurementArchive),
              ),
              TextButton(
                onPressed: onHistory,
                child: Text(l10n.measurementHistory),
              ),
              TextButton(onPressed: onEdit, child: Text(l10n.measurementEdit)),
              if (!confirmed)
                TextButton(
                  onPressed: onConfirm,
                  child: Text(l10n.measurementConfirm),
                ),
            ],
          ),
        ],
      ),
    );
  }
}

/// A definition's four parts (FR-MEAS-04), each under its label.
class DefinitionText extends StatelessWidget {
  const DefinitionText(this.definition, {super.key});

  final MeasurementDefinition? definition;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final definition = this.definition;
    if (definition == null) return const SizedBox.shrink();
    final parts = [
      (l10n.measurementWhat, definition.what),
      (l10n.measurementHow, definition.how),
      (l10n.measurementWhen, definition.timing),
      (l10n.measurementEquipment, definition.equipment),
    ];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        for (final (label, text) in parts)
          if (text.trim().isNotEmpty)
            Padding(
              padding: const EdgeInsets.only(bottom: TokenSpace.s4),
              child: Text.rich(
                TextSpan(
                  children: [
                    TextSpan(
                      text: '$label  ',
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                    TextSpan(text: text, style: TokenText.bodyS),
                  ],
                ),
              ),
            ),
      ],
    );
  }
}

/// Edits a definition, as a new version. Pops the change, or nothing.
class _DefinitionForm extends StatefulWidget {
  const _DefinitionForm({required this.type});

  final MeasurementTypeView type;

  @override
  State<_DefinitionForm> createState() => _DefinitionFormState();
}

class _DefinitionFormState extends State<_DefinitionForm> {
  late final MeasurementDefinition? _start = widget.type.definition;
  late final _what = TextEditingController(text: _start?.what ?? '');
  late final _how = TextEditingController(text: _start?.how ?? '');
  late final _timing = TextEditingController(text: _start?.timing ?? '');
  late final _equipment = TextEditingController(text: _start?.equipment ?? '');
  bool _equivalent = false;

  @override
  void dispose() {
    for (final field in [_what, _how, _timing, _equipment]) {
      field.dispose();
    }
    super.dispose();
  }

  void _save() {
    final definition = MeasurementDefinition(
      what: _what.text.trim(),
      how: _how.text.trim(),
      timing: _timing.text.trim(),
      equipment: _equipment.text.trim(),
    );
    final start = _start;
    if (start != null &&
        definition.what == start.what &&
        definition.how == start.how &&
        definition.timing == start.timing &&
        definition.equipment == start.equipment) {
      Navigator.of(context).pop();
      return;
    }
    Navigator.of(context).pop(
      UpdateMeasurementTypeRequest(
        definition: definition,
        equivalentToPrevious: _equivalent,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget field(TextEditingController controller, String label, String hint) =>
        Padding(
          padding: const EdgeInsets.only(bottom: TokenSpace.s8),
          child: TextField(
            controller: controller,
            minLines: 1,
            maxLines: 4,
            maxLength: 500,
            decoration: InputDecoration(labelText: label, hintText: hint),
          ),
        );
    return Padding(
      padding: EdgeInsets.only(bottom: MediaQuery.viewInsetsOf(context).bottom),
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s20,
          TokenLayout.screenPaddingX,
          TokenSpace.s24,
        ),
        children: [
          Text(
            l10n.measurementEditTitle(widget.type.label ?? ''),
            style: TokenText.title,
          ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.measurementEditBody,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          field(_what, l10n.measurementWhat, l10n.measurementWhatHint),
          field(_how, l10n.measurementHow, l10n.measurementHowHint),
          field(_timing, l10n.measurementWhen, l10n.measurementWhenHint),
          field(
            _equipment,
            l10n.measurementEquipment,
            l10n.measurementEquipmentHint,
          ),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            value: _equivalent,
            onChanged: (on) => setState(() => _equivalent = on),
            title: Text(l10n.measurementEquivalent),
            subtitle: Text(l10n.measurementEquivalentBody),
          ),
          const SizedBox(height: TokenSpace.s12),
          GradientButton(label: l10n.logSave, onPressed: _save),
        ],
      ),
    );
  }
}

/// Every version of a type's definition, newest first (FR-MEAS-05).
class _VersionsSheet extends ConsumerWidget {
  const _VersionsSheet({required this.type});

  final MeasurementTypeView type;

  static final _changed = DateFormat('d MMM yyyy');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final versions = ref.watch(definitionVersionsProvider(type.id!));
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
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
          l10n.measurementHistoryTitle(type.label ?? ''),
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s12),
        ...switch (versions) {
          AsyncData(:final value) => [
            for (final version in value) ...[
              SectionLabel(l10n.measurementVersion(version.version ?? 1)),
              const SizedBox(height: TokenSpace.s4),
              Text(
                [
                  if (version.changedAt case final at?)
                    _changed.format(at.toLocal()),
                  if (version.equivalentToPrevious == true)
                    l10n.measurementEquivalentShort,
                ].join(' · '),
                style: muted,
              ),
              const SizedBox(height: TokenSpace.s4),
              DefinitionText(version.definition),
              const SizedBox(height: TokenSpace.s12),
            ],
          ],
          AsyncError(:final error) => [
            ErrorMessage(ApiProblem.from(error).message(l10n)),
          ],
          _ => [const Center(child: CircularProgressIndicator())],
        },
      ],
    );
  }
}

/// A new type of your own (FR-MEAS-01): its name, unit, kind of value,
/// other words for it, and its definition (FR-MEAS-04). Pops the request,
/// or nothing.
class _NewTypeForm extends StatefulWidget {
  const _NewTypeForm();

  @override
  State<_NewTypeForm> createState() => _NewTypeFormState();
}

class _NewTypeFormState extends State<_NewTypeForm> {
  static final _notKey = RegExp('[^a-z0-9]+');

  final _label = TextEditingController();
  final _unit = TextEditingController();
  final _aliases = TextEditingController();
  final _what = TextEditingController();
  final _how = TextEditingController();
  final _timing = TextEditingController();
  final _equipment = TextEditingController();
  var _kind = CreateMeasurementTypeRequestValueKind.number;
  String? _error;

  @override
  void dispose() {
    for (final field in [
      _label,
      _unit,
      _aliases,
      _what,
      _how,
      _timing,
      _equipment,
    ]) {
      field.dispose();
    }
    super.dispose();
  }

  /// The type's key, from its name: "Calf (left)" is calf_left.
  static String keyFor(String label) {
    var key = label
        .toLowerCase()
        .replaceAll(_notKey, '_')
        .replaceAll(RegExp('^_+|_+\$'), '');
    if (key.isEmpty || !RegExp('^[a-z]').hasMatch(key)) key = 'm_$key';
    return key.length > 40 ? key.substring(0, 40) : key;
  }

  void _save() {
    final l10n = AppLocalizations.of(context);
    final label = _label.text.trim();
    final what = _what.text.trim();
    if (label.isEmpty || what.isEmpty) {
      setState(() => _error = l10n.measurementNewNeeds);
      return;
    }
    Navigator.of(context).pop(
      CreateMeasurementTypeRequest(
        key: keyFor(label),
        label: label,
        unit: _unit.text.trim(),
        valueKind: _kind,
        aliases: [
          for (final alias in _aliases.text.split(','))
            if (alias.trim().isNotEmpty) alias.trim(),
        ],
        definition: MeasurementDefinition(
          what: what,
          how: _how.text.trim(),
          timing: _timing.text.trim(),
          equipment: _equipment.text.trim(),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget field(
      TextEditingController controller,
      String label, {
      String? hint,
      int maxLength = 500,
      int maxLines = 4,
    }) => Padding(
      padding: const EdgeInsets.only(bottom: TokenSpace.s8),
      child: TextField(
        controller: controller,
        minLines: 1,
        maxLines: maxLines,
        maxLength: maxLength,
        decoration: InputDecoration(labelText: label, hintText: hint),
      ),
    );
    return Padding(
      padding: EdgeInsets.only(bottom: MediaQuery.viewInsetsOf(context).bottom),
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s20,
          TokenLayout.screenPaddingX,
          TokenSpace.s24,
        ),
        children: [
          Text(l10n.measurementNewTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.measurementNewBody,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          field(
            _label,
            l10n.measurementNewName,
            hint: l10n.measurementNewNameHint,
            maxLength: 60,
            maxLines: 1,
          ),
          field(
            _unit,
            l10n.measurementNewUnit,
            hint: l10n.measurementNewUnitHint,
            maxLength: 20,
            maxLines: 1,
          ),
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s12),
            child: SegmentedButton<CreateMeasurementTypeRequestValueKind>(
              segments: [
                ButtonSegment(
                  value: CreateMeasurementTypeRequestValueKind.number,
                  label: Text(l10n.measurementKindNumber),
                ),
                ButtonSegment(
                  value: CreateMeasurementTypeRequestValueKind.pair,
                  label: Text(l10n.measurementKindPair),
                ),
                ButtonSegment(
                  value: CreateMeasurementTypeRequestValueKind.text,
                  label: Text(l10n.measurementKindText),
                ),
              ],
              selected: {_kind},
              onSelectionChanged: (chosen) =>
                  setState(() => _kind = chosen.single),
            ),
          ),
          field(
            _aliases,
            l10n.measurementNewAliases,
            hint: l10n.measurementNewAliasesHint,
            maxLength: 300,
            maxLines: 2,
          ),
          field(_what, l10n.measurementWhat, hint: l10n.measurementWhatHint),
          field(_how, l10n.measurementHow, hint: l10n.measurementHowHint),
          field(_timing, l10n.measurementWhen, hint: l10n.measurementWhenHint),
          field(
            _equipment,
            l10n.measurementEquipment,
            hint: l10n.measurementEquipmentHint,
          ),
          if (_error case final error?) ...[
            ErrorMessage(error),
            const SizedBox(height: TokenSpace.s12),
          ],
          const SizedBox(height: TokenSpace.s8),
          GradientButton(label: l10n.measurementNewSave, onPressed: _save),
        ],
      ),
    );
  }
}
