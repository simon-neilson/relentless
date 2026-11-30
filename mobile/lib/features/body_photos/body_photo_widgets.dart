import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'body_photos_data.dart';

/// A pose's name.
String poseLabel(AppLocalizations l10n, BodyPose pose) => switch (pose) {
  BodyPose.front => l10n.bodyPhotoPoseFront,
  BodyPose.side => l10n.bodyPhotoPoseSide,
  BodyPose.back => l10n.bodyPhotoPoseBack,
};

/// A measured level's name: neck, shoulders, chest, upperArm, waist, hips or
/// thigh.
String levelLabel(AppLocalizations l10n, String? level) => switch (level) {
  'neck' => l10n.bodyPhotoLevelNeck,
  'shoulders' => l10n.bodyPhotoLevelShoulders,
  'chest' => l10n.bodyPhotoLevelChest,
  'upperArm' => l10n.bodyPhotoLevelUpperArm,
  'waist' => l10n.bodyPhotoLevelWaist,
  'hips' || 'hip' => l10n.bodyPhotoLevelHips,
  'thigh' => l10n.bodyPhotoLevelThigh,
  _ => level ?? '',
};

/// Why a level wasn't measured.
String excludedLabel(AppLocalizations l10n, String? reason) => switch (reason) {
  'ARMS_TOUCHING' => l10n.bodyPhotoExcludedArms,
  'THIGHS_TOUCHING' => l10n.bodyPhotoExcludedThighs,
  _ => l10n.bodyPhotoExcludedOther,
};

/// A day as the Log writes it: Sun 29 Nov 2026.
String photoDay(String? day) {
  final parsed = day == null ? null : DateTime.tryParse(day);
  return parsed == null ? '' : DateFormat('EEE d MMM y').format(parsed);
}

/// A processed image: grey and alpha, shown on the dark background so the
/// cut-out reads clearly.
class ProcessedImage extends StatelessWidget {
  const ProcessedImage({super.key, required this.png, this.semanticLabel});

  final Uint8List png;
  final String? semanticLabel;

  @override
  Widget build(BuildContext context) {
    return AspectRatio(
      aspectRatio: 720 / 960,
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: TokenColors.bgDeep,
          borderRadius: BorderRadius.circular(TokenRadius.tile),
        ),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          child: Image.memory(
            png,
            fit: BoxFit.contain,
            gaplessPlayback: true,
            semanticLabel: semanticLabel,
          ),
        ),
      ),
    );
  }
}

/// A saved photo's processed image, loaded from the API.
class SavedPhotoImage extends ConsumerWidget {
  const SavedPhotoImage({super.key, required this.photo});

  final BodyPhotoView photo;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final label = l10n.bodyPhotoImageLabel(
      poseLabel(l10n, BodyPose.of(photo.pose?.value)),
      photoDay(photo.occurredOn),
    );
    if (photo.purged ?? false) {
      return AspectRatio(
        aspectRatio: 720 / 960,
        child: Center(
          child: Text(
            l10n.bodyPhotoErased,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ),
      );
    }
    return switch (ref.watch(bodyPhotoImageProvider(photo.id!))) {
      AsyncData(:final value) => ProcessedImage(
        png: value,
        semanticLabel: label,
      ),
      AsyncError() => AspectRatio(
        aspectRatio: 720 / 960,
        child: Center(
          child: Icon(LucideIcons.imageOff, color: TokenColors.textMuted),
        ),
      ),
      _ => const AspectRatio(
        aspectRatio: 720 / 960,
        child: Center(child: CircularProgressIndicator()),
      ),
    };
  }
}

/// Each level's figure, as a share of height with its ±, or why it wasn't
/// measured (FR-PHOTO-06).
class LevelsTable extends StatelessWidget {
  const LevelsTable({super.key, required this.levels});

  final List<BodyPhotoLevel> levels;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      children: [
        for (final level in levels)
          _Row(
            label: levelLabel(l10n, level.level),
            value: level.ratio == null
                ? excludedLabel(l10n, level.excluded)
                : l10n.bodyPhotoRatio(
                    (level.ratio! * 100).toStringAsFixed(1),
                    ((level.plusMinus ?? 0) * 100).toStringAsFixed(1),
                  ),
            muted: level.ratio == null,
          ),
      ],
    );
  }
}

/// The change in each level against the earlier photo; a tick when it's
/// bigger than its uncertainty (FR-PHOTO-06).
class ChangesTable extends StatelessWidget {
  const ChangesTable({super.key, required this.changes});

  final List<BodyPhotoChange> changes;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      children: [
        for (final change in changes)
          _Row(
            label: levelLabel(l10n, change.level),
            value: l10n.bodyPhotoChange(
              _signed((change.percent ?? 0).toDouble()),
              (change.plusMinus ?? 0).toStringAsFixed(1),
            ),
            trailing: (change.real ?? false)
                ? Tooltip(
                    message: l10n.bodyPhotoRealChange,
                    child: const Icon(
                      LucideIcons.check,
                      size: 18,
                      color: TokenColors.accentLight,
                    ),
                  )
                : null,
          ),
      ],
    );
  }

  static String _signed(double value) =>
      '${value > 0
          ? '+'
          : value < 0
          ? '−'
          : ''}${value.abs().toStringAsFixed(1)}';
}

/// Circumferences from a front and side pair, in centimetres (FR-PHOTO-06).
class CircumferencesTable extends StatelessWidget {
  const CircumferencesTable({super.key, required this.circumferences});

  final List<BodyPhotoCircumference> circumferences;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      children: [
        for (final c in circumferences)
          _Row(
            label: levelLabel(l10n, c.site),
            value: l10n.bodyPhotoCm(
              (c.cm ?? 0).toStringAsFixed(1),
              (c.plusMinus ?? 0).toStringAsFixed(1),
            ),
            trailing: Text(
              (c.calibrated ?? false)
                  ? l10n.bodyPhotoCalibrated(c.calibrationPairs ?? 0)
                  : l10n.bodyPhotoFromHeight,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
      ],
    );
  }
}

class _Row extends StatelessWidget {
  const _Row({
    required this.label,
    required this.value,
    this.muted = false,
    this.trailing,
  });

  final String label;
  final String value;
  final bool muted;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
      child: Row(
        children: [
          Expanded(child: Text(label, style: TokenText.body)),
          Text(
            value,
            style: TokenText.body.copyWith(
              color: muted ? TokenColors.textMuted : TokenColors.textPrimary,
            ),
          ),
          if (trailing != null) ...[
            const SizedBox(width: TokenSpace.s8),
            trailing!,
          ],
        ],
      ),
    );
  }
}

/// A day's body photos in the day view (FR-PHOTO-07): thumbnails that open
/// the photo. Nothing when there are none.
class DayBodyPhotos extends ConsumerWidget {
  const DayBodyPhotos({super.key, required this.day, required this.onOpen});

  /// 2026-11-29.
  final String day;
  final ValueChanged<String> onOpen;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final photos = ref.watch(bodyPhotosOnDayProvider(day)).value ?? const [];
    if (photos.isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: TokenLayout.cardGap),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.bodyPhotosTitle.toUpperCase(),
            style: TokenText.label.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s8),
          Wrap(
            spacing: TokenSpace.s10,
            runSpacing: TokenSpace.s10,
            children: [
              for (final photo in photos)
                SizedBox(
                  width: 56,
                  child: Semantics(
                    button: true,
                    label: l10n.bodyPhotoImageLabel(
                      poseLabel(l10n, BodyPose.of(photo.pose?.value)),
                      photoDay(photo.occurredOn),
                    ),
                    child: GestureDetector(
                      onTap: () => onOpen(photo.id!),
                      child: ExcludeSemantics(
                        child: SavedPhotoImage(photo: photo),
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ],
      ),
    );
  }
}
