import 'package:flutter/foundation.dart';

import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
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
import 'body_camera_screen.dart';
import 'body_photo_batch_screen.dart';
import 'body_photo_result_screen.dart';
import 'body_photo_widgets.dart';
import 'body_photos_data.dart';
import 'secure_window.dart';

/// The version of the body photo consent text shown (FR-PHOTO-01). Raise it
/// with `relentless.consent.versions.body-photos` when the text changes.
const bodyPhotoConsentVersion = 1;

/// Body photos (FR-PHOTO-07, DESIGN.md Log → Body photos): taking a front and
/// side pair, choosing one from the gallery, and every photo of a pose,
/// newest first. Two of the same pose can be compared.
class BodyPhotosScreen extends ConsumerStatefulWidget {
  const BodyPhotosScreen({super.key});

  @override
  ConsumerState<BodyPhotosScreen> createState() => _BodyPhotosScreenState();
}

class _BodyPhotosScreenState extends ConsumerState<BodyPhotosScreen> {
  BodyPose _pose = BodyPose.front;
  bool _comparing = false;
  final _selected = <String>[];

  void _toggle(BodyPhotoView photo) {
    final id = photo.id!;
    setState(() {
      if (_selected.remove(id)) return;
      if (_selected.length == 2) _selected.removeAt(0);
      _selected.add(id);
    });
  }

  Future<void> _withdraw() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final sure = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.bodyPhotoWithdrawTitle),
        content: Text(l10n.bodyPhotoWithdrawBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.bodyPhotoWithdrawConfirm),
          ),
        ],
      ),
    );
    if (sure != true) return;
    try {
      await ref.read(apiProvider).bodyPhotos.deleteBodyPhotosConsent();
      ref
        ..invalidate(bodyPhotoConsentProvider)
        ..invalidate(bodyPhotosProvider);
      messenger.showSnackBar(SnackBar(content: Text(l10n.bodyPhotoWithdrawn)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final consent = ref.watch(bodyPhotoConsentProvider);
    final agreed = consent.value?.current ?? false;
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
            title: Text(l10n.bodyPhotosTitle),
            actions: [
              if (agreed)
                PopupMenuButton<String>(
                  tooltip: l10n.logMore,
                  icon: const Icon(LucideIcons.ellipsisVertical),
                  onSelected: (_) => _withdraw(),
                  itemBuilder: (_) => [
                    PopupMenuItem(
                      value: 'withdraw',
                      child: Text(l10n.bodyPhotoWithdrawTitle),
                    ),
                  ],
                ),
            ],
          ),
          body: switch (consent) {
            AsyncData(:final value) when !(value.current ?? false) =>
              const _ConsentView(),
            AsyncData() => _photos(l10n),
            AsyncError(:final error) when !consent.isLoading => Padding(
              padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
              child: ErrorMessage(ApiProblem.from(error).message(l10n)),
            ),
            _ => const Center(child: CircularProgressIndicator()),
          },
        ),
      ),
    );
  }

  Widget _photos(AppLocalizations l10n) {
    final all = ref.watch(bodyPhotosProvider);
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        GlassCard(
          hero: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(l10n.bodyPhotosIntro, style: TokenText.body),
              const SizedBox(height: TokenSpace.s12),
              GradientButton(
                label: l10n.bodyPhotoTakePair,
                onPressed: () => context.push(AppRoutes.bodyPhotoCamera),
              ),
              const SizedBox(height: TokenSpace.s8),
              OutlinedButton.icon(
                onPressed: () => addBodyPhotosFromGallery(context, ref),
                icon: const Icon(LucideIcons.image),
                label: Text(l10n.bodyPhotoFromGallery),
              ),
              TextButton(
                onPressed: () => showBodyPhotoGuide(context, _pose),
                child: Text(l10n.bodyPhotoHowTo),
              ),
            ],
          ),
        ),
        const SizedBox(height: TokenLayout.cardGap),
        Segmented<BodyPose>(
          semanticLabel: l10n.bodyPhotoPose,
          segments: [
            for (final pose in BodyPose.values) (pose, poseLabel(l10n, pose)),
          ],
          selected: _pose,
          onSelected: (pose) => setState(() {
            _pose = pose;
            _selected.clear();
          }),
        ),
        const SizedBox(height: TokenSpace.s12),
        ...switch (all) {
          AsyncData(:final value) => _grid(
            l10n,
            value.reversed
                .where((p) => BodyPose.of(p.pose?.value) == _pose)
                .toList(),
          ),
          AsyncError(:final error) when !all.isLoading => [
            ErrorMessage(ApiProblem.from(error).message(l10n)),
          ],
          _ => [const Center(child: CircularProgressIndicator())],
        },
      ],
    );
  }

  List<Widget> _grid(AppLocalizations l10n, List<BodyPhotoView> photos) {
    if (photos.isEmpty) {
      return [
        Text(
          l10n.bodyPhotoNoneYet(poseLabel(l10n, _pose)),
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
      ];
    }
    return [
      Row(
        children: [
          Expanded(child: SectionLabel(l10n.bodyPhotoCount(photos.length))),
          if (photos.length > 1)
            TextButton(
              onPressed: () => setState(() {
                _comparing = !_comparing;
                _selected.clear();
              }),
              child: Text(_comparing ? l10n.cancel : l10n.bodyPhotoCompare),
            ),
        ],
      ),
      if (_comparing) ...[
        Text(
          l10n.bodyPhotoPickTwo,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s8),
      ],
      GridView.count(
        crossAxisCount: 3,
        shrinkWrap: true,
        physics: const NeverScrollableScrollPhysics(),
        mainAxisSpacing: TokenSpace.s10,
        crossAxisSpacing: TokenSpace.s10,
        childAspectRatio: 0.62,
        children: [
          for (final photo in photos)
            _Thumbnail(
              photo: photo,
              selected: _selected.contains(photo.id),
              onTap: _comparing
                  ? () => _toggle(photo)
                  : () => context.push(AppRoutes.bodyPhoto(photo.id!)),
            ),
        ],
      ),
      if (_comparing && _selected.length == 2) ...[
        const SizedBox(height: TokenSpace.s12),
        GradientButton(
          label: l10n.bodyPhotoCompare,
          onPressed: () => context.push(
            AppRoutes.bodyPhotoCompare(_selected[0], _selected[1]),
          ),
        ),
      ],
    ];
  }
}

class _Thumbnail extends StatelessWidget {
  const _Thumbnail({
    required this.photo,
    required this.selected,
    required this.onTap,
  });

  final BodyPhotoView photo;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      selected: selected,
      child: GestureDetector(
        onTap: onTap,
        child: Column(
          children: [
            DecoratedBox(
              position: DecorationPosition.foreground,
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(TokenRadius.tile),
                border: selected
                    ? Border.all(color: TokenColors.accentLight, width: 2)
                    : null,
              ),
              child: SavedPhotoImage(photo: photo),
            ),
            const SizedBox(height: TokenSpace.s4),
            Text(
              photoDay(photo.occurredOn),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
          ],
        ),
      ),
    );
  }
}

/// Asking for the body photo consent where it's used (FR-PHOTO-01): what's
/// kept, what's removed and who sees it, then Agree.
class _ConsentView extends ConsumerStatefulWidget {
  const _ConsentView();

  @override
  ConsumerState<_ConsentView> createState() => _ConsentViewState();
}

class _ConsentViewState extends ConsumerState<_ConsentView> {
  bool _busy = false;
  String? _error;

  Future<void> _agree() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref
          .read(apiProvider)
          .bodyPhotos
          .putBodyPhotosConsent(
            body: const BodyPhotoConsentRequest(
              version: bodyPhotoConsentVersion,
            ),
          );
      ref.invalidate(bodyPhotoConsentProvider);
    } on Object catch (error) {
      setState(() {
        _busy = false;
        _error = ApiProblem.from(error).message(l10n);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        GlassCard(
          hero: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(l10n.bodyPhotoConsentTitle, style: TokenText.title),
              const SizedBox(height: TokenSpace.s12),
              for (final line in [
                l10n.bodyPhotoConsentWhy,
                l10n.bodyPhotoConsentKept,
                l10n.bodyPhotoConsentOriginal,
                l10n.bodyPhotoConsentClaude,
                // iOS can't block screenshots, so the iPhone says so
                // (FR-IOS-06).
                defaultTargetPlatform == TargetPlatform.iOS
                    ? l10n.bodyPhotoConsentStoredIphone
                    : l10n.bodyPhotoConsentStored,
                l10n.bodyPhotoConsentTattoos,
                l10n.bodyPhotoConsentWithdraw,
              ]) ...[
                Text(line, style: TokenText.body),
                const SizedBox(height: TokenSpace.s10),
              ],
              if (_error != null) ...[
                ErrorMessage(_error!),
                const SizedBox(height: TokenSpace.s8),
              ],
              GradientButton(
                label: l10n.bodyPhotoConsentAgree,
                busy: _busy,
                onPressed: _agree,
              ),
              const SizedBox(height: TokenSpace.s8),
              Center(
                child: TextButton(
                  onPressed: context.pop,
                  child: Text(l10n.bodyPhotoConsentNotNow),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// Photos taken earlier, from the gallery, several at once (FR-PHOTO-11):
/// each one's pose is found and it's saved, on the Adding photos screen.
Future<void> addBodyPhotosFromGallery(
  BuildContext context,
  WidgetRef ref,
) async {
  final List<GalleryPick> picks;
  picks = await ref
      .read(bodyPhotoGalleryProvider)
      .pickMany(limit: bodyPhotoBatchLimit);
  if (picks.isEmpty || !context.mounted) return;
  await Navigator.of(context).push<void>(
    MaterialPageRoute(builder: (_) => BodyPhotoBatchScreen(picks: picks)),
  );
  ref.invalidate(bodyPhotosProvider);
}

/// One gallery photo whose pose couldn't be found (FR-PHOTO-11): its pose
/// is chosen, then it's processed and shown on the result screen to save.
/// True when it was saved.
Future<bool> addBodyPhotoWithPose(
  BuildContext context,
  WidgetRef ref,
  GalleryPhoto photo,
) async {
  final l10n = AppLocalizations.of(context);
  final navigator = Navigator.of(context);
  final pose = await showAppSheet<BodyPose>(
    context: context,
    useSafeArea: true,
    builder: (_) => const _PoseSheet(),
  );
  if (pose == null || !context.mounted) return false;
  unawaited(
    showDialog<void>(
      context: context,
      barrierDismissible: false,
      builder: (_) => PopScope(
        canPop: false,
        child: AlertDialog(
          content: Row(
            children: [
              const CircularProgressIndicator(),
              const SizedBox(width: TokenSpace.s16),
              Expanded(child: Text(l10n.bodyPhotoProcessing)),
            ],
          ),
        ),
      ),
    ),
  );
  BodyPhotoPreview preview;
  try {
    preview = await processBodyPhoto(ref.read(apiProvider), photo.jpeg, pose);
  } on Object catch (error) {
    navigator.pop();
    if (!context.mounted) return false;
    await showDialog<void>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.bodyPhotoCantUse),
        content: Text(ApiProblem.from(error).message(l10n)),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: Text(l10n.bodyPhotoOk),
          ),
        ],
      ),
    );
    return false;
  }
  navigator.pop();
  final saved = await navigator.push<bool>(
    MaterialPageRoute(
      builder: (_) => BodyPhotoResultScreen(
        preview: preview,
        pose: pose,
        takenOn: photo.takenOn,
      ),
    ),
  );
  return saved ?? false;
}

/// Which pose a gallery photo is.
class _PoseSheet extends StatefulWidget {
  const _PoseSheet();

  @override
  State<_PoseSheet> createState() => _PoseSheetState();
}

class _PoseSheetState extends State<_PoseSheet> {
  BodyPose _pose = BodyPose.front;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.bodyPhotoWhichPose, style: TokenText.title),
          const SizedBox(height: TokenSpace.s12),
          Segmented<BodyPose>(
            semanticLabel: l10n.bodyPhotoPose,
            segments: [
              for (final pose in BodyPose.values) (pose, poseLabel(l10n, pose)),
            ],
            selected: _pose,
            onSelected: (pose) => setState(() => _pose = pose),
          ),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.bodyPhotoUseThis,
            onPressed: () => Navigator.of(context).pop(_pose),
          ),
        ],
      ),
    );
  }
}
