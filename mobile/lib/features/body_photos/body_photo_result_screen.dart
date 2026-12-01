import 'dart:convert';
import 'dart:typed_data';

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
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'body_photo_widgets.dart';
import 'body_photos_data.dart';
import 'secure_window.dart';

/// The processed photo before it's saved (DESIGN.md, Log → Body photos):
/// what's kept, what may make it harder to compare, its figures against the
/// last photo of the pose, and its date and note. Pops true once saved,
/// false to retake.
class BodyPhotoResultScreen extends ConsumerStatefulWidget {
  const BodyPhotoResultScreen({
    super.key,
    required this.preview,
    required this.pose,
    this.takenOn,
  });

  final BodyPhotoPreview preview;
  final BodyPose pose;

  /// The day a gallery photo says it was taken; today when null.
  final DateTime? takenOn;

  @override
  ConsumerState<BodyPhotoResultScreen> createState() =>
      _BodyPhotoResultScreenState();
}

class _BodyPhotoResultScreenState extends ConsumerState<BodyPhotoResultScreen> {
  late final Uint8List _png = base64Decode(widget.preview.image ?? '');
  late DateTime _day;
  final _note = TextEditingController();
  bool _saving = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    final now = ref.read(clockProvider)();
    final today = DateTime(now.year, now.month, now.day);
    final taken = widget.takenOn;
    _day = taken == null || taken.isAfter(today) ? today : taken;
  }

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  Future<void> _pickDay() async {
    final now = ref.read(clockProvider)();
    final picked = await showDatePicker(
      context: context,
      initialDate: _day,
      firstDate: DateTime(2000),
      lastDate: DateTime(now.year, now.month, now.day),
    );
    if (picked != null) setState(() => _day = picked);
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await ref
          .read(apiProvider)
          .bodyPhotos
          .postBodyPhotos(
            body: BodyPhotoSaveRequest(
              token: widget.preview.token!,
              occurredOn: apiDay(_day),
              note: _note.text.trim().isEmpty ? null : _note.text.trim(),
            ),
          );
      ref
        ..invalidate(bodyPhotosProvider)
        ..invalidate(bodyPhotosOnDayProvider(apiDay(_day)));
      if (mounted) Navigator.of(context).pop(true);
    } on Object catch (error) {
      setState(() {
        _saving = false;
        _error = ApiProblem.from(error).message(l10n);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final problems = widget.preview.problems ?? const <BodyPhotoProblem>[];
    final changes = widget.preview.changes ?? const <BodyPhotoChange>[];
    final save = problems.isEmpty
        ? GradientButton(
            label: l10n.bodyPhotoSave,
            busy: _saving,
            onPressed: _save,
          )
        : null;
    return SecureWindow(
      child: ScreenBackground(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          appBar: AppBar(
            leading: IconButton(
              icon: const Icon(LucideIcons.x),
              tooltip: l10n.bodyPhotoRetake,
              onPressed: () => Navigator.of(context).pop(false),
            ),
            title: Text(
              l10n.bodyPhotoResultTitle(
                poseLabel(
                  l10n,
                  // A photo that clearly shows the other pose is measured
                  // as that one.
                  widget.preview.pose == null
                      ? widget.pose
                      : BodyPose.of(widget.preview.pose!.value),
                ),
              ),
            ),
          ),
          body: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
              TokenLayout.screenPaddingX,
              TokenSpace.s24,
            ).clearSystemBar(context),
            children: [
              Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 320),
                  child: ProcessedImage(
                    png: _png,
                    semanticLabel: l10n.bodyPhotoProcessedLabel,
                  ),
                ),
              ),
              const SizedBox(height: TokenSpace.s8),
              Text(
                l10n.bodyPhotoKeptNote,
                textAlign: TextAlign.center,
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
              if (problems.isNotEmpty) ...[
                const SizedBox(height: TokenLayout.cardGap),
                GlassCard(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      SectionLabel(l10n.bodyPhotoProblemsTitle),
                      const SizedBox(height: TokenSpace.s8),
                      for (final problem in problems)
                        Padding(
                          padding: const EdgeInsets.symmetric(
                            vertical: TokenSpace.s4,
                          ),
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              const Icon(
                                LucideIcons.triangleAlert,
                                size: 18,
                                color: TokenColors.statusWarning,
                              ),
                              const SizedBox(width: TokenSpace.s10),
                              Expanded(
                                child: Text(
                                  problem.advice ?? '',
                                  style: TokenText.body,
                                ),
                              ),
                            ],
                          ),
                        ),
                    ],
                  ),
                ),
              ],
              if (changes.isNotEmpty) ...[
                const SizedBox(height: TokenLayout.cardGap),
                GlassCard(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      SectionLabel(l10n.bodyPhotoSinceLast),
                      const SizedBox(height: TokenSpace.s8),
                      ChangesTable(changes: changes),
                    ],
                  ),
                ),
              ],
              const SizedBox(height: TokenLayout.cardGap),
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SectionLabel(l10n.bodyPhotoFigures),
                    const SizedBox(height: TokenSpace.s8),
                    LevelsTable(
                      levels: widget.preview.levels ?? const <BodyPhotoLevel>[],
                    ),
                  ],
                ),
              ),
              const SizedBox(height: TokenLayout.cardGap),
              Row(
                children: [
                  const Icon(LucideIcons.calendar, size: 18),
                  const SizedBox(width: TokenSpace.s8),
                  Expanded(
                    child: Text(photoDay(apiDay(_day)), style: TokenText.body),
                  ),
                  TextButton(
                    onPressed: _saving ? null : _pickDay,
                    child: Text(l10n.bodyPhotoChangeDate),
                  ),
                ],
              ),
              TextField(
                controller: _note,
                maxLength: 500,
                decoration: InputDecoration(labelText: l10n.bodyPhotoNote),
              ),
              if (_error != null) ...[
                Text(
                  _error!,
                  style: TokenText.bodyS.copyWith(
                    color: TokenColors.statusError,
                  ),
                ),
                const SizedBox(height: TokenSpace.s8),
              ],
              const SizedBox(height: TokenSpace.s12),
              if (save != null) ...[
                save,
                const SizedBox(height: TokenSpace.s8),
                TextButton(
                  onPressed: _saving
                      ? null
                      : () => Navigator.of(context).pop(false),
                  child: Text(l10n.bodyPhotoRetake),
                ),
              ] else ...[
                GradientButton(
                  label: l10n.bodyPhotoRetake,
                  onPressed: _saving
                      ? null
                      : () => Navigator.of(context).pop(false),
                ),
                const SizedBox(height: TokenSpace.s8),
                TextButton(
                  onPressed: _saving ? null : _save,
                  child: _saving
                      ? const SizedBox.square(
                          dimension: 18,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        )
                      : Text(l10n.bodyPhotoSaveAnyway),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}
