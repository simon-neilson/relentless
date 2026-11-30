import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import 'body_photo_widgets.dart';
import 'body_photos_data.dart';
import 'body_photos_screen.dart';
import 'secure_window.dart';

/// Where one chosen photo is up to (FR-PHOTO-11).
sealed class _Item {
  const _Item();
}

class _Waiting extends _Item {
  const _Waiting();
}

class _Adding extends _Item {
  const _Adding();
}

class _Added extends _Item {
  const _Added(this.result, {this.removed = false, this.busy = false});

  final BodyPhotoAdded result;
  final bool removed;
  final bool busy;

  BodyPhotoView get photo => result.photo!;
}

class _NotAdded extends _Item {
  const _NotAdded(this.message, {this.photo, this.unclearPose = false});

  final String message;

  /// The cleaned photo, kept only while this screen is open, so it can be
  /// added with a chosen pose.
  final GalleryPhoto? photo;
  final bool unclearPose;
}

/// A photo added with a chosen pose from its row.
class _AddedWithPose extends _Item {
  const _AddedWithPose();
}

/// Adding photos (FR-PHOTO-11, DESIGN.md Log → Body photos): each chosen
/// photo goes to the server in turn, has its pose found and is saved, with no
/// confirmation. Added ones can be removed; refused ones say why.
class BodyPhotoBatchScreen extends ConsumerStatefulWidget {
  const BodyPhotoBatchScreen({super.key, required this.picks});

  final List<GalleryPick> picks;

  @override
  ConsumerState<BodyPhotoBatchScreen> createState() =>
      _BodyPhotoBatchScreenState();
}

class _BodyPhotoBatchScreenState extends ConsumerState<BodyPhotoBatchScreen> {
  late final List<_Item> _items = [
    for (final _ in widget.picks) const _Waiting(),
  ];

  /// Retries of one photo reuse its key, so it's never saved twice.
  late final String _batch = DateTime.now().microsecondsSinceEpoch.toString();

  bool _leaving = false;

  bool get _done => _items.every((i) => i is! _Waiting && i is! _Adding);

  @override
  void initState() {
    super.initState();
    _run();
  }

  @override
  void dispose() {
    _leaving = true;
    super.dispose();
  }

  /// One at a time, in the order chosen: only one original is ever on the
  /// server (FR-PHOTO-03).
  Future<void> _run() async {
    final api = ref.read(apiProvider);
    for (var i = 0; i < widget.picks.length; i++) {
      if (_leaving) return;
      _set(i, const _Adding());
      GalleryPhoto photo;
      try {
        photo = await widget.picks[i]();
      } on Object {
        if (_leaving) return;
        _set(i, _NotAdded(_l10n.bodyPhotoNotAnImage));
        continue;
      }
      try {
        final added = await addBodyPhoto(
          api,
          photo,
          idempotencyKey: 'body-photo-batch-$_batch-$i',
        );
        if (_leaving) return;
        _set(i, _Added(added));
      } on Object catch (error) {
        if (_leaving) return;
        final problem = ApiProblem.from(error);
        final unclear = problem.reason == 'UNCLEAR_POSE';
        _set(
          i,
          _NotAdded(
            problem.message(_l10n),
            photo: unclear ? photo : null,
            unclearPose: unclear,
          ),
        );
      }
    }
  }

  AppLocalizations get _l10n => AppLocalizations.of(context);

  void _set(int i, _Item item) {
    if (!mounted) return;
    setState(() => _items[i] = item);
  }

  Future<void> _remove(int i, _Added item) async {
    final l10n = _l10n;
    final messenger = ScaffoldMessenger.of(context);
    final restore = item.removed;
    _set(i, _Added(item.result, removed: item.removed, busy: true));
    try {
      final bodyPhotos = ref.read(apiProvider).bodyPhotos;
      final id = item.photo.id!;
      if (restore) {
        await bodyPhotos.postBodyPhotosByIdRestore(id: id);
      } else {
        await bodyPhotos.deleteBodyPhotosById(id: id);
      }
      _set(i, _Added(item.result, removed: !restore));
    } on Object catch (error) {
      _set(i, _Added(item.result, removed: item.removed));
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _addWithPose(int i, _NotAdded item) async {
    final saved = await addBodyPhotoWithPose(context, ref, item.photo!);
    if (saved) _set(i, const _AddedWithPose());
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final finished = _items.where((i) => i is! _Waiting && i is! _Adding);
    final added = _items
        .where((i) => (i is _Added && !i.removed) || i is _AddedWithPose)
        .length;
    final notAdded = _items.whereType<_NotAdded>().length;
    return SecureWindow(
      child: ScreenBackground(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          appBar: AppBar(
            leading: IconButton(
              icon: const Icon(LucideIcons.chevronLeft),
              tooltip: MaterialLocalizations.of(context).backButtonTooltip,
              onPressed: () => Navigator.of(context).pop(),
            ),
            title: Text(l10n.bodyPhotoBatchTitle),
          ),
          body: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
              TokenLayout.screenPaddingX,
              TokenSpace.s24,
            ).clearSystemBar(context),
            children: [
              Text(
                l10n.bodyPhotoBatchIntro,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
              const SizedBox(height: TokenSpace.s8),
              Text(
                _done
                    ? l10n.bodyPhotoBatchSummary(added, notAdded)
                    : l10n.bodyPhotoBatchProgress(
                        finished.length + 1,
                        _items.length,
                      ),
                style: TokenText.body,
              ),
              const SizedBox(height: TokenSpace.s12),
              for (var i = 0; i < _items.length; i++) ...[
                _row(l10n, i),
                const SizedBox(height: TokenLayout.cardGap),
              ],
              if (_done) ...[
                const SizedBox(height: TokenSpace.s8),
                GradientButton(
                  label: l10n.bodyPhotoBatchDone,
                  onPressed: () => Navigator.of(context).pop(),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }

  Widget _row(AppLocalizations l10n, int i) {
    final item = _items[i];
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: switch (item) {
        _Waiting() => _line(
          const Icon(LucideIcons.clock, color: TokenColors.textMuted),
          Text(l10n.bodyPhotoBatchWaiting, style: muted),
        ),
        _Adding() => _line(
          const SizedBox.square(
            dimension: 20,
            child: CircularProgressIndicator(strokeWidth: 2),
          ),
          Text(l10n.bodyPhotoBatchFinding, style: TokenText.bodyS),
        ),
        _AddedWithPose() => _line(
          const Icon(LucideIcons.check, color: TokenColors.statusGood),
          Text(l10n.bodyPhotoBatchAdded, style: TokenText.bodyS),
        ),
        _NotAdded() => _line(
          const Icon(
            LucideIcons.triangleAlert,
            color: TokenColors.statusWarning,
          ),
          Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.bodyPhotoBatchNotAdded,
                style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
              ),
              Text(item.message, style: muted),
              if (item.unclearPose && item.photo != null)
                TextButton(
                  onPressed: () => _addWithPose(i, item),
                  child: Text(l10n.bodyPhotoBatchChoosePose),
                ),
            ],
          ),
        ),
        _Added() => _added(l10n, i, item),
      },
    );
  }

  Widget _added(AppLocalizations l10n, int i, _Added item) {
    final photo = item.photo;
    final pose = poseLabel(l10n, BodyPose.of(photo.pose?.value));
    final problems = item.result.problems ?? const <BodyPhotoProblem>[];
    return Opacity(
      opacity: item.removed ? 0.5 : 1,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 56,
            child: ClipRRect(
              borderRadius: BorderRadius.circular(TokenRadius.tile),
              child: SavedPhotoImage(photo: photo),
            ),
          ),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.bodyPhotoBatchAddedAs(pose, photoDay(photo.occurredOn)),
                  style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
                ),
                if (item.removed)
                  Text(
                    l10n.bodyPhotoBatchRemoved,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  )
                else
                  for (final problem in problems)
                    if (problem.advice case final advice?)
                      Text(
                        advice,
                        style: TokenText.caption.copyWith(
                          color: TokenColors.statusWarning,
                        ),
                      ),
              ],
            ),
          ),
          TextButton(
            onPressed: item.busy ? null : () => _remove(i, item),
            child: Text(
              item.removed ? l10n.logUndo : l10n.bodyPhotoBatchRemove,
            ),
          ),
        ],
      ),
    );
  }

  Widget _line(Widget icon, Widget text) => Row(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      icon,
      const SizedBox(width: TokenSpace.s12),
      Expanded(child: text),
    ],
  );
}
