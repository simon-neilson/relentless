import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/segmented.dart';
import 'body_camera.dart';
import 'body_photo_result_screen.dart';
import 'body_photo_widgets.dart';
import 'body_photos_data.dart';
import 'pose_guide.dart';
import 'secure_window.dart';

/// The in-app camera (FR-PHOTO-02, DESIGN.md Log → Body photos): the pose's
/// outline, a faint ghost of the last photo of that pose, and a timer. A
/// session takes the front, then moves on to the side; back is chosen from
/// the pose control.
class BodyCameraScreen extends ConsumerStatefulWidget {
  const BodyCameraScreen({super.key, this.pose = BodyPose.front});

  final BodyPose pose;

  @override
  ConsumerState<BodyCameraScreen> createState() => _BodyCameraScreenState();
}

class _BodyCameraScreenState extends ConsumerState<BodyCameraScreen> {
  late final BodyCamera _camera = ref.read(bodyCameraProvider)();
  late BodyPose _pose = widget.pose;
  bool _ready = false;
  bool _front = false;
  BodyCameraUnavailable? _unavailable;

  /// Seconds before the photo: 0, 3 or 10 (`bodyPhotos.timerSeconds`).
  int _timer = 10;
  int? _countdown;
  Timer? _ticker;
  bool _processing = false;

  /// After a front is saved in this session, the side is next.
  bool _frontSaved = false;

  static const _timers = [0, 3, 10];

  @override
  void initState() {
    super.initState();
    _start();
  }

  @override
  void dispose() {
    _ticker?.cancel();
    unawaited(_camera.stop());
    super.dispose();
  }

  Future<void> _start() async {
    setState(() {
      _ready = false;
      _unavailable = null;
    });
    try {
      await _camera.start(front: _front);
      if (mounted) setState(() => _ready = true);
    } on BodyCameraUnavailable catch (error) {
      if (mounted) setState(() => _unavailable = error);
    }
  }

  void _shutter() {
    if (_countdown != null) {
      _ticker?.cancel();
      setState(() => _countdown = null);
      return;
    }
    if (_timer == 0) {
      unawaited(_take());
      return;
    }
    setState(() => _countdown = _timer);
    _ticker = Timer.periodic(const Duration(seconds: 1), (ticker) {
      final left = (_countdown ?? 1) - 1;
      if (left <= 0) {
        ticker.cancel();
        setState(() => _countdown = null);
        unawaited(_take());
      } else {
        // A beep each second, so the count can be heard from 3 m away.
        unawaited(SystemSound.play(SystemSoundType.click));
        unawaited(HapticFeedback.selectionClick());
        setState(() => _countdown = left);
      }
    });
  }

  Future<void> _take() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _processing = true);
    Uint8List jpeg;
    BodyPhotoPreview preview;
    try {
      jpeg = await _camera.take();
      preview = await processBodyPhoto(ref.read(apiProvider), jpeg, _pose);
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _processing = false);
      final message = error is BodyCameraUnavailable
          ? l10n.bodyPhotoCameraFailed
          : ApiProblem.from(error).message(l10n);
      await showDialog<void>(
        context: context,
        builder: (_) => AlertDialog(
          title: Text(l10n.bodyPhotoCantUse),
          content: Text(message),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(context).pop(),
              child: Text(l10n.bodyPhotoTryAgain),
            ),
          ],
        ),
      );
      return;
    }
    if (!mounted) return;
    setState(() => _processing = false);
    final saved = await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => BodyPhotoResultScreen(preview: preview, pose: _pose),
      ),
    );
    if (!mounted || saved != true) return;
    if (_pose == BodyPose.front) {
      // The pair: the side is next (FR-PHOTO-02). The chip over the
      // viewfinder says so; a snackbar here would cover the shutter.
      setState(() {
        _pose = BodyPose.side;
        _frontSaved = true;
      });
      return;
    }
    messenger.showSnackBar(
      SnackBar(content: Text(l10n.bodyPhotoSaved(poseLabel(l10n, _pose)))),
    );
    if (context.mounted) context.pop();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return SecureWindow(
      child: Scaffold(
        backgroundColor: Colors.black,
        body: SafeArea(
          child: Column(
            children: [
              Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: TokenSpace.s8,
                  vertical: TokenSpace.s8,
                ),
                child: Row(
                  children: [
                    IconButton(
                      icon: const Icon(LucideIcons.x),
                      tooltip: l10n.bodyPhotoClose,
                      onPressed: context.pop,
                    ),
                    Expanded(
                      child: Segmented<BodyPose>(
                        semanticLabel: l10n.bodyPhotoPose,
                        segments: [
                          for (final pose in BodyPose.values)
                            (pose, poseLabel(l10n, pose)),
                        ],
                        selected: _pose,
                        onSelected: (pose) => setState(() => _pose = pose),
                      ),
                    ),
                    IconButton(
                      icon: const Icon(LucideIcons.switchCamera),
                      tooltip: l10n.bodyPhotoSwitchCamera,
                      onPressed: _processing
                          ? null
                          : () {
                              _front = !_front;
                              unawaited(_start());
                            },
                    ),
                  ],
                ),
              ),
              Expanded(child: _viewfinder(l10n)),
              Padding(
                padding: const EdgeInsets.fromLTRB(
                  TokenSpace.s16,
                  TokenSpace.s12,
                  TokenSpace.s16,
                  TokenSpace.s20,
                ),
                child: Row(
                  children: [
                    Expanded(
                      child: Align(
                        alignment: AlignmentDirectional.centerStart,
                        child: ActionChip(
                          avatar: const Icon(LucideIcons.timer, size: 18),
                          label: Text(
                            _timer == 0
                                ? l10n.bodyPhotoTimerOff
                                : l10n.bodyPhotoTimerSeconds(_timer),
                          ),
                          tooltip: l10n.bodyPhotoTimer,
                          onPressed: () => setState(() {
                            final next =
                                (_timers.indexOf(_timer) + 1) % _timers.length;
                            _timer = _timers[next];
                          }),
                        ),
                      ),
                    ),
                    _Shutter(
                      label: _countdown == null
                          ? l10n.bodyPhotoTake
                          : l10n.bodyPhotoCancelTimer,
                      onPressed: _ready && !_processing ? _shutter : null,
                    ),
                    Expanded(
                      child: Align(
                        alignment: AlignmentDirectional.centerEnd,
                        child: TextButton(
                          onPressed: () => showBodyPhotoGuide(context, _pose),
                          child: Text(l10n.bodyPhotoHowTo),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _viewfinder(AppLocalizations l10n) {
    if (_unavailable case final unavailable?) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
          child: Text(
            unavailable.permission
                ? l10n.bodyPhotoCameraPermission
                : l10n.bodyPhotoCameraFailed,
            textAlign: TextAlign.center,
            style: TokenText.body,
          ),
        ),
      );
    }
    if (!_ready) return const Center(child: CircularProgressIndicator());
    return Center(
      child: AspectRatio(
        aspectRatio: _camera.aspectRatio,
        child: Stack(
          fit: StackFit.expand,
          children: [
            _camera.preview(),
            _Ghost(pose: _pose),
            CustomPaint(painter: PoseOutline(_pose)),
            if (_frontSaved && _pose == BodyPose.side)
              Align(
                alignment: Alignment.topCenter,
                child: Padding(
                  padding: const EdgeInsets.only(top: TokenSpace.s12),
                  child: Chip(label: Text(l10n.bodyPhotoNowTheSide)),
                ),
              ),
            if (_countdown case final seconds?)
              Center(
                child: Text(
                  '$seconds',
                  style: TokenText.displayXL.copyWith(
                    color: TokenColors.textPrimary,
                  ),
                ),
              ),
            if (_processing)
              ColoredBox(
                color: Colors.black54,
                child: Center(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      const CircularProgressIndicator(),
                      const SizedBox(height: TokenSpace.s12),
                      Text(l10n.bodyPhotoProcessing, style: TokenText.body),
                    ],
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}

/// The last saved photo of the pose, faint, where the body was.
class _Ghost extends ConsumerWidget {
  const _Ghost({required this.pose});

  final BodyPose pose;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final photos = ref.watch(bodyPhotosProvider).value ?? const [];
    final last = photos.reversed
        .where(
          (p) =>
              BodyPose.of(p.pose?.value) == pose &&
              !(p.purged ?? false) &&
              p.frame != null,
        )
        .firstOrNull;
    if (last == null) return const SizedBox.shrink();
    final png = ref.watch(bodyPhotoImageProvider(last.id!)).value;
    if (png == null) return const SizedBox.shrink();
    return IgnorePointer(
      child: GhostPhoto(png: png, frame: last.frame!),
    );
  }
}

/// The 72 px shutter ring with the brand gradient.
class _Shutter extends StatelessWidget {
  const _Shutter({required this.label, required this.onPressed});

  final String label;
  final VoidCallback? onPressed;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      label: label,
      child: GestureDetector(
        onTap: onPressed,
        child: Opacity(
          opacity: onPressed == null ? 0.4 : 1,
          child: Container(
            width: 72,
            height: 72,
            padding: const EdgeInsets.all(4),
            decoration: const BoxDecoration(
              shape: BoxShape.circle,
              gradient: TokenGradients.brand,
            ),
            child: Container(
              decoration: const BoxDecoration(
                shape: BoxShape.circle,
                color: Colors.black,
              ),
              padding: const EdgeInsets.all(4),
              child: const DecoratedBox(
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: TokenColors.textPrimary,
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// How to keep photos comparable (FR-PHOTO-02).
Future<void> showBodyPhotoGuide(BuildContext context, BodyPose pose) {
  final l10n = AppLocalizations.of(context);
  return showModalBottomSheet<void>(
    context: context,
    useSafeArea: true,
    isScrollControlled: true,
    builder: (context) => Padding(
      padding: EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenLayout.screenPaddingX,
        TokenLayout.screenPaddingX,
        TokenLayout.screenPaddingX + MediaQuery.paddingOf(context).bottom,
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.bodyPhotoGuideTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s12),
          for (final line in [
            l10n.bodyPhotoGuideDistance,
            l10n.bodyPhotoGuideSame,
            l10n.bodyPhotoGuideClothing,
            if (pose.facing)
              l10n.bodyPhotoGuideFacing
            else
              l10n.bodyPhotoGuideSide,
            l10n.bodyPhotoGuideBreath,
          ])
            Padding(
              padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text('•  '),
                  Expanded(child: Text(line, style: TokenText.body)),
                ],
              ),
            ),
        ],
      ),
    ),
  );
}
