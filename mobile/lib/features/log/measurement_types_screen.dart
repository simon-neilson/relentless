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

/// Your measurement types, archived ones left out.
final measurementTypesProvider =
    FutureProvider.autoDispose<List<MeasurementTypeView>>((ref) async {
      final response = await ref
          .watch(apiProvider)
          .measurementTypes
          .getMeasurementTypes();
      return [
        for (final type in response.types ?? const <MeasurementTypeView>[])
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
        ..invalidate(measurementTypesProvider)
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

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final types = ref.watch(measurementTypesProvider);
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
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ),
          children: [
            Text(
              l10n.measurementIntro,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenLayout.cardGap),
            ...switch (types) {
              AsyncData(:final value) => [
                for (final type in value) ...[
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
                    onHistory: () => showModalBottomSheet<void>(
                      context: context,
                      isScrollControlled: true,
                      useSafeArea: true,
                      builder: (_) => _VersionsSheet(type: type),
                    ),
                  ),
                  const SizedBox(height: TokenLayout.cardGap),
                ],
              ],
              AsyncError(:final error) when !types.isLoading => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton(
                    onPressed: () => ref.invalidate(measurementTypesProvider),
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
  });

  final MeasurementTypeView type;
  final VoidCallback onConfirm;
  final VoidCallback onEdit;
  final VoidCallback onHistory;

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
