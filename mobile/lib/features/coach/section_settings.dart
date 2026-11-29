import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import 'context_sections.dart';

/// The small dialogs that change a section's settings. Each returns what was
/// chosen, or null if it was cancelled; the screen that opened it saves.

/// The first and last day a section applies. Null leaves that side open.
typedef ActiveDates = ({DateTime? from, DateTime? to});

/// Asks for the title of a new section of the user's own (FR-CTX-02).
Future<String?> showNewSectionDialog(BuildContext context) =>
    showDialog<String>(context: context, builder: (_) => const _NewSection());

/// Asks which coaching a section feeds (FR-CTX-05). Returns the task keys.
Future<List<String>?> showTaskScopeDialog(
  BuildContext context, {
  required List<String> current,
}) => showDialog<List<String>>(
  context: context,
  builder: (_) => _TaskScope(current: current),
);

/// Asks for the days a section applies (FR-CTX-01).
Future<ActiveDates?> showActiveDatesDialog(
  BuildContext context, {
  required ActiveDates current,
  required DateTime today,
}) => showDialog<ActiveDates>(
  context: context,
  builder: (_) => _Dates(current: current, today: today),
);

class _NewSection extends StatefulWidget {
  const _NewSection();

  @override
  State<_NewSection> createState() => _NewSectionState();
}

class _NewSectionState extends State<_NewSection> {
  final _title = TextEditingController();

  @override
  void dispose() {
    _title.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final title = _title.text.trim();
    return AlertDialog(
      title: Text(l10n.coachAddSectionTitle),
      content: TextField(
        controller: _title,
        autofocus: true,
        maxLength: 80,
        textCapitalization: TextCapitalization.sentences,
        onChanged: (_) => setState(() {}),
        decoration: InputDecoration(
          labelText: l10n.coachEditorTitleLabel,
          counterText: '',
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: title.isEmpty ? null : () => Navigator.pop(context, title),
          child: Text(l10n.coachAddSectionAdd),
        ),
      ],
    );
  }
}

class _TaskScope extends StatefulWidget {
  const _TaskScope({required this.current});

  final List<String> current;

  @override
  State<_TaskScope> createState() => _TaskScopeState();
}

class _TaskScopeState extends State<_TaskScope> {
  late final Set<String> _chosen = {...widget.current};

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.coachSectionUsedForHeading),
      contentPadding: const EdgeInsets.symmetric(vertical: TokenSpace.s12),
      content: SizedBox(
        width: double.maxFinite,
        child: ListView(
          shrinkWrap: true,
          children: [
            for (final task in coachTasks)
              CheckboxListTile(
                value: _chosen.contains(task),
                title: Text(taskLabel(l10n, task)),
                controlAffinity: ListTileControlAffinity.leading,
                onChanged: (on) => setState(
                  () => on ?? false ? _chosen.add(task) : _chosen.remove(task),
                ),
              ),
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: () => Navigator.pop(context, [
            for (final task in coachTasks)
              if (_chosen.contains(task)) task,
            // A task this build doesn't know stays as it was.
            for (final task in widget.current)
              if (!coachTasks.contains(task)) task,
          ]),
          child: Text(l10n.coachEditorSave),
        ),
      ],
    );
  }
}

class _Dates extends StatefulWidget {
  const _Dates({required this.current, required this.today});

  final ActiveDates current;
  final DateTime today;

  @override
  State<_Dates> createState() => _DatesState();
}

class _DatesState extends State<_Dates> {
  static final _shownDate = DateFormat('d MMM yyyy');

  late DateTime? _from = widget.current.from;
  late DateTime? _to = widget.current.to;

  Future<DateTime?> _pick(DateTime? current) => showDatePicker(
    context: context,
    initialDate: current ?? widget.today,
    firstDate: DateTime(widget.today.year - 20),
    lastDate: DateTime(widget.today.year + 20),
  );

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final from = _from;
    final to = _to;
    final outOfOrder = from != null && to != null && from.isAfter(to);

    Widget row({
      required String label,
      required DateTime? date,
      required String pickTooltip,
      required String clearTooltip,
      required ValueChanged<DateTime?> onChanged,
    }) => ListTile(
      contentPadding: EdgeInsets.zero,
      title: Text(label),
      subtitle: Text(
        date == null ? l10n.coachDatesNotSet : _shownDate.format(date),
      ),
      trailing: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (date != null)
            IconButton(
              icon: const Icon(LucideIcons.x),
              tooltip: clearTooltip,
              onPressed: () => onChanged(null),
            ),
          IconButton(
            icon: const Icon(LucideIcons.calendar),
            tooltip: pickTooltip,
            onPressed: () async {
              final picked = await _pick(date);
              if (picked != null) onChanged(picked);
            },
          ),
        ],
      ),
    );

    return AlertDialog(
      title: Text(l10n.coachSectionDatesHeading),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          row(
            label: l10n.coachDatesFrom,
            date: from,
            pickTooltip: l10n.coachDatesPickFrom,
            clearTooltip: l10n.coachDatesClearFrom,
            onChanged: (date) => setState(() => _from = date),
          ),
          row(
            label: l10n.coachDatesTo,
            date: to,
            pickTooltip: l10n.coachDatesPickTo,
            clearTooltip: l10n.coachDatesClearTo,
            onChanged: (date) => setState(() => _to = date),
          ),
          if (outOfOrder) ErrorMessage(l10n.coachDatesOrder),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: outOfOrder
              ? null
              : () => Navigator.pop(context, (from: from, to: to)),
          child: Text(l10n.coachEditorSave),
        ),
      ],
    );
  }
}
