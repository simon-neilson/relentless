import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/session_icons.dart';
import '../log/entry_sheet.dart';
import 'session_kinds_providers.dart';
import 'session_summary_screen.dart';
import 'session_type_picker.dart';

/// Opens a finished session to change or delete it (FR-TRN-25): its name,
/// its type, when it ran and its notes. Gives the changed session, a
/// [SessionDeleted] when it went, or null when nothing changed.
Future<Object?> editSession(BuildContext context, WorkoutView workout) {
  ScaffoldMessenger.of(context).hideCurrentSnackBar();
  return showAppSheet<Object?>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => SessionEditSheet(workout: workout),
  );
}

/// The form for one finished session, with Delete, which asks first.
/// Deleting goes through the session's log entry when it has one, so it can
/// be undone; one with no entry goes for good, and says so.
class SessionEditSheet extends ConsumerStatefulWidget {
  const SessionEditSheet({super.key, required this.workout});

  final WorkoutView workout;

  @override
  ConsumerState<SessionEditSheet> createState() => _SessionEditSheetState();
}

class _SessionEditSheetState extends ConsumerState<SessionEditSheet> {
  late final _name = TextEditingController(text: widget.workout.name ?? '');
  late final _notes = TextEditingController(text: widget.workout.notes ?? '');
  late String? _typeId = widget.workout.sessionTypeId;
  late DateTime _start = (widget.workout.startedAt ?? DateTime.now()).toLocal();
  late DateTime _end = (widget.workout.endedAt ?? _start).toLocal();
  bool _busy = false;
  Object? _error;

  @override
  void dispose() {
    _name.dispose();
    _notes.dispose();
    super.dispose();
  }

  Future<void> _pickDay() async {
    final picked = await showDatePicker(
      context: context,
      initialDate: _start,
      firstDate: DateTime(_start.year - 10),
      lastDate: DateTime.now(),
    );
    if (picked == null) return;
    // The session moves to that day, keeping its times and length.
    final length = _end.difference(_start);
    setState(() {
      _start = DateTime(
        picked.year,
        picked.month,
        picked.day,
        _start.hour,
        _start.minute,
      );
      _end = _start.add(length);
    });
  }

  Future<void> _pickTime({required bool start}) async {
    final from = start ? _start : _end;
    final picked = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(from),
    );
    if (picked == null) return;
    setState(() {
      if (start) {
        final length = _end.difference(_start);
        _start = DateTime(
          _start.year,
          _start.month,
          _start.day,
          picked.hour,
          picked.minute,
        );
        _end = _start.add(length);
      } else {
        var end = DateTime(
          _start.year,
          _start.month,
          _start.day,
          picked.hour,
          picked.minute,
        );
        // An end before the start is the next morning.
        if (end.isBefore(_start)) end = end.add(const Duration(days: 1));
        _end = end;
      }
    });
  }

  Future<void> _pickType() async {
    final picked = await pickSessionType(context, selected: _typeId);
    if (picked != null) setState(() => _typeId = picked);
  }

  Future<void> _save() async {
    final w = widget.workout;
    final name = _name.text.trim();
    final notes = _notes.text.trim();
    final started = (w.startedAt ?? _start).toLocal();
    final ended = (w.endedAt ?? _end).toLocal();
    final request = UpdateWorkoutRequest(
      name: name.isEmpty || name == w.name ? null : name,
      notes: notes == (w.notes ?? '') ? null : notes,
      sessionTypeId: _typeId == w.sessionTypeId ? null : _typeId,
      startedAt: _start == started ? null : _start.toUtc(),
      endedAt: _end == ended ? null : _end.toUtc(),
    );
    if (request.toJson().isEmpty) {
      Navigator.of(context).pop();
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final saved = await ref
          .read(apiProvider)
          .training
          .patchWorkoutsById(id: w.id!, body: request);
      if (mounted) Navigator.of(context).pop(saved);
    } on Object catch (error) {
      if (mounted) {
        setState(() {
          _busy = false;
          _error = error;
        });
      }
    }
  }

  Future<void> _delete() async {
    final l10n = AppLocalizations.of(context);
    final entryId = widget.workout.summary?.activityEntryId;
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.trainDeleteSessionTitle),
        // With an entry it can be undone; without one it goes for good.
        content: Text(
          entryId == null
              ? l10n.trainDeleteSessionBody
              : l10n.trainDeleteSessionUndoable,
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            key: const ValueKey('trainConfirmDeleteSession'),
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(
              l10n.trainDeleteSession,
              style: const TextStyle(color: TokenColors.statusError),
            ),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final api = ref.read(apiProvider);
      if (entryId != null) {
        final result = await api.entries.deleteEntriesById(id: entryId);
        if (mounted) {
          Navigator.of(
            context,
          ).pop(SessionDeleted(EntryEdit(result: result, deletedId: entryId)));
        }
      } else {
        await api.training.deleteWorkoutsById(id: widget.workout.id!);
        if (mounted) Navigator.of(context).pop(const SessionDeleted(null));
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

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final kind = kindOf(
      ref.watch(sessionCategoriesProvider).value ?? const [],
      _typeId,
    );
    final time = DateFormat('h:mm a');
    String clock(DateTime t) => time.format(t).toLowerCase();
    final error = _error;
    return ListView(
      shrinkWrap: true,
      // showAppSheet keeps it clear of the keyboard.
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        Text(l10n.trainEditSession, style: TokenText.title),
        const SizedBox(height: TokenSpace.s12),
        TextField(
          key: const ValueKey('trainSessionName'),
          controller: _name,
          maxLength: 40,
          textCapitalization: TextCapitalization.sentences,
          decoration: InputDecoration(labelText: l10n.trainSessionName),
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: Icon(sessionIcon(kind?.type.icon ?? kind?.category.icon)),
          title: Text(kind?.type.name ?? ''),
          subtitle: Text(l10n.kindsSessionType),
          trailing: const Icon(LucideIcons.chevronRight),
          onTap: _busy ? null : _pickType,
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.calendar),
          title: Text(DateFormat('EEE d MMM y').format(_start)),
          subtitle: Text(l10n.logDate),
          onTap: _busy ? null : _pickDay,
        ),
        Row(
          children: [
            Expanded(
              child: ListTile(
                contentPadding: EdgeInsets.zero,
                leading: const Icon(LucideIcons.clock),
                title: Text(clock(_start)),
                subtitle: Text(l10n.trainSessionStarted),
                onTap: _busy ? null : () => _pickTime(start: true),
              ),
            ),
            Expanded(
              child: ListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(clock(_end)),
                subtitle: Text(l10n.trainSessionEnded),
                onTap: _busy ? null : () => _pickTime(start: false),
              ),
            ),
          ],
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          key: const ValueKey('trainSessionEditNotes'),
          controller: _notes,
          minLines: 2,
          maxLines: 6,
          maxLength: 1000,
          textCapitalization: TextCapitalization.sentences,
          decoration: InputDecoration(labelText: l10n.trainNotes),
        ),
        if (error != null) ...[
          const SizedBox(height: TokenSpace.s12),
          ErrorMessage(ApiProblem.from(error).message(l10n)),
        ],
        const SizedBox(height: TokenSpace.s16),
        GradientButton(label: l10n.logSave, busy: _busy, onPressed: _save),
        const SizedBox(height: TokenSpace.s8),
        TextButton.icon(
          key: const ValueKey('trainDeleteSession'),
          onPressed: _busy ? null : _delete,
          icon: const Icon(LucideIcons.trash2, color: TokenColors.statusError),
          label: Text(
            l10n.trainDeleteSession,
            style: const TextStyle(color: TokenColors.statusError),
          ),
        ),
      ],
    );
  }
}
