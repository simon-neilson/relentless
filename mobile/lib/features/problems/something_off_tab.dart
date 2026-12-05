import 'dart:async';
import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/device_store.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_router.dart';
import '../../theme/tokens.g.dart';
import '../auth/session.dart';
import '../log/universal_input.dart' show QuickLogObserver;
import 'something_off_sheet.dart';

/// Whether the Something's off tab can show at all. Tests turn it on.
final somethingOffTabEnabledProvider = Provider<bool>((ref) => true);

/// The person's choice, kept on the phone: the tab shows on every screen
/// unless they turn it off in Profile (FR-ADM-16).
final somethingOffTabShownProvider =
    NotifierProvider<SomethingOffTabShown, bool>(SomethingOffTabShown.new);

class SomethingOffTabShown extends Notifier<bool> {
  @override
  bool build() =>
      ref.watch(deviceStoreProvider).getBool(DeviceKeys.somethingOffTab) ??
      true;

  Future<void> set(bool shown) async {
    state = shown;
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.somethingOffTab, shown);
  }
}

/// Something's off? from every screen (FR-ADM-16): a slim tab on the right
/// edge of the screen that opens the form with a picture of the screen the
/// person was on, which they see and can take out before sending. Drag it up
/// or down to move it out of the way; Profile turns it off.
///
/// It wraps everything the app's navigator shows, so it needs nothing from
/// any screen, and it isn't in its own picture. It hides while signed out,
/// and while a dialog or sheet is open.
class SomethingOffAnywhere extends ConsumerStatefulWidget {
  const SomethingOffAnywhere({super.key, required this.child});

  final Widget child;

  @override
  ConsumerState<SomethingOffAnywhere> createState() =>
      _SomethingOffAnywhereState();
}

class _SomethingOffAnywhereState extends ConsumerState<SomethingOffAnywhere> {
  /// Where the tab sits until it's moved, as a fraction of the room it has:
  /// below the top bar's actions and above the floating buttons.
  static const _defaultAt = 0.42;

  /// The tab's size: slim, so it covers as little as it can.
  static const _width = TokenSpace.s24;
  static const _height = TokenSpace.s24 * 2;

  /// The picture's long edge, in pixels: sharp enough to read, small to send.
  static const _maxEdge = 1600.0;

  final _screen = GlobalKey();
  double? _at;
  bool _opening = false;

  double get _where => _at ??=
      ref.read(deviceStoreProvider).getDouble(DeviceKeys.somethingOffTabAt) ??
      _defaultAt;

  @override
  Widget build(BuildContext context) {
    final show =
        ref.watch(somethingOffTabEnabledProvider) &&
        ref.watch(somethingOffTabShownProvider) &&
        ref.watch(sessionProvider) == SessionStatus.signedIn;
    return Stack(
      fit: StackFit.expand,
      children: [
        RepaintBoundary(key: _screen, child: widget.child),
        if (show)
          ValueListenableBuilder<int>(
            valueListenable: QuickLogObserver.popups,
            builder: (context, popups, _) {
              if (popups > 0 || _opening) {
                return const SizedBox.shrink();
              }
              return _tab(context);
            },
          ),
      ],
    );
  }

  Widget _tab(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    // Kept between the status bar and the navigation bar.
    return SafeArea(
      left: false,
      right: false,
      child: LayoutBuilder(
        builder: (context, box) {
          final room = math.max(0.0, box.maxHeight - _height);
          return Stack(
            children: [
              Positioned(
                right: 0,
                top: room * _where.clamp(0.0, 1.0),
                child: Semantics(
                  button: true,
                  label: l10n.somethingOffTabLabel,
                  excludeSemantics: true,
                  child: GestureDetector(
                    key: const ValueKey('something-off-tab'),
                    behavior: HitTestBehavior.opaque,
                    onTap: () => unawaited(_open()),
                    onVerticalDragUpdate: room == 0
                        ? null
                        : (drag) => setState(
                            () => _at = (_where + drag.delta.dy / room).clamp(
                              0.0,
                              1.0,
                            ),
                          ),
                    onVerticalDragEnd: (_) => unawaited(
                      ref
                          .read(deviceStoreProvider)
                          .setDouble(DeviceKeys.somethingOffTabAt, _where),
                    ),
                    child: Container(
                      width: _width,
                      height: _height,
                      decoration: BoxDecoration(
                        color: TokenColors.bgGlow.withValues(alpha: 0.85),
                        border: Border.all(
                          color: TokenColors.borderGlass,
                          width: TokenColors.borderGlassWidth,
                        ),
                        borderRadius: const BorderRadius.horizontal(
                          left: Radius.circular(TokenRadius.chip),
                        ),
                      ),
                      child: const Icon(
                        LucideIcons.messageSquareWarning,
                        size: TokenSpace.s14,
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ),
                ),
              ),
            ],
          );
        },
      ),
    );
  }

  Future<void> _open() async {
    if (_opening) return;
    unawaited(HapticFeedback.selectionClick());
    final picture = await _picture();
    if (!mounted) return;
    final navigator = ref
        .read(routerProvider)
        .routerDelegate
        .navigatorKey
        .currentState;
    final sheetContext = navigator?.overlay?.context;
    if (sheetContext == null || !sheetContext.mounted) return;
    setState(() => _opening = true);
    try {
      await showSomethingOff(sheetContext, screenshot: picture);
    } finally {
      if (mounted) setState(() => _opening = false);
    }
  }

  /// A PNG of everything on screen but the tab, or null if it can't be had:
  /// the form still opens, with no picture.
  Future<Uint8List?> _picture() async {
    try {
      final box = _screen.currentContext?.findRenderObject();
      if (box is! RenderRepaintBoundary || !box.hasSize) return null;
      final longest = math.max(box.size.width, box.size.height);
      if (longest <= 0) return null;
      final ratio = math.min(
        MediaQuery.devicePixelRatioOf(context),
        _maxEdge / longest,
      );
      final image = await box.toImage(pixelRatio: ratio);
      try {
        final png = await image.toByteData(format: ui.ImageByteFormat.png);
        return png?.buffer.asUint8List();
      } finally {
        image.dispose();
      }
    } on Object {
      return null;
    }
  }
}
