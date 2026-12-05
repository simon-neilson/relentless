import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';
import 'live_session.dart';

/// An exercise's own note on its card in a session (FR-TRN-08): one line,
/// pinned under its name, and tapping it changes it. Nothing when there's
/// none: [AddExerciseNoteButton] adds one.
class ExerciseNote extends ConsumerWidget {
  const ExerciseNote({super.key, required this.exercise});

  final ExerciseView exercise;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final id = exercise.exerciseId;
    if (id == null) return const SizedBox.shrink();
    final note = exercise.notes?.trim() ?? '';
    if (note.isEmpty) return const SizedBox.shrink();
    void edit() => editExerciseNote(context, ref, exercise);
    return Semantics(
      button: true,
      label: l10n.trainNoteSemantics(note),
      excludeSemantics: true,
      child: Material(
        color: TokenColors.statusWarning.withValues(alpha: 0.10),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(TokenRadius.chip),
          side: BorderSide(
            color: TokenColors.statusWarning.withValues(alpha: 0.30),
          ),
        ),
        child: InkWell(
          key: const ValueKey('trainNote'),
          borderRadius: BorderRadius.circular(TokenRadius.chip),
          onTap: edit,
          child: ConstrainedBox(
            constraints: const BoxConstraints(
              minHeight: TokenLayout.minTouchTarget,
            ),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12),
              child: Row(
                children: [
                  const Icon(
                    LucideIcons.pin,
                    size: 15,
                    color: TokenColors.statusWarning,
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      note,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TokenText.bodyS.copyWith(fontSize: 13),
                    ),
                  ),
                  const SizedBox(width: 8),
                  const Icon(
                    LucideIcons.pencil,
                    size: 14,
                    color: TokenColors.textMuted,
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// The pin beside an exercise's name that adds a note, when it has none
/// (FR-TRN-08). It sits in the title row, so the card is no taller.
class AddExerciseNoteButton extends ConsumerWidget {
  const AddExerciseNoteButton({super.key, required this.exercise});

  final ExerciseView exercise;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    if (exercise.exerciseId == null) return const SizedBox.shrink();
    if ((exercise.notes?.trim() ?? '').isNotEmpty) {
      return const SizedBox.shrink();
    }
    final label = AppLocalizations.of(context).trainAddNote;
    // As tall as the line it ends, so the card doesn't grow.
    return Tooltip(
      message: label,
      child: Semantics(
        button: true,
        label: label,
        excludeSemantics: true,
        child: InkResponse(
          key: const ValueKey('trainAddNote'),
          radius: 22,
          onTap: () => editExerciseNote(context, ref, exercise),
          child: const SizedBox(
            width: 40,
            height: 18,
            child: Icon(
              LucideIcons.pin,
              size: 14,
              color: TokenColors.textMuted,
            ),
          ),
        ),
      ),
    );
  }
}

/// Opens the note's editor and saves a change (FR-TRN-08).
Future<void> editExerciseNote(
  BuildContext context,
  WidgetRef ref,
  ExerciseView exercise,
) async {
  final id = exercise.exerciseId;
  if (id == null) return;
  final note = exercise.notes?.trim() ?? '';
  final changed = await showAppSheet<String>(
    context: context,
    isScrollControlled: true,
    builder: (_) => _NoteSheet(name: exercise.name ?? '', note: note),
  );
  if (changed == null || changed.trim() == note) return;
  ref.read(liveSessionProvider.notifier).setExerciseNote(id, changed);
}

class _NoteSheet extends StatefulWidget {
  const _NoteSheet({required this.name, required this.note});

  final String name;
  final String note;

  @override
  State<_NoteSheet> createState() => _NoteSheetState();
}

class _NoteSheetState extends State<_NoteSheet> {
  late final _text = TextEditingController(text: widget.note);

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s16,
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(l10n.trainNoteTitle(widget.name), style: TokenText.title),
              const SizedBox(height: TokenSpace.s12),
              TextField(
                key: const ValueKey('trainNoteField'),
                controller: _text,
                autofocus: true,
                maxLength: 1000,
                minLines: 1,
                maxLines: 4,
                textCapitalization: TextCapitalization.sentences,
                decoration: InputDecoration(hintText: l10n.trainNoteHint),
              ),
            ],
          ),
        ),
        BottomActionBar(
          child: GradientButton(
            key: const ValueKey('trainNoteSave'),
            label: l10n.trainNoteSave,
            onPressed: () => Navigator.of(context).pop(_text.text),
          ),
        ),
      ],
    );
  }
}
