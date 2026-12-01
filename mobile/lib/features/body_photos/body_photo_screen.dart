import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import '../log/undo.dart';
import 'body_photo_analysis.dart';
import 'body_photo_widgets.dart';
import 'body_photos_data.dart';
import 'secure_window.dart';

/// One body photo (FR-PHOTO-07): its image, fat and muscle against the photo
/// of the pose before it (FR-PHOTO-12), figures, the measured change since
/// that photo and circumferences for its day. It can be
/// edited, deleted with Undo, restored and deleted for good.
class BodyPhotoScreen extends ConsumerWidget {
  const BodyPhotoScreen({super.key, required this.id});

  final String id;

  void _changed(WidgetRef ref, BodyPhotoView? photo) {
    ref
      ..invalidate(bodyPhotoProvider(id))
      ..invalidate(bodyPhotosProvider);
    if (photo?.occurredOn case final day?) {
      ref.invalidate(bodyPhotosOnDayProvider(day));
    }
  }

  Future<void> _edit(
    BuildContext context,
    WidgetRef ref,
    BodyPhotoView photo,
  ) async {
    final l10n = AppLocalizations.of(context);
    final patch = await showAppSheet<BodyPhotoPatch>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => _EditSheet(photo: photo),
    );
    if (patch == null || !context.mounted) return;
    await _run(context, ref, photo, l10n.bodyPhotoEdited, () {
      return ref
          .read(apiProvider)
          .bodyPhotos
          .patchBodyPhotosById(id: id, body: patch);
    });
  }

  Future<void> _run(
    BuildContext context,
    WidgetRef ref,
    BodyPhotoView photo,
    String done,
    Future<BodyPhotoChangeResult> Function() change,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final result = await change();
      _changed(ref, photo);
      if (result.photo?.occurredOn case final day?) {
        ref.invalidate(bodyPhotosOnDayProvider(day));
      }
      final changesetId = result.changesetId;
      messenger
        ..hideCurrentSnackBar()
        ..showSnackBar(
          SnackBar(
            content: Text(done),
            duration: Duration(
              seconds: (result.undoSeconds ?? 10).clamp(1, 120),
            ),
            persist: false,
            action: changesetId == null
                ? null
                : SnackBarAction(
                    label: l10n.logUndo,
                    onPressed: () async {
                      if (!context.mounted) return;
                      await undoChange(context, ref, changesetId);
                      _changed(ref, photo);
                    },
                  ),
          ),
        );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _erase(
    BuildContext context,
    WidgetRef ref,
    BodyPhotoView photo,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final sure = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.bodyPhotoEraseTitle),
        content: Text(l10n.bodyPhotoEraseBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.bodyPhotoEraseConfirm),
          ),
        ],
      ),
    );
    if (sure != true) return;
    try {
      await ref.read(apiProvider).bodyPhotos.deleteBodyPhotosByIdErase(id: id);
      _changed(ref, photo);
      messenger.showSnackBar(
        SnackBar(content: Text(l10n.bodyPhotoErasedToast)),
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
    final async = ref.watch(bodyPhotoProvider(id));
    final photo = async.value;
    final deleted = photo?.deleted ?? false;
    final purged = photo?.purged ?? false;
    return SecureWindow(
      child: ScreenBackground(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          appBar: AppBar(
            leading: IconButton(
              icon: const Icon(LucideIcons.chevronLeft),
              tooltip: MaterialLocalizations.of(context).backButtonTooltip,
              onPressed: context.pop,
            ),
            title: Text(
              photo == null
                  ? l10n.bodyPhotosTitle
                  : l10n.bodyPhotoTitle(
                      poseLabel(l10n, BodyPose.of(photo.pose?.value)),
                      photoDay(photo.occurredOn),
                    ),
            ),
            actions: [
              if (photo != null && !purged)
                PopupMenuButton<String>(
                  tooltip: l10n.logMore,
                  icon: const Icon(LucideIcons.ellipsisVertical),
                  onSelected: (action) => switch (action) {
                    'edit' => _edit(context, ref, photo),
                    'delete' => _run(
                      context,
                      ref,
                      photo,
                      l10n.bodyPhotoDeleted,
                      () => ref
                          .read(apiProvider)
                          .bodyPhotos
                          .deleteBodyPhotosById(id: id),
                    ),
                    'restore' => _run(
                      context,
                      ref,
                      photo,
                      l10n.bodyPhotoRestored,
                      () => ref
                          .read(apiProvider)
                          .bodyPhotos
                          .postBodyPhotosByIdRestore(id: id),
                    ),
                    _ => _erase(context, ref, photo),
                  },
                  itemBuilder: (_) => [
                    if (!deleted) ...[
                      PopupMenuItem(
                        value: 'edit',
                        child: Text(l10n.bodyPhotoEdit),
                      ),
                      PopupMenuItem(
                        value: 'delete',
                        child: Text(l10n.bodyPhotoDelete),
                      ),
                    ] else
                      PopupMenuItem(
                        value: 'restore',
                        child: Text(l10n.bodyPhotoRestore),
                      ),
                    PopupMenuItem(
                      value: 'erase',
                      child: Text(l10n.bodyPhotoEraseTitle),
                    ),
                  ],
                ),
            ],
          ),
          body: switch (async) {
            AsyncData(:final value) => _body(context, l10n, value),
            AsyncError(:final error) when !async.isLoading => Padding(
              padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
              child: ErrorMessage(ApiProblem.from(error).message(l10n)),
            ),
            _ => const Center(child: CircularProgressIndicator()),
          },
        ),
      ),
    );
  }

  Widget _body(
    BuildContext context,
    AppLocalizations l10n,
    BodyPhotoView photo,
  ) {
    final changes = photo.changes ?? const <BodyPhotoChange>[];
    final circumferences =
        photo.circumferences ?? const <BodyPhotoCircumference>[];
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        if (photo.deleted ?? false) ...[
          Text(
            l10n.bodyPhotoDeletedNote,
            style: TokenText.bodyS.copyWith(color: TokenColors.statusWarning),
          ),
          const SizedBox(height: TokenSpace.s8),
        ],
        Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 320),
            child: SavedPhotoImage(photo: photo),
          ),
        ),
        if ((photo.note ?? '').isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s8),
          Text(photo.note!, style: TokenText.body),
        ],
        // Fat and muscle against the photo of the pose before it, or this
        // photo on its own when it's the first (FR-PHOTO-12).
        if (!(photo.deleted ?? false) && !(photo.purged ?? false)) ...[
          const SizedBox(height: TokenLayout.cardGap),
          BodyPhotoAnalysisCard(
            photoId: photo.id!,
            comparedWith: photo.comparedWith,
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
                if (photo.comparedWith case final earlier?)
                  Align(
                    alignment: AlignmentDirectional.centerEnd,
                    child: TextButton(
                      onPressed: () => context.push(
                        AppRoutes.bodyPhotoCompare(earlier, photo.id!),
                      ),
                      child: Text(l10n.bodyPhotoCompare),
                    ),
                  ),
              ],
            ),
          ),
        ],
        if (circumferences.isNotEmpty) ...[
          const SizedBox(height: TokenLayout.cardGap),
          GlassCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SectionLabel(l10n.bodyPhotoCircumferences),
                const SizedBox(height: TokenSpace.s8),
                CircumferencesTable(circumferences: circumferences),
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
              LevelsTable(levels: photo.levels ?? const <BodyPhotoLevel>[]),
            ],
          ),
        ),
      ],
    );
  }
}

/// Date, pose and note.
class _EditSheet extends ConsumerStatefulWidget {
  const _EditSheet({required this.photo});

  final BodyPhotoView photo;

  @override
  ConsumerState<_EditSheet> createState() => _EditSheetState();
}

class _EditSheetState extends ConsumerState<_EditSheet> {
  late DateTime _day =
      DateTime.tryParse(widget.photo.occurredOn ?? '') ?? DateTime.now();
  late BodyPose _pose = BodyPose.of(widget.photo.pose?.value);
  late final _note = TextEditingController(text: widget.photo.note ?? '');

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenLayout.screenPaddingX,
        vertical: TokenSpace.s16,
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.bodyPhotoEdit, style: TokenText.title),
          const SizedBox(height: TokenSpace.s12),
          Segmented<BodyPose>(
            semanticLabel: l10n.bodyPhotoPose,
            segments: [
              for (final pose in BodyPose.values) (pose, poseLabel(l10n, pose)),
            ],
            selected: _pose,
            onSelected: (pose) => setState(() => _pose = pose),
          ),
          const SizedBox(height: TokenSpace.s12),
          Row(
            children: [
              Expanded(
                child: Text(photoDay(apiDay(_day)), style: TokenText.body),
              ),
              TextButton(
                onPressed: () async {
                  final now = ref.read(clockProvider)();
                  final picked = await showDatePicker(
                    context: context,
                    initialDate: _day,
                    firstDate: DateTime(2000),
                    lastDate: DateTime(now.year, now.month, now.day),
                  );
                  if (picked != null) setState(() => _day = picked);
                },
                child: Text(l10n.bodyPhotoChangeDate),
              ),
            ],
          ),
          TextField(
            controller: _note,
            maxLength: 500,
            decoration: InputDecoration(labelText: l10n.bodyPhotoNote),
          ),
          const SizedBox(height: TokenSpace.s8),
          GradientButton(
            label: l10n.bodyPhotoSave,
            onPressed: () => Navigator.of(context).pop(
              BodyPhotoPatch(
                occurredOn: apiDay(_day),
                pose: BodyPhotoPatchPose.fromJson(_pose.value),
                note: _note.text.trim(),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
