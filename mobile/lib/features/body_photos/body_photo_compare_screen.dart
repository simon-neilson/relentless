import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'body_photo_analysis.dart';
import 'body_photo_widgets.dart';
import 'body_photos_data.dart';
import 'secure_window.dart';

/// Two photos of the same pose and the change between them.
final bodyPhotoComparisonProvider = FutureProvider.autoDispose
    .family<BodyPhotoComparison, (String, String)>(
      (ref, ids) => ref
          .watch(apiProvider)
          .bodyPhotos
          .getBodyPhotosCompare(a: ids.$1, b: ids.$2),
      retry: (_, _) => null,
    );

/// Two photos of a pose side by side, or overlaid with a slider (FR-PHOTO-07):
/// the earlier tinted `accent.light`, the later white. Since both are in the
/// standard frame, the change shows where it happened.
class BodyPhotoCompareScreen extends ConsumerStatefulWidget {
  const BodyPhotoCompareScreen({super.key, required this.a, required this.b});

  final String a;
  final String b;

  @override
  ConsumerState<BodyPhotoCompareScreen> createState() =>
      _BodyPhotoCompareScreenState();
}

class _BodyPhotoCompareScreenState
    extends ConsumerState<BodyPhotoCompareScreen> {
  bool _overlay = false;
  double _mix = 0.5;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final async = ref.watch(bodyPhotoComparisonProvider((widget.a, widget.b)));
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
            title: Text(l10n.bodyPhotoCompare),
            actions: [
              IconButton(
                tooltip: _overlay
                    ? l10n.bodyPhotoSideBySide
                    : l10n.bodyPhotoOverlay,
                icon: Icon(
                  _overlay ? LucideIcons.columns2 : LucideIcons.layers,
                ),
                onPressed: () => setState(() => _overlay = !_overlay),
              ),
            ],
          ),
          body: switch (async) {
            AsyncData(:final value) => _body(l10n, value),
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

  Widget _body(AppLocalizations l10n, BodyPhotoComparison comparison) {
    final earlier = comparison.earlier!;
    final later = comparison.later!;
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        if (_overlay) ...[
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 340),
              child: _Overlay(earlier: earlier, later: later, mix: _mix),
            ),
          ),
          Slider(
            value: _mix,
            label: l10n.bodyPhotoOverlayMix,
            onChanged: (value) => setState(() => _mix = value),
          ),
          Row(
            children: [
              Expanded(child: _Caption(photo: earlier)),
              _Caption(photo: later, end: true),
            ],
          ),
        ] else
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              for (final (index, photo) in [earlier, later].indexed) ...[
                if (index > 0) const SizedBox(width: TokenSpace.s10),
                Expanded(
                  child: Column(
                    children: [
                      SavedPhotoImage(photo: photo),
                      const SizedBox(height: TokenSpace.s4),
                      _Caption(photo: photo),
                    ],
                  ),
                ),
              ],
            ],
          ),
        const SizedBox(height: TokenLayout.cardGap),
        // Fat and muscle first: what the change is made of (FR-PHOTO-12).
        BodyPhotoAnalysisCard(photoId: later.id!, comparedWith: earlier.id),
        const SizedBox(height: TokenLayout.cardGap),
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionLabel(l10n.bodyPhotoChangeTitle),
              const SizedBox(height: TokenSpace.s8),
              if ((comparison.changes ?? const []).isEmpty)
                Text(
                  l10n.bodyPhotoNoChanges,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                )
              else
                ChangesTable(changes: comparison.changes!),
            ],
          ),
        ),
      ],
    );
  }
}

class _Caption extends StatelessWidget {
  const _Caption({required this.photo, this.end = false});

  final BodyPhotoView photo;
  final bool end;

  @override
  Widget build(BuildContext context) {
    return Text(
      photoDay(photo.occurredOn),
      textAlign: end ? TextAlign.end : TextAlign.center,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    );
  }
}

/// Both photos stacked: the earlier tinted, the later white, [mix] of the
/// way to the later.
class _Overlay extends ConsumerWidget {
  const _Overlay({
    required this.earlier,
    required this.later,
    required this.mix,
  });

  final BodyPhotoView earlier;
  final BodyPhotoView later;
  final double mix;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final a = ref.watch(bodyPhotoImageProvider(earlier.id!)).value;
    final b = ref.watch(bodyPhotoImageProvider(later.id!)).value;
    if (a == null || b == null) {
      return const AspectRatio(
        aspectRatio: 720 / 960,
        child: Center(child: CircularProgressIndicator()),
      );
    }
    return AspectRatio(
      aspectRatio: 720 / 960,
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: TokenColors.bgDeep,
          borderRadius: BorderRadius.circular(TokenRadius.tile),
        ),
        child: Stack(
          fit: StackFit.expand,
          children: [
            Opacity(
              opacity: 1 - mix,
              child: ColorFiltered(
                colorFilter: const ColorFilter.mode(
                  TokenColors.accentLight,
                  BlendMode.modulate,
                ),
                child: Image.memory(
                  a,
                  fit: BoxFit.contain,
                  gaplessPlayback: true,
                ),
              ),
            ),
            Opacity(
              opacity: mix,
              child: Image.memory(
                b,
                fit: BoxFit.contain,
                gaplessPlayback: true,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
