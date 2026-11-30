import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';
import 'import_screen.dart' show importProvenanceLabel;
import 'measurement_types_screen.dart' show measurementTypesProvider;

/// Opens the form for which column is which; null when it's closed without
/// saving (FR-BACK-06).
Future<ImportMapping?> editImportMapping(BuildContext context, ImportView job) {
  return showModalBottomSheet<ImportMapping>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => ImportMappingSheet(job: job),
  );
}

/// A measurement column being mapped.
class _MeasurementRow {
  _MeasurementRow({this.column, this.typeKey, String? unit})
    : unit = TextEditingController(text: unit ?? '');

  String? column;
  String? typeKey;
  final TextEditingController unit;
}

/// An activity column being mapped.
class _ActivityRow {
  _ActivityRow({this.column, String type = 'workout'})
    : type = TextEditingController(text: type);

  String? column;
  final TextEditingController type;
}

/// Which column holds the date, the day's numbers, alcohol, notes,
/// measurements and activities. Columns are picked from the sheet's headers.
class ImportMappingSheet extends ConsumerStatefulWidget {
  const ImportMappingSheet({super.key, required this.job});

  final ImportView job;

  @override
  ConsumerState<ImportMappingSheet> createState() => _ImportMappingSheetState();
}

class _ImportMappingSheetState extends ConsumerState<ImportMappingSheet> {
  static final _activityType = RegExp(r'^[a-z][a-z0-9_]{0,39}$');

  late final ImportViewMapping? _from = widget.job.mapping;
  late String? _sheet = _from?.sheet ?? widget.job.sheet;
  late String? _date = _from?.dateColumn ?? _guessDate();
  late String? _kcal = _from?.kcal;
  late String? _protein = _from?.proteinG;
  late String? _carbs = _from?.carbsG;
  late String? _fat = _from?.fatG;
  late String? _sugar = _from?.sugarG;
  late bool _carbsExcludeSugar = _from?.carbsExcludeSugar ?? false;
  late String? _fibre = _from?.fibreG;
  late String? _alcohol = _from?.alcohol;
  late ImportMappingAlcoholAs _alcoholAs =
      _from?.alcoholAs ?? ImportMappingAlcoholAs.mark;
  late String? _notes = _from?.notes;
  late ImportMappingProvenance _provenance =
      _from?.provenance ?? ImportMappingProvenance.precise;
  late final _dateFormat = TextEditingController(text: _from?.dateFormat);
  late final _measurements = [
    for (final column in _from?.measurements ?? const <MeasurementColumn>[])
      _MeasurementRow(
        column: column.column,
        typeKey: column.typeKey,
        unit: column.unit,
      ),
  ];
  late final _activities = [
    for (final column in _from?.activities ?? const <ActivityColumn>[])
      _ActivityRow(column: column.column, type: column.type),
  ];
  String? _error;

  /// The sheets that can be imported here; a gym grid is imported from Train.
  List<SheetView> get _sheets => [
    for (final sheet in widget.job.sheets ?? const <SheetView>[])
      if (sheet.gymGrid != true) sheet,
  ];

  List<String> get _headers {
    for (final sheet in _sheets) {
      if (sheet.name == _sheet) return sheet.headers ?? const [];
    }
    return widget.job.headers ?? const [];
  }

  String? _guessDate() {
    for (final header in widget.job.headers ?? const <String>[]) {
      if (header.toLowerCase().contains('date')) return header;
    }
    return null;
  }

  @override
  void dispose() {
    _dateFormat.dispose();
    for (final row in _measurements) {
      row.unit.dispose();
    }
    for (final row in _activities) {
      row.type.dispose();
    }
    super.dispose();
  }

  /// Picks another sheet, keeping only the columns it also has.
  void _pickSheet(String? sheet) {
    setState(() {
      _sheet = sheet;
      final headers = _headers.toSet();
      String? keep(String? column) =>
          column != null && headers.contains(column) ? column : null;
      _date = keep(_date) ?? _guessDate();
      _kcal = keep(_kcal);
      _protein = keep(_protein);
      _carbs = keep(_carbs);
      _fat = keep(_fat);
      _sugar = keep(_sugar);
      _fibre = keep(_fibre);
      _alcohol = keep(_alcohol);
      _notes = keep(_notes);
      for (final row in _measurements) {
        row.column = keep(row.column);
      }
      for (final row in _activities) {
        row.column = keep(row.column);
      }
    });
  }

  void _save() {
    final l10n = AppLocalizations.of(context);
    final date = _date;
    if (date == null) {
      setState(() => _error = l10n.importMappingNeedsDate);
      return;
    }
    final activities = <ActivityColumn>[];
    for (final row in _activities) {
      final type = row.type.text.trim().toLowerCase().replaceAll(' ', '_');
      final column = row.column;
      if (column == null) continue;
      if (!_activityType.hasMatch(type)) {
        setState(() => _error = l10n.importMappingBadActivity);
        return;
      }
      activities.add(ActivityColumn(column: column, type: type));
    }
    String? text(TextEditingController controller) =>
        controller.text.trim().isEmpty ? null : controller.text.trim();
    Navigator.of(context).pop(
      ImportMapping(
        sheet: _sheet,
        dateColumn: date,
        dateFormat: text(_dateFormat),
        kcal: _kcal,
        proteinG: _protein,
        carbsG: _carbs,
        fatG: _fat,
        sugarG: _sugar,
        carbsExcludeSugar:
            _sugar != null && _carbs != null && _carbsExcludeSugar
            ? true
            : null,
        fibreG: _fibre,
        alcohol: _alcohol,
        alcoholAs: _alcohol == null ? null : _alcoholAs,
        notes: _notes,
        measurements: [
          for (final row in _measurements)
            if ((row.column, row.typeKey) case (final column?, final type?))
              MeasurementColumn(
                column: column,
                typeKey: type,
                unit: text(row.unit),
              ),
        ],
        activities: activities,
        provenance: _provenance,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final headers = _headers;
    final types = [
      for (final type
          in ref.watch(measurementTypesProvider).value ??
              const <MeasurementTypeView>[])
        if (type.valueKind == MeasurementTypeViewValueKind.number &&
            type.key != null)
          type,
    ];

    Widget column(
      String label,
      String? value,
      ValueChanged<String?> onChanged, {
      bool required = false,
    }) => Padding(
      padding: const EdgeInsets.only(bottom: TokenSpace.s12),
      child: DropdownButtonFormField<String?>(
        // A new key when the sheet changes, so the field shows its new value.
        key: ValueKey('$label/$_sheet/$value'),
        initialValue: headers.contains(value) ? value : null,
        isExpanded: true,
        decoration: InputDecoration(labelText: label),
        hint: required ? Text(l10n.importColumnChoose) : null,
        items: [
          if (!required)
            DropdownMenuItem<String?>(child: Text(l10n.importColumnNone)),
          for (final header in headers)
            DropdownMenuItem<String?>(
              value: header,
              child: Text(header, overflow: TextOverflow.ellipsis),
            ),
        ],
        onChanged: (value) => setState(() => onChanged(value)),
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
          Text(l10n.importMappingTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.importMappingBody,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          if (_sheets.length > 1)
            Padding(
              padding: const EdgeInsets.only(bottom: TokenSpace.s12),
              child: DropdownButtonFormField<String>(
                initialValue: _sheet,
                isExpanded: true,
                decoration: InputDecoration(labelText: l10n.importFieldSheet),
                items: [
                  for (final sheet in _sheets)
                    DropdownMenuItem(
                      value: sheet.name,
                      child: Text(sheet.name ?? ''),
                    ),
                ],
                onChanged: _pickSheet,
              ),
            ),
          column(
            l10n.importFieldDate,
            _date,
            (value) => _date = value,
            required: true,
          ),
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s12),
            child: TextField(
              controller: _dateFormat,
              maxLength: 40,
              decoration: InputDecoration(
                labelText: l10n.importFieldDateFormat,
                hintText: 'd/M/yyyy',
                helperText: l10n.importFieldDateFormatHint,
              ),
            ),
          ),
          column(l10n.importFieldKcal, _kcal, (value) => _kcal = value),
          column(
            l10n.importFieldProtein,
            _protein,
            (value) => _protein = value,
          ),
          column(l10n.importFieldCarbs, _carbs, (value) => _carbs = value),
          column(l10n.importFieldFat, _fat, (value) => _fat = value),
          column(l10n.importFieldSugar, _sugar, (value) => _sugar = value),
          if (_sugar != null && _carbs != null)
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(l10n.importCarbsExcludeSugar),
              subtitle: Text(l10n.importCarbsExcludeSugarBody),
              value: _carbsExcludeSugar,
              onChanged: (value) => setState(() => _carbsExcludeSugar = value),
            ),
          column(l10n.importFieldFibre, _fibre, (value) => _fibre = value),
          column(l10n.importFieldNotes, _notes, (value) => _notes = value),
          column(
            l10n.importFieldAlcohol,
            _alcohol,
            (value) => _alcohol = value,
          ),
          if (_alcohol != null)
            Padding(
              padding: const EdgeInsets.only(bottom: TokenSpace.s12),
              child: SegmentedButton<ImportMappingAlcoholAs>(
                segments: [
                  ButtonSegment(
                    value: ImportMappingAlcoholAs.mark,
                    label: Text(l10n.importAlcoholMark),
                  ),
                  ButtonSegment(
                    value: ImportMappingAlcoholAs.stdDrinks,
                    label: Text(l10n.importAlcoholDrinks),
                  ),
                ],
                selected: {_alcoholAs},
                onSelectionChanged: (chosen) =>
                    setState(() => _alcoholAs = chosen.single),
              ),
            ),
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s12),
            child: DropdownButtonFormField<ImportMappingProvenance>(
              initialValue: _provenance,
              isExpanded: true,
              decoration: InputDecoration(
                labelText: l10n.importFieldProvenance,
              ),
              items: [
                for (final provenance in ImportMappingProvenance.values)
                  DropdownMenuItem(
                    value: provenance,
                    child: Text(importProvenanceLabel(l10n, provenance)),
                  ),
              ],
              onChanged: (value) => setState(
                () => _provenance = value ?? ImportMappingProvenance.precise,
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          SectionLabel(l10n.importMeasurementsSection),
          const SizedBox(height: TokenSpace.s8),
          for (final row in _measurements)
            _RowCard(
              onRemove: () => setState(() {
                _measurements.remove(row);
                row.unit.dispose();
              }),
              removeLabel: l10n.importRemoveColumn,
              children: [
                column(
                  l10n.importFieldColumn,
                  row.column,
                  (value) => row.column = value,
                  required: true,
                ),
                DropdownButtonFormField<String>(
                  initialValue: types.any((type) => type.key == row.typeKey)
                      ? row.typeKey
                      : null,
                  isExpanded: true,
                  decoration: InputDecoration(
                    labelText: l10n.importFieldMeasurement,
                  ),
                  items: [
                    for (final type in types)
                      DropdownMenuItem(
                        value: type.key,
                        child: Text(
                          [
                            type.label ?? type.key!,
                            if (type.unit case final unit?) '($unit)',
                          ].join(' '),
                        ),
                      ),
                  ],
                  onChanged: (value) => setState(() => row.typeKey = value),
                ),
                const SizedBox(height: TokenSpace.s12),
                TextField(
                  controller: row.unit,
                  maxLength: 20,
                  decoration: InputDecoration(
                    labelText: l10n.importFieldUnit,
                    helperText: l10n.importFieldUnitHint,
                  ),
                ),
              ],
            ),
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton.icon(
              icon: const Icon(LucideIcons.plus, size: 18),
              onPressed: () =>
                  setState(() => _measurements.add(_MeasurementRow())),
              label: Text(l10n.importAddMeasurement),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          SectionLabel(l10n.importActivitiesSection),
          const SizedBox(height: TokenSpace.s8),
          for (final row in _activities)
            _RowCard(
              onRemove: () => setState(() {
                _activities.remove(row);
                row.type.dispose();
              }),
              removeLabel: l10n.importRemoveColumn,
              children: [
                column(
                  l10n.importFieldColumn,
                  row.column,
                  (value) => row.column = value,
                  required: true,
                ),
                TextField(
                  controller: row.type,
                  maxLength: 40,
                  decoration: InputDecoration(
                    labelText: l10n.importFieldActivityType,
                    helperText: l10n.importFieldActivityTypeHint,
                  ),
                ),
              ],
            ),
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton.icon(
              icon: const Icon(LucideIcons.plus, size: 18),
              onPressed: () => setState(() => _activities.add(_ActivityRow())),
              label: Text(l10n.importAddActivity),
            ),
          ),
          if (_error case final error?) ...[
            const SizedBox(height: TokenSpace.s12),
            ErrorMessage(error),
          ],
          const SizedBox(height: TokenSpace.s16),
          GradientButton(label: l10n.importMappingSave, onPressed: _save),
        ],
      ),
    );
  }
}

/// One measurement or activity column, with a button to take it out.
class _RowCard extends StatelessWidget {
  const _RowCard({
    required this.children,
    required this.onRemove,
    required this.removeLabel,
  });

  final List<Widget> children;
  final VoidCallback onRemove;
  final String removeLabel;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: TokenSpace.s12),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(child: Column(children: children)),
          IconButton(
            icon: const Icon(LucideIcons.x),
            tooltip: removeLabel,
            onPressed: onRemove,
          ),
        ],
      ),
    );
  }
}
